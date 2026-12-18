package com.reveil.aube.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserManager
import android.util.Log
import com.reveil.aube.charge.ChargeGuard
import com.reveil.aube.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val TAG = "AubeBootReceiver"

/** Exact alarms don't survive a reboot (or an app update on some OEMs) — reschedule them. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return

        Log.i(TAG, "onReceive: ${intent.action}")
        val appContext = context.applicationContext
        // LOCKED_BOOT_COMPLETED arrives before BOOT_COMPLETED — on this device's OEM build,
        // tens of seconds before: BOOT_COMPLETED was measured landing ~50 s after boot, and
        // for a ring being resumed after a forced reboot every one of those seconds is free
        // silence. It's only usable when the user's storage is already unlocked (no lock
        // screen credential — which hardcore mode asks for anyway); otherwise the settings
        // can't be read yet and BOOT_COMPLETED does the job later as before.
        if (intent.action == Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            !appContext.getSystemService(UserManager::class.java).isUserUnlocked
        ) {
            Log.i(TAG, "locked boot with storage still locked, waiting for BOOT_COMPLETED")
            return
        }
        // Both boot broadcasts reach the same process on a normal boot. Handling the second
        // would duplicate schedule recovery.
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            if (bootHandledInThisProcess) {
                Log.i(TAG, "boot already handled in this process, ignoring ${intent.action}")
                return
            }
            bootHandledInThisProcess = true
        }
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settingsRepository = SettingsRepository(appContext)
                handleBoot(appContext, settingsRepository)
                // Run the optional guard separately so its failure cannot prevent schedule recovery.
                runCatching { ChargeGuard.evaluate(appContext, settingsRepository) }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        @Volatile
        private var bootHandledInThisProcess = false

        /**
         * The actual reboot-recovery decision, pulled out of [onReceive]'s goAsync/coroutine
         * scaffolding so it's a plain suspend function a test can call and await directly —
         * onReceive itself launches this on Dispatchers.IO with no signal a test could wait on
         * otherwise.
         */
        internal suspend fun handleBoot(context: Context, settingsRepository: SettingsRepository) {
            // A reboot during the five-minute gap between repeat stages must not lose the
            // remaining stage. The repeat deadline is persisted before its exact alarm is set.
            val settings = settingsRepository.settings.first()
            if (settings.repeatStage in 2..3 && settings.repeatAtMillis > 0L) {
                scheduleRepeatAlarm(context, settings.repeatStage, maxOf(settings.repeatAtMillis, System.currentTimeMillis()))
                Log.i(TAG, "boot recovery: restored pending repeat stage ${settings.repeatStage}")
                return
            }

            // A reboot while a stage is actively ringing keeps the established policy:
            // do not replay a missed in-progress ring; clear it and arm the next scheduled day.
            val wasRinging = settingsRepository.isAlarmRingingUnresolved()
            if (wasRinging) {
                settingsRepository.setAlarmRinging(false)
                settingsRepository.clearRepeatState()
                Log.i(TAG, "boot recovery: cleared interrupted ringing state; missed alarm will not resume")
            }

            val scheduler = AlarmScheduler(context)
            val missed = scheduler.missedWindowSinceLastHandled(settings, java.time.ZonedDateTime.now())
            Log.i(TAG, "boot recovery: missedWindow=$missed; scheduling next future occurrence")
            scheduler.scheduleNext(settings)
        }
    }
}

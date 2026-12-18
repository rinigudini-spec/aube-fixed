package com.reveil.aube.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.reveil.aube.ringing.launchAlarm
import com.reveil.aube.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.reveil.aube.tracking.SleepTrackingService

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_START_DAWN -> {
                val dawnStart = intent.getLongExtra(EXTRA_WINDOW_EARLIEST_MILLIS, System.currentTimeMillis())
                val latest = intent.getLongExtra(EXTRA_WINDOW_LATEST_MILLIS, System.currentTimeMillis())
                // Cancel the deadline safety-net and any legacy motion tracker before
                // opening the single, scheduled dawn/ringing session.
                AlarmScheduler(context.applicationContext).cancelAll()
                val now = System.currentTimeMillis()
                if (now >= latest) {
                    launchAlarm(context.applicationContext, now, now, pulseStartMillis = latest)
                } else {
                    launchAlarm(context.applicationContext, dawnStart, latest, pulseStartMillis = latest)
                }
            }

            ACTION_START_TRACKING -> {
                val earliest = intent.getLongExtra(EXTRA_WINDOW_EARLIEST_MILLIS, 0L)
                val latest = intent.getLongExtra(EXTRA_WINDOW_LATEST_MILLIS, 0L)
                val dawnMinutes = intent.getIntExtra(EXTRA_DAWN_DURATION_MINUTES, 25)
                val serviceIntent = Intent(context, SleepTrackingService::class.java).apply {
                    putExtra(EXTRA_WINDOW_EARLIEST_MILLIS, earliest)
                    putExtra(EXTRA_WINDOW_LATEST_MILLIS, latest)
                    putExtra(EXTRA_DAWN_DURATION_MINUTES, dawnMinutes)
                }
                ContextCompat.startForegroundService(context, serviceIntent)
            }

            ACTION_FIRE_REPEAT_ALARM -> {
                val stage = intent.getIntExtra(EXTRA_REPEAT_STAGE, 2).coerceIn(2, 3)
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        SettingsRepository(context.applicationContext).setRepeatState(stage, 0L)
                        val now = System.currentTimeMillis()
                        launchAlarm(context.applicationContext, now, now, stage = stage)
                    } finally {
                        pending.finish()
                    }
                }
            }

            ACTION_FIRE_ALARM -> {
                // Safety net: fires regardless of what the tracking service decided — it may
                // never have been started, may have been killed overnight, or may simply
                // never have seen a confident light-sleep signal before the deadline. No time
                // left for a dawn ramp at this point, so it rings immediately.
                AlarmScheduler(context.applicationContext).cancelAll()
                val now = System.currentTimeMillis()
                launchAlarm(context, dawnStartMillis = now, dawnEndMillis = now)
            }
        }
    }
}

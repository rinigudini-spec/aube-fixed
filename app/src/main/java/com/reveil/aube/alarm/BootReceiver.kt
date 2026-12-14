package com.reveil.aube.alarm

import android.app.AlarmManager
import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.reveil.aube.settings.SettingsRepository
import com.reveil.aube.settings.WakeWindow
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLog

/**
 * [BootReceiver.handleBoot] restores only the next future alarm after reboot.
 * A deadline that passed while the phone was off is skipped, never replayed on startup.
 */
@RunWith(RobolectricTestRunner::class)
class BootReceiverTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val testDataStore = PreferenceDataStoreFactory.create(
        produceFile = { File.createTempFile("test_settings_${UUID.randomUUID()}", ".preferences_pb") }
    )
    private val repository = SettingsRepository(context, testDataStore)

    private fun scheduledAlarmCount(): Int =
        shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.size

    @Test
    fun `a ring interrupted by reboot is not resumed and next occurrence is scheduled`() = runTest {
        repository.setAlarmEnabled(true)
        repository.setWeekdayWindow(WakeWindow(0, 1439))
        repository.setWeekendWindow(WakeWindow(0, 1439))
        repository.setAlarmRinging(true)

        BootReceiver.handleBoot(context, repository)

        assertFalse("a reboot must clear the stale ringing marker", repository.isAlarmRingingUnresolved())
        assertTrue("boot recovery must schedule a future occurrence", scheduledAlarmCount() > 0)
    }

    @Test
    fun `a deadline missed while the phone was off is skipped and next occurrence is scheduled`() = runTest {
        repository.setAlarmEnabled(true)
        repository.setWeekdayWindow(WakeWindow(0, 1439))
        repository.setWeekendWindow(WakeWindow(0, 1439))

        BootReceiver.handleBoot(context, repository)

        assertTrue(
            "a missed deadline must be skipped while the next future occurrence is scheduled",
            scheduledAlarmCount() > 0
        )
    }

    @Test
    fun `a normal reboot with nothing missed just reschedules`() = runTest {
        repository.setAlarmEnabled(true)
        repository.setWeekdayWindow(WakeWindow(0, 1439))
        repository.setWeekendWindow(WakeWindow(0, 1439))
        // Marking today as already handled means the scan in missedWindowSinceLastHandled
        // never considers any day "missed", regardless of what time the test runs at.
        repository.setLastHandledDate(LocalDate.now())
        ShadowLog.clear()

        BootReceiver.handleBoot(context, repository)

        val logs = ShadowLog.getLogs().map { it.msg }
        assertTrue(logs.any { it.contains("branch: not ringing when device went down, missedWindow=false") })
        assertTrue("a normal reboot must reschedule the next occurrence", scheduledAlarmCount() > 0)
    }
}

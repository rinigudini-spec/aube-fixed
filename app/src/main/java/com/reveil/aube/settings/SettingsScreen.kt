package com.reveil.aube.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.reveil.aube.R
import com.reveil.aube.charge.ChargeGuardPolicy
import com.reveil.aube.kiosk.KioskPolicy
import com.reveil.aube.permissions.missingBlockingChecks
import com.reveil.aube.ui.formatMinutes
import com.reveil.aube.ui.showTimePicker
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settingsRepository: SettingsRepository,
    onBack: () -> Unit,
    onOpenRoutineSettings: () -> Unit,
    onOpenQrSetup: () -> Unit,
    onOpenLanguageSettings: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenHardcoreMode: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by settingsRepository.settings.collectAsState(initial = null)
    val current = settings ?: return

    // Re-checks every time you come back to this screen — most of these are granted in a
    // system settings screen outside the app, so there's no in-app callback to hook into.
    var checksTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) checksTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val missingChecks = remember(checksTick) { missingBlockingChecks(context) }
    // Same re-check-on-resume: enrollment happens over adb, outside the app entirely.
    val hardcoreActive = remember(checksTick) { KioskPolicy.isDeviceOwner(context) }

    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // Some providers don't support persistable permissions — the URI may stop
                // working after a reboot, but still works for the current session.
            }
            scope.launch { settingsRepository.setMusicUri(uri.toString()) }
        }
    }

    val pickSecondAudio = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // Same provider limitation as the primary sound picker.
            }
            scope.launch { settingsRepository.setSecondMusicUri(uri.toString()) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.offset(x = (-12).dp)) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Text(stringResource(R.string.title_settings), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
        }

        Spacer(Modifier.height(28.dp))

        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenPermissions).padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.settings_permissions_label), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
            Text(
                if (missingChecks.isEmpty()) stringResource(R.string.settings_permissions_ok)
                else stringResource(R.string.settings_permissions_pending),
                style = MaterialTheme.typography.bodyLarge,
                color = if (missingChecks.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
            )
        }

        Spacer(Modifier.height(16.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.height(28.dp))

        Text(stringResource(R.string.settings_dawn_title), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(2.dp))
        Text(
            // Passed as a plain string, not the raw Int, so the digits stay Western numerals
            // in every language — Android's locale-aware %d formatting would otherwise
            // render native digits (e.g. Arabic-Indic) for some locales.
            stringResource(R.string.settings_dawn_minutes_before, current.dawnDurationMinutes.toString()),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = current.dawnDurationMinutes.toFloat(),
            onValueChange = { scope.launch { settingsRepository.setDawnDurationMinutes(it.toInt()) } },
            valueRange = 10f..45f,
            steps = 34,
            colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary)
        )

        Spacer(Modifier.height(16.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.height(28.dp))

        Text(stringResource(R.string.settings_music_title), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(2.dp))
        Text(
            if (current.musicUri.isNullOrBlank()) stringResource(R.string.settings_music_none)
            else stringResource(R.string.settings_music_custom),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = { pickAudio.launch(arrayOf("audio/*")) }) {
            Text(if (current.musicUri.isNullOrBlank()) stringResource(R.string.settings_music_choose) else stringResource(R.string.settings_music_change))
        }

        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.settings_second_music_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(2.dp))
        Text(
            if (current.secondMusicUri.isNullOrBlank()) stringResource(R.string.settings_second_music_none)
            else stringResource(R.string.settings_second_music_selected),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = { pickSecondAudio.launch(arrayOf("audio/*")) }) {
            Text(stringResource(R.string.settings_second_music_choose))
        }
        Spacer(Modifier.height(18.dp))
        Text(
            stringResource(R.string.settings_second_volume, current.repeatVolumePercent.toString()),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = current.repeatVolumePercent.toFloat(),
            onValueChange = { value -> scope.launch { settingsRepository.setRepeatVolumePercent(value.toInt()) } },
            valueRange = 1f..100f,
            colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary)
        )

        Spacer(Modifier.height(18.dp))
        Text(
            stringResource(R.string.settings_pulse_valley, current.pulseValleyPercent),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = current.pulseValleyPercent.toFloat(),
            onValueChange = { value -> scope.launch { settingsRepository.setPulseValleyPercent(value.toInt()) } },
            valueRange = 0f..100f,
            steps = 99,
            colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary)
        )

        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.settings_pulse_interval, current.pulseIntervalSeconds),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = current.pulseIntervalSeconds.toFloat(),
            onValueChange = { value -> scope.launch { settingsRepository.setPulseIntervalSeconds(value.toInt()) } },
            valueRange = 1f..10f,
            steps = 8,
            colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary)
        )

        Spacer(Modifier.height(16.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.settings_vibration_label), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
            androidx.compose.material3.Switch(
                checked = current.vibrationEnabled,
                onCheckedChange = { scope.launch { settingsRepository.setVibrationEnabled(it) } }
            )
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenQrSetup).padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.settings_qr_label), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
            Text(
                if (current.usingDefaultQrCode) stringResource(R.string.settings_qr_default) else stringResource(R.string.settings_qr_custom),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenRoutineSettings).padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.settings_routine_label), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
            Text(stringResource(R.string.settings_routine_suffix), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        }

        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenLanguageSettings).padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val storedTag = remember { LocaleHelper.getStoredTag(context) }
            val currentLanguageLabel = SUPPORTED_LANGUAGES.firstOrNull { it.tag == storedTag }?.displayName
                ?: stringResource(R.string.settings_language_system)
            Text(stringResource(R.string.settings_language_label), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
            Text("$currentLanguageLabel ›", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        }


        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_charge_reminder_label), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
                val reminder = current.chargeReminderMinute
                if (reminder != null) {
                    Text(
                        stringResource(R.string.settings_charge_reminder_at, formatMinutes(reminder)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable {
                            showTimePicker(context, reminder) { picked -> scope.launch { settingsRepository.setChargeReminderMinute(picked) } }
                        }
                    )
                } else {
                    Text(stringResource(R.string.settings_charge_reminder_off), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            androidx.compose.material3.Switch(
                checked = current.chargeReminderMinute != null,
                onCheckedChange = { on ->
                    scope.launch {
                        if (on) {
                            // Same suggestion as onboarding: an hour before the derived bedtime.
                            val bedtime = current.weekdayWindow.latestMinute - current.targetSleepMinutes
                            settingsRepository.setChargeReminderMinute(((bedtime - ChargeGuardPolicy.DEFAULT_REMINDER_LEAD_MINUTES) % 1440 + 1440) % 1440)
                        } else {
                            settingsRepository.setChargeReminderMinute(null)
                        }
                    }
                }
            )
        }

        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenHardcoreMode).padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.settings_hardcore_label), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
            Text(
                if (hardcoreActive) stringResource(R.string.settings_hardcore_active) else stringResource(R.string.settings_hardcore_inactive),
                style = MaterialTheme.typography.bodyLarge,
                color = if (hardcoreActive) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
            )
        }
    }
}

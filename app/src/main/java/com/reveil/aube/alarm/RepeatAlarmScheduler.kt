package com.reveil.aube.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

const val ACTION_FIRE_REPEAT_ALARM = "com.reveil.aube.action.FIRE_REPEAT_ALARM"
const val EXTRA_REPEAT_STAGE = "extra_repeat_stage"

fun scheduleRepeatAlarm(context: Context, stage: Int, triggerAtMillis: Long) {
    val alarmManager = context.getSystemService(AlarmManager::class.java)
    val pendingIntent = repeatPendingIntent(context, stage)
    val trigger = triggerAtMillis.coerceAtLeast(System.currentTimeMillis())
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pendingIntent)
    } else {
        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pendingIntent)
    }
}

private fun repeatPendingIntent(context: Context, stage: Int): PendingIntent {
    val intent = Intent(context, AlarmReceiver::class.java).apply {
        action = ACTION_FIRE_REPEAT_ALARM
        putExtra(EXTRA_REPEAT_STAGE, stage)
    }
    return PendingIntent.getBroadcast(
        context, 1100 + stage, intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

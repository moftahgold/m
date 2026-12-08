package com.example.nativealarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.MainActivity
import com.example.data.NusukPreferences
import com.example.model.PrayerKey
import java.util.Calendar

object AlarmScheduler {
    const val ACTION_PRAYER_ADHAN = "com.example.nusuk.ACTION_PRAYER_ADHAN"
    const val ACTION_ADHKAR_BUBBLE = "com.example.nusuk.ACTION_ADHKAR_BUBBLE"
    const val EXTRA_PRAYER_KEY = "extra_prayer_key"
    const val EXTRA_ADHKAR_CATEGORY = "extra_adhkar_category"

    private fun prayerRequestCode(key: PrayerKey): Int = 100 + key.ordinal
    private const val REQ_MORNING_ADHKAR = 201
    private const val REQ_EVENING_ADHKAR = 202

    fun rescheduleAll(context: Context, explicitTimings: Map<PrayerKey, String>? = null) {
        val prefs = NusukPreferences(context)
        val settings = prefs.load()
        val timings = explicitTimings ?: prefs.loadCachedTimings()?.timings ?: return

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

        // Schedule or cancel the 5 daily Adhan alarms
        PrayerKey.entries.filter { it.hasAdhan }.forEach { key ->
            val requestCode = prayerRequestCode(key)
            val intent = Intent(context, AlarmReceiver::class.java).apply {
                action = ACTION_PRAYER_ADHAN
                putExtra(EXTRA_PRAYER_KEY, key.name)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val rawTime = timings[key]
            if (!settings.autoAdhanEnabled || rawTime.isNullOrBlank()) {
                alarmManager.cancel(pendingIntent)
            } else {
                val triggerMillis = computeNextTriggerMillis(rawTime, offsetMinutes = 0)
                if (triggerMillis != null) {
                    scheduleExactOrFallback(context, alarmManager, triggerMillis, pendingIntent, canExact)
                }
            }
        }

        // Schedule or cancel Morning & Evening Adhkar bubbles
        val morningPending = PendingIntent.getBroadcast(
            context,
            REQ_MORNING_ADHKAR,
            Intent(context, AlarmReceiver::class.java).apply {
                action = ACTION_ADHKAR_BUBBLE
                putExtra(EXTRA_ADHKAR_CATEGORY, "morning")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val eveningPending = PendingIntent.getBroadcast(
            context,
            REQ_EVENING_ADHKAR,
            Intent(context, AlarmReceiver::class.java).apply {
                action = ACTION_ADHKAR_BUBBLE
                putExtra(EXTRA_ADHKAR_CATEGORY, "evening")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (!settings.adhkarBubbleEnabled) {
            alarmManager.cancel(morningPending)
            alarmManager.cancel(eveningPending)
        } else {
            val morningTrigger = computeNextTriggerMillis(timings[PrayerKey.FAJR] ?: "05:15", offsetMinutes = 25)
            val eveningTrigger = computeNextTriggerMillis(timings[PrayerKey.ASR] ?: "16:15", offsetMinutes = 25)
            if (morningTrigger != null) {
                scheduleExactOrFallback(context, alarmManager, morningTrigger, morningPending, canExact)
            }
            if (eveningTrigger != null) {
                scheduleExactOrFallback(context, alarmManager, eveningTrigger, eveningPending, canExact)
            }
        }
    }

    private fun scheduleExactOrFallback(
        context: Context,
        alarmManager: AlarmManager,
        triggerMillis: Long,
        operation: PendingIntent,
        canExact: Boolean
    ) {
        if (canExact) {
            val showIntent = PendingIntent.getActivity(
                context,
                operation.hashCode(),
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(triggerMillis, showIntent),
                operation
            )
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, operation)
        }
    }

    private fun computeNextTriggerMillis(rawTime: String, offsetMinutes: Int): Long? {
        val clean = rawTime.substringBefore(" ").trim()
        val parts = clean.split(":")
        if (parts.size < 2) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null

        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MINUTE, offsetMinutes)
        }
        if (target.timeInMillis <= now.timeInMillis + 1500L) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }
        return target.timeInMillis
    }
}

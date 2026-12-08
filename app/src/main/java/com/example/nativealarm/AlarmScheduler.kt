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
    const val ACTION_PRE_PRAYER_REMINDER = "com.example.nusuk.ACTION_PRE_PRAYER_REMINDER"
    const val ACTION_ADHKAR_BUBBLE = "com.example.nusuk.ACTION_ADHKAR_BUBBLE"
    const val ACTION_FRIDAY_KAHF = "com.example.nusuk.ACTION_FRIDAY_KAHF"
    const val EXTRA_PRAYER_KEY = "extra_prayer_key"
    const val EXTRA_PRE_REMINDER_MINUTES = "extra_pre_reminder_minutes"
    const val EXTRA_ADHKAR_CATEGORY = "extra_adhkar_category"

    private fun prayerRequestCode(key: PrayerKey): Int = 100 + key.ordinal
    private fun preReminderRequestCode(key: PrayerKey): Int = 150 + key.ordinal
    private const val REQ_MORNING_ADHKAR = 201
    private const val REQ_EVENING_ADHKAR = 202
    private const val REQ_FRIDAY_KAHF = 205

    fun rescheduleAll(context: Context, explicitTimings: Map<PrayerKey, String>? = null) {
        val prefs = NusukPreferences(context)
        val settings = prefs.load()
        val timings = explicitTimings ?: prefs.loadCachedTimings()?.timings

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

        if (timings != null) {
            // Schedule or cancel each of the 5 daily Adhan alarms & pre-prayer reminders
            PrayerKey.entries.filter { it.hasAdhan }.forEach { key ->
                val adhanPending = PendingIntent.getBroadcast(
                    context,
                    prayerRequestCode(key),
                    Intent(context, AlarmReceiver::class.java).apply {
                        action = ACTION_PRAYER_ADHAN
                        putExtra(EXTRA_PRAYER_KEY, key.name)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val prePending = PendingIntent.getBroadcast(
                    context,
                    preReminderRequestCode(key),
                    Intent(context, AlarmReceiver::class.java).apply {
                        action = ACTION_PRE_PRAYER_REMINDER
                        putExtra(EXTRA_PRAYER_KEY, key.name)
                        putExtra(EXTRA_PRE_REMINDER_MINUTES, settings.prayerPreReminderMinutes)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val rawTime = timings[key]
                val prayerAllowed = settings.isPrayerAdhanEnabled(key)
                val prayerOffset = settings.prayerOffsetMinutes(key)

                if (!settings.autoAdhanEnabled || !prayerAllowed || rawTime.isNullOrBlank()) {
                    alarmManager.cancel(adhanPending)
                } else {
                    val triggerMillis = computeNextTriggerMillis(rawTime, offsetMinutes = prayerOffset)
                    if (triggerMillis != null) {
                        scheduleExactOrFallback(context, alarmManager, triggerMillis, adhanPending, canExact)
                    }
                }

                if (settings.prayerPreReminderMinutes <= 0 || !prayerAllowed || rawTime.isNullOrBlank()) {
                    alarmManager.cancel(prePending)
                } else {
                    val preMillis = computeNextTriggerMillis(
                        rawTime,
                        offsetMinutes = prayerOffset - settings.prayerPreReminderMinutes
                    )
                    if (preMillis != null) {
                        scheduleExactOrFallback(context, alarmManager, preMillis, prePending, canExact)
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
                val morningTrigger = computeNextTriggerMillis(
                    timings[PrayerKey.FAJR] ?: "05:15",
                    offsetMinutes = 25 + settings.prayerOffsetMinutes(PrayerKey.FAJR)
                )
                val eveningTrigger = computeNextTriggerMillis(
                    timings[PrayerKey.ASR] ?: "16:15",
                    offsetMinutes = 25 + settings.prayerOffsetMinutes(PrayerKey.ASR)
                )
                if (morningTrigger != null) {
                    scheduleExactOrFallback(context, alarmManager, morningTrigger, morningPending, canExact)
                }
                if (eveningTrigger != null) {
                    scheduleExactOrFallback(context, alarmManager, eveningTrigger, eveningPending, canExact)
                }
            }
        }

        // Schedule or cancel Friday Surah Al-Kahf reminder (10:00 AM every Friday)
        val kahfPending = PendingIntent.getBroadcast(
            context,
            REQ_FRIDAY_KAHF,
            Intent(context, AlarmReceiver::class.java).apply {
                action = ACTION_FRIDAY_KAHF
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (!settings.fridayKahfReminderEnabled) {
            alarmManager.cancel(kahfPending)
        } else {
            val kahfTrigger = computeNextFridayMillis(hour = 10, minute = 0)
            scheduleExactOrFallback(context, alarmManager, kahfTrigger, kahfPending, canExact)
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
            val alarmClockSet = runCatching {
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
            }.isSuccess
            if (alarmClockSet) return

            val exactIdleSet = runCatching {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerMillis,
                    operation
                )
            }.isSuccess
            if (exactIdleSet) return
        }

        val idleFallback = runCatching {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, operation)
        }.isSuccess
        if (!idleFallback) {
            runCatching {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerMillis, operation)
            }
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

    private fun computeNextFridayMillis(hour: Int, minute: Int): Long {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        while (target.get(Calendar.DAY_OF_WEEK) != Calendar.FRIDAY ||
            target.timeInMillis <= now.timeInMillis + 1500L
        ) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }
        return target.timeInMillis
    }
}

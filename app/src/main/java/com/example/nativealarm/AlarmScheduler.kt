package com.example.nativealarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.MainActivity
import com.example.data.NusukPreferences
import com.example.model.PrayerKey
import com.example.util.OfflinePrayerCalculator
import java.util.Calendar

object AlarmScheduler {
    const val ACTION_PRAYER_ADHAN = "com.example.nusuk.ACTION_PRAYER_ADHAN"
    const val ACTION_PRE_PRAYER_REMINDER = "com.example.nusuk.ACTION_PRE_PRAYER_REMINDER"
    const val ACTION_ADHKAR_BUBBLE = "com.example.nusuk.ACTION_ADHKAR_BUBBLE"
    const val ACTION_FRIDAY_KAHF = "com.example.nusuk.ACTION_FRIDAY_KAHF"
    const val ACTION_DAILY_REFRESH = "com.example.nusuk.ACTION_DAILY_REFRESH"
    const val ACTION_TEST_ADHAN_ALARM = "com.example.nusuk.ACTION_TEST_ADHAN_ALARM"
    const val ACTION_TEST_ADHKAR_BUBBLE = "com.example.nusuk.ACTION_TEST_ADHKAR_BUBBLE"
    const val EXTRA_PRAYER_KEY = "extra_prayer_key"
    const val EXTRA_PRE_REMINDER_MINUTES = "extra_pre_reminder_minutes"
    const val EXTRA_ADHKAR_CATEGORY = "extra_adhkar_category"

    data class DiagnosticAlarmScheduleResult(
        val scheduledAtMillis: Long,
        val usedExactAlarm: Boolean
    )

    data class AlarmDiagnosticSummary(
        val canScheduleExactAlarms: Boolean,
        val scheduledAdhanCount: Int,
        val scheduledPreReminderCount: Int,
        val scheduledBubbleCount: Int,
        val summaryLineAr: String
    )

    private fun prayerRequestCode(key: PrayerKey): Int = 100 + key.ordinal
    private fun preReminderRequestCode(key: PrayerKey): Int = 150 + key.ordinal
    private const val REQ_MORNING_ADHKAR = 201
    private const val REQ_EVENING_ADHKAR = 202
    private const val REQ_FRIDAY_KAHF = 205
    private const val REQ_DAILY_REFRESH = 210
    private const val REQ_DIAGNOSTIC_ADHAN = 221
    private const val REQ_DIAGNOSTIC_BUBBLE = 222

    fun canUseExactAlarms(context: Context): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun scheduleDiagnosticAdhanTest(
        context: Context,
        prayerKey: PrayerKey = PrayerKey.ASR,
        delaySeconds: Int = 5
    ): DiagnosticAlarmScheduleResult {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val canExact = canUseExactAlarms(context)
        val triggerMillis = System.currentTimeMillis() + (delaySeconds.coerceIn(2, 60) * 1000L)
        val op = PendingIntent.getBroadcast(
            context,
            REQ_DIAGNOSTIC_ADHAN,
            Intent(context, AlarmReceiver::class.java).apply {
                action = ACTION_TEST_ADHAN_ALARM
                putExtra(EXTRA_PRAYER_KEY, prayerKey.name)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleExactOrFallback(
            context = context,
            alarmManager = alarmManager,
            triggerMillis = triggerMillis,
            requestCode = REQ_DIAGNOSTIC_ADHAN,
            operation = op,
            canExact = canExact
        )
        return DiagnosticAlarmScheduleResult(triggerMillis, canExact)
    }

    fun scheduleDiagnosticBubbleTest(
        context: Context,
        category: String = "morning",
        delaySeconds: Int = 5
    ): DiagnosticAlarmScheduleResult {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val canExact = canUseExactAlarms(context)
        val triggerMillis = System.currentTimeMillis() + (delaySeconds.coerceIn(2, 60) * 1000L)
        val op = PendingIntent.getBroadcast(
            context,
            REQ_DIAGNOSTIC_BUBBLE,
            Intent(context, AlarmReceiver::class.java).apply {
                action = ACTION_TEST_ADHKAR_BUBBLE
                putExtra(EXTRA_ADHKAR_CATEGORY, category)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleExactOrFallback(
            context = context,
            alarmManager = alarmManager,
            triggerMillis = triggerMillis,
            requestCode = REQ_DIAGNOSTIC_BUBBLE,
            operation = op,
            canExact = canExact
        )
        return DiagnosticAlarmScheduleResult(triggerMillis, canExact)
    }

    fun inspectScheduledAlarms(context: Context): AlarmDiagnosticSummary {
        val canExact = canUseExactAlarms(context)
        val adhanCount = PrayerKey.entries.filter { it.hasAdhan }.count { key ->
            PendingIntent.getBroadcast(
                context,
                prayerRequestCode(key),
                Intent(context, AlarmReceiver::class.java).apply {
                    action = ACTION_PRAYER_ADHAN
                    putExtra(EXTRA_PRAYER_KEY, key.name)
                },
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            ) != null
        }
        val preCount = PrayerKey.entries.filter { it.hasAdhan }.count { key ->
            PendingIntent.getBroadcast(
                context,
                preReminderRequestCode(key),
                Intent(context, AlarmReceiver::class.java).apply {
                    action = ACTION_PRE_PRAYER_REMINDER
                    putExtra(EXTRA_PRAYER_KEY, key.name)
                },
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            ) != null
        }
        val bubbleCount = listOf(
            REQ_MORNING_ADHKAR to "morning",
            REQ_EVENING_ADHKAR to "evening"
        ).count { (reqCode, cat) ->
            PendingIntent.getBroadcast(
                context,
                reqCode,
                Intent(context, AlarmReceiver::class.java).apply {
                    action = ACTION_ADHKAR_BUBBLE
                    putExtra(EXTRA_ADHKAR_CATEGORY, cat)
                },
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            ) != null
        }
        val modeText = if (canExact) "دقيق (AlarmClock)" else "مقيّد (منبه غير دقيق لغياب الإذن)"
        val summaryLine = "مجدول: $adhanCount أذان • $preCount تنبيه مسبق • $bubbleCount فقاعة ($modeText)"
        return AlarmDiagnosticSummary(
            canScheduleExactAlarms = canExact,
            scheduledAdhanCount = adhanCount,
            scheduledPreReminderCount = preCount,
            scheduledBubbleCount = bubbleCount,
            summaryLineAr = summaryLine
        )
    }

    fun ensureDailyRefreshScheduled(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val existing = PendingIntent.getBroadcast(
            context,
            REQ_DAILY_REFRESH,
            Intent(context, AlarmReceiver::class.java).apply { action = ACTION_DAILY_REFRESH },
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (existing == null) {
            scheduleDailyRefreshAlarm(context, alarmManager, minLeadMillis = 1500L)
            rescheduleAll(context)
        }
    }

    fun rescheduleAll(
        context: Context,
        explicitTimings: Map<PrayerKey, String>? = null,
        justFiredPrayerKey: PrayerKey? = null,
        justFiredPrePrayerKey: PrayerKey? = null,
        justFiredAdhkarCategory: String? = null,
        justFiredKahf: Boolean = false,
        justFiredDailyRefresh: Boolean = false
    ) {
        val prefs = NusukPreferences(context)
        val settings = prefs.load()
        val cached = prefs.loadCachedTimings()
        val timings = explicitTimings?.takeIf { it.isNotEmpty() }
            ?: cached?.takeIf { it.matches(settings) }?.timings
            ?: OfflinePrayerCalculator.calculateToday(
                latitude = settings.latitude,
                longitude = settings.longitude,
                methodId = settings.methodId,
                asrSchool = settings.asrSchool,
                hijriOffsetDays = settings.hijriOffsetDays
            )

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

        // Schedule or cancel each of the 5 daily Adhan alarms & pre-prayer reminders
        PrayerKey.entries.filter { it.hasAdhan }.forEach { key ->
            val adhanReqCode = prayerRequestCode(key)
            val adhanPending = PendingIntent.getBroadcast(
                context,
                adhanReqCode,
                Intent(context, AlarmReceiver::class.java).apply {
                    action = ACTION_PRAYER_ADHAN
                    putExtra(EXTRA_PRAYER_KEY, key.name)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val preReqCode = preReminderRequestCode(key)
            val prePending = PendingIntent.getBroadcast(
                context,
                preReqCode,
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
                val minLead = if (justFiredPrayerKey == key) 60_000L else 1500L
                val triggerMillis = computeNextTriggerMillis(
                    rawTime = rawTime,
                    offsetMinutes = prayerOffset,
                    minLeadMillis = minLead
                )
                if (triggerMillis != null) {
                    scheduleExactOrFallback(
                        context = context,
                        alarmManager = alarmManager,
                        triggerMillis = triggerMillis,
                        requestCode = adhanReqCode,
                        operation = adhanPending,
                        canExact = canExact
                    )
                }
            }

            if (settings.prayerPreReminderMinutes <= 0 || !prayerAllowed || rawTime.isNullOrBlank()) {
                alarmManager.cancel(prePending)
            } else {
                val minLead = if (justFiredPrePrayerKey == key) 60_000L else 1500L
                val preMillis = computeNextTriggerMillis(
                    rawTime = rawTime,
                    offsetMinutes = prayerOffset - settings.prayerPreReminderMinutes,
                    minLeadMillis = minLead
                )
                if (preMillis != null) {
                    scheduleExactOrFallback(
                        context = context,
                        alarmManager = alarmManager,
                        triggerMillis = preMillis,
                        requestCode = preReqCode,
                        operation = prePending,
                        canExact = canExact
                    )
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
                rawTime = timings[PrayerKey.FAJR] ?: "05:15",
                offsetMinutes = 25 + settings.prayerOffsetMinutes(PrayerKey.FAJR),
                minLeadMillis = if (justFiredAdhkarCategory == "morning") 60_000L else 1500L
            )
            val eveningTrigger = computeNextTriggerMillis(
                rawTime = timings[PrayerKey.ASR] ?: "16:15",
                offsetMinutes = 25 + settings.prayerOffsetMinutes(PrayerKey.ASR),
                minLeadMillis = if (justFiredAdhkarCategory == "evening") 60_000L else 1500L
            )
            if (morningTrigger != null) {
                scheduleExactOrFallback(
                    context = context,
                    alarmManager = alarmManager,
                    triggerMillis = morningTrigger,
                    requestCode = REQ_MORNING_ADHKAR,
                    operation = morningPending,
                    canExact = canExact
                )
            }
            if (eveningTrigger != null) {
                scheduleExactOrFallback(
                    context = context,
                    alarmManager = alarmManager,
                    triggerMillis = eveningTrigger,
                    requestCode = REQ_EVENING_ADHKAR,
                    operation = eveningPending,
                    canExact = canExact
                )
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
            val kahfTrigger = computeNextFridayMillis(
                hour = 10,
                minute = 0,
                minLeadMillis = if (justFiredKahf) 60_000L else 1500L
            )
            scheduleExactOrFallback(
                context = context,
                alarmManager = alarmManager,
                triggerMillis = kahfTrigger,
                requestCode = REQ_FRIDAY_KAHF,
                operation = kahfPending,
                canExact = canExact
            )
        }

        // Daily background refresh at 00:05 AM so timings & audio stay updated even if user never opens app
        scheduleDailyRefreshAlarm(
            context = context,
            alarmManager = alarmManager,
            minLeadMillis = if (justFiredDailyRefresh) 60_000L else 1500L
        )
    }

    private fun scheduleDailyRefreshAlarm(
        context: Context,
        alarmManager: AlarmManager,
        minLeadMillis: Long
    ) {
        val pending = PendingIntent.getBroadcast(
            context,
            REQ_DAILY_REFRESH,
            Intent(context, AlarmReceiver::class.java).apply { action = ACTION_DAILY_REFRESH },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 5)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (target.timeInMillis <= now.timeInMillis + minLeadMillis) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }
        runCatching {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target.timeInMillis, pending)
        }.onFailure {
            runCatching {
                alarmManager.set(AlarmManager.RTC_WAKEUP, target.timeInMillis, pending)
            }
        }
    }

    private fun scheduleExactOrFallback(
        context: Context,
        alarmManager: AlarmManager,
        triggerMillis: Long,
        requestCode: Int,
        operation: PendingIntent,
        canExact: Boolean
    ) {
        if (canExact) {
            val alarmClockSet = runCatching {
                val showIntent = PendingIntent.getActivity(
                    context,
                    1000 + requestCode,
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

    private fun computeNextTriggerMillis(
        rawTime: String,
        offsetMinutes: Int,
        minLeadMillis: Long = 1500L
    ): Long? {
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
        if (target.timeInMillis <= now.timeInMillis + minLeadMillis) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }
        return target.timeInMillis
    }

    private fun computeNextFridayMillis(
        hour: Int,
        minute: Int,
        minLeadMillis: Long = 1500L
    ): Long {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        while (target.get(Calendar.DAY_OF_WEEK) != Calendar.FRIDAY ||
            target.timeInMillis <= now.timeInMillis + minLeadMillis
        ) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }
        return target.timeInMillis
    }
}

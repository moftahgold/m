package ly.zadalmuslim.app.nativealarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import ly.zadalmuslim.app.MainActivity
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.model.AdhanLogEntry
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.util.OfflinePrayerCalculator
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private const val TAG = "ZadAlarm"

interface SchedulerClock {
    fun nowMillis(): Long
    fun timeZone(): TimeZone
}

object SystemSchedulerClock : SchedulerClock {
    override fun nowMillis(): Long = System.currentTimeMillis()
    override fun timeZone(): TimeZone = TimeZone.getDefault()
}

object AlarmScheduler {
    const val ACTION_PRAYER_ADHAN = "ly.zadalmuslim.app.ACTION_PRAYER_ADHAN"
    const val ACTION_PRE_PRAYER_REMINDER = "ly.zadalmuslim.app.ACTION_PRE_PRAYER_REMINDER"
    const val ACTION_ADHKAR_BUBBLE = "ly.zadalmuslim.app.ACTION_ADHKAR_BUBBLE"
    const val ACTION_FRIDAY_KAHF = "ly.zadalmuslim.app.ACTION_FRIDAY_KAHF"
    const val ACTION_DAILY_REFRESH = "ly.zadalmuslim.app.ACTION_DAILY_REFRESH"
    const val ACTION_TEST_ADHAN_ALARM = "ly.zadalmuslim.app.ACTION_TEST_ADHAN_ALARM"
    const val ACTION_TEST_ADHKAR_BUBBLE = "ly.zadalmuslim.app.ACTION_TEST_ADHKAR_BUBBLE"

    const val EXTRA_PRAYER_KEY = "extra_prayer_key"
    const val EXTRA_PRE_REMINDER_MINUTES = "extra_pre_reminder_minutes"
    const val EXTRA_ADHKAR_CATEGORY = "extra_adhkar_category"
    const val EXTRA_IS_TEST = "extra_is_test"
    const val EXTRA_SCHEDULED_AT_MILLIS = "extra_scheduled_at_millis"
    const val EXTRA_LOG_ID = "extra_log_id"
    const val EXTRA_MUEZZIN_ID = "extra_muezzin_id"

    const val DAYS_TO_SCHEDULE = 7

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

    fun prayerDayRequestCode(key: PrayerKey, daySlot: Int): Int =
        1000 + daySlot * 10 + key.ordinal

    private fun legacyPrayerRequestCode(key: PrayerKey): Int = 100 + key.ordinal
    private fun preReminderRequestCode(key: PrayerKey): Int = 150 + key.ordinal
    private const val REQ_MORNING_ADHKAR = 201
    private const val REQ_EVENING_ADHKAR = 202
    private const val REQ_FRIDAY_KAHF = 205
    private const val REQ_DAILY_REFRESH = 210
    private const val REQ_DIAGNOSTIC_ADHAN = 221
    private const val REQ_DIAGNOSTIC_BUBBLE = 222
    private const val REQ_TEST_BATCH_BASE = 230

    fun canUseExactAlarms(context: Context): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    /**
     * Shared PendingIntent builder + AlarmManager scheduler used by both real 7-day prayer alarms
     * and the "Test all adhans" 2-minute interval test batch.
     */
    fun schedulePrayerAdhanIntent(
        context: Context,
        alarmManager: AlarmManager,
        prayerKey: PrayerKey,
        requestCode: Int,
        triggerMillis: Long,
        canExact: Boolean,
        isTest: Boolean,
        logId: String,
        timeZone: TimeZone = TimeZone.getDefault(),
        muezzinId: String = NusukPreferences(context).load().muezzinId
    ) {
        val op = PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, AlarmReceiver::class.java).apply {
                action = ACTION_PRAYER_ADHAN
                putExtra(EXTRA_PRAYER_KEY, prayerKey.name)
                putExtra(EXTRA_IS_TEST, isTest)
                putExtra(EXTRA_SCHEDULED_AT_MILLIS, triggerMillis)
                putExtra(EXTRA_LOG_ID, logId)
                putExtra(EXTRA_MUEZZIN_ID, muezzinId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val mode = scheduleExactOrFallback(
            context = context,
            alarmManager = alarmManager,
            triggerMillis = triggerMillis,
            requestCode = requestCode,
            operation = op,
            canExact = canExact,
            useAlarmClock = true,
            label = "adhan:${prayerKey.name}(test=$isTest,req=$requestCode)"
        )
        Log.i(TAG, "Scheduled ${prayerKey.name} req=$requestCode at ${formatDebugTime(triggerMillis, timeZone)} mode=$mode isTest=$isTest")
    }

    const val DEFAULT_TEST_INTERVAL_MILLIS = 2L * 60_000L

    fun cancelTestBatchAlarms(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val prayers = PrayerKey.entries.filter { it.hasAdhan }
        prayers.forEachIndexed { index, key ->
            cancelIfExists(
                context = context,
                alarmManager = alarmManager,
                requestCode = REQ_TEST_BATCH_BASE + index,
                action = ACTION_PRAYER_ADHAN,
                prayerKey = key
            )
        }
    }

    fun scheduleTestAllAdhans(
        context: Context,
        clock: SchedulerClock = SystemSchedulerClock,
        intervalMillis: Long = DEFAULT_TEST_INTERVAL_MILLIS,
        enableDiagnosticRestore: Boolean = false
    ): List<AdhanLogEntry> {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val prefs = NusukPreferences(context)
        val canExact = canUseExactAlarms(context)
        val nowMillis = clock.nowMillis()
        val safeInterval = intervalMillis.coerceAtLeast(10_000L)
        val prayers = PrayerKey.entries.filter { it.hasAdhan }

        cancelTestBatchAlarms(context)
        val entries = prayers.mapIndexed { index, key ->
            val reqCode = REQ_TEST_BATCH_BASE + index
            val triggerMillis = nowMillis + (index + 1) * safeInterval
            val logId = "batch_${nowMillis}_${key.name}"
            schedulePrayerAdhanIntent(
                context = context,
                alarmManager = alarmManager,
                prayerKey = key,
                requestCode = reqCode,
                triggerMillis = triggerMillis,
                canExact = canExact,
                isTest = true,
                logId = logId,
                timeZone = if (clock === SystemSchedulerClock) prefs.load().resolvedTimeZone() else clock.timeZone(),
                muezzinId = prefs.load().muezzinId
            )
            AdhanLogEntry(
                id = logId,
                prayerKey = key.name,
                prayerNameAr = key.nameAr,
                isTest = true,
                scheduledAtMillis = triggerMillis,
                audioStatus = context.getString(ly.zadalmuslim.app.R.string.scheduler_waiting_2m)
            )
        }
        entries.reversed().forEach { prefs.recordAdhanScheduled(it) }
        if (enableDiagnosticRestore) {
            prefs.saveDiagnosticAdhanTestState(
                ly.zadalmuslim.app.data.DiagnosticAdhanTestState(
                    testEnabled = true,
                    testStartTime = nowMillis,
                    nextPrayerIndex = 0,
                    remainingTestPrayers = prayers.size,
                    testIntervalMillis = safeInterval,
                    diagnosticModeEnabled = true
                )
            )
            Log.i(TAG, "scheduleTestAllAdhans: saved diagnostic restore state start=$nowMillis count=${prayers.size}")
        } else {
            // In normal/Release usage, do not auto-restore temporary test batches after reboot.
            prefs.clearDiagnosticAdhanTestState()
        }
        return entries
    }

    /**
     * Restores remaining "Test all adhans" alarms after reboot ONLY when diagnostic mode
     * was explicitly enabled and the saved batch has not expired.
     * Clears stale/disabled test state and cancels stray batch alarms otherwise.
     */
    fun restoreDiagnosticAdhanTestIfValid(
        context: Context,
        clock: SchedulerClock = SystemSchedulerClock
    ): List<AdhanLogEntry> {
        val prefs = NusukPreferences(context)
        val state = prefs.loadDiagnosticAdhanTestState()
        val prayers = PrayerKey.entries.filter { it.hasAdhan }
        if (!state.testEnabled ||
            !state.diagnosticModeEnabled ||
            state.testStartTime <= 0L ||
            state.testIntervalMillis <= 0L ||
            state.remainingTestPrayers <= 0 ||
            state.nextPrayerIndex >= prayers.size
        ) {
            if (state.testEnabled || state.diagnosticModeEnabled || state.testStartTime > 0L || state.remainingTestPrayers > 0) {
                Log.i(TAG, "restoreDiagnosticAdhanTestIfValid: clearing disabled/invalid test state")
                prefs.clearDiagnosticAdhanTestState()
                cancelTestBatchAlarms(context)
            }
            return emptyList()
        }

        val nowMillis = clock.nowMillis()
        if (state.testStartTime > nowMillis + 60_000L) {
            Log.w(TAG, "restoreDiagnosticAdhanTestIfValid: testStartTime is in the future (clock rollback), clearing state")
            prefs.clearDiagnosticAdhanTestState()
            cancelTestBatchAlarms(context)
            return emptyList()
        }
        val expiresAt = state.testStartTime + (prayers.size * state.testIntervalMillis) + state.testIntervalMillis
        if (nowMillis >= expiresAt) {
            Log.i(TAG, "restoreDiagnosticAdhanTestIfValid: diagnostic test expired, clearing state")
            prefs.clearDiagnosticAdhanTestState()
            cancelTestBatchAlarms(context)
            return emptyList()
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val canExact = canUseExactAlarms(context)
        val startIdx = state.nextPrayerIndex.coerceAtLeast(0)
        val restored = mutableListOf<AdhanLogEntry>()
        var firstFutureIndex = -1

        for (index in startIdx until prayers.size) {
            val key = prayers[index]
            val reqCode = REQ_TEST_BATCH_BASE + index
            cancelIfExists(context, alarmManager, reqCode, ACTION_PRAYER_ADHAN, key)
            val triggerMillis = state.testStartTime + (index + 1) * state.testIntervalMillis
            if (triggerMillis <= nowMillis + 1500L) continue
            if (firstFutureIndex == -1) firstFutureIndex = index
            val logId = "batch_${state.testStartTime}_${key.name}"
            schedulePrayerAdhanIntent(
                context = context,
                alarmManager = alarmManager,
                prayerKey = key,
                requestCode = reqCode,
                triggerMillis = triggerMillis,
                canExact = canExact,
                isTest = true,
                logId = logId,
                timeZone = if (clock === SystemSchedulerClock) prefs.load().resolvedTimeZone() else clock.timeZone(),
                muezzinId = prefs.load().muezzinId
            )
            restored.add(
                AdhanLogEntry(
                    id = logId,
                    prayerKey = key.name,
                    prayerNameAr = key.nameAr,
                    isTest = true,
                    scheduledAtMillis = triggerMillis,
                    audioStatus = context.getString(ly.zadalmuslim.app.R.string.scheduler_restored_after_reboot)
                )
            )
        }

        if (restored.isEmpty() || firstFutureIndex == -1) {
            Log.i(TAG, "restoreDiagnosticAdhanTestIfValid: no future test prayers left, clearing state")
            prefs.clearDiagnosticAdhanTestState()
            return emptyList()
        }

        prefs.saveDiagnosticAdhanTestState(
            state.copy(
                nextPrayerIndex = firstFutureIndex,
                remainingTestPrayers = restored.size
            )
        )
        Log.i(TAG, "restoreDiagnosticAdhanTestIfValid: restored ${restored.size} remaining test prayers from index=$firstFutureIndex")
        return restored
    }

    fun scheduleDiagnosticAdhanTest(
        context: Context,
        prayerKey: PrayerKey = PrayerKey.ASR,
        delaySeconds: Int = 5,
        clock: SchedulerClock = SystemSchedulerClock
    ): DiagnosticAlarmScheduleResult {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val canExact = canUseExactAlarms(context)
        val nowMillis = clock.nowMillis()
        val triggerMillis = nowMillis + (delaySeconds.coerceIn(2, 60) * 1000L)
        val logId = "diag5s_${nowMillis}_${prayerKey.name}"
        val muezzinId = NusukPreferences(context).load().muezzinId
        val op = PendingIntent.getBroadcast(
            context,
            REQ_DIAGNOSTIC_ADHAN,
            Intent(context, AlarmReceiver::class.java).apply {
                action = ACTION_TEST_ADHAN_ALARM
                putExtra(EXTRA_PRAYER_KEY, prayerKey.name)
                putExtra(EXTRA_IS_TEST, true)
                putExtra(EXTRA_SCHEDULED_AT_MILLIS, triggerMillis)
                putExtra(EXTRA_LOG_ID, logId)
                putExtra(EXTRA_MUEZZIN_ID, muezzinId)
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
        NusukPreferences(context).recordAdhanScheduled(
            AdhanLogEntry(
                id = logId,
                prayerKey = prayerKey.name,
                prayerNameAr = prayerKey.nameAr,
                isTest = true,
                scheduledAtMillis = triggerMillis,
                audioStatus = context.getString(ly.zadalmuslim.app.R.string.scheduler_waiting_5s)
            )
        )
        return DiagnosticAlarmScheduleResult(triggerMillis, canExact)
    }

    fun scheduleDiagnosticBubbleTest(
        context: Context,
        category: String = "morning",
        delaySeconds: Int = 5,
        clock: SchedulerClock = SystemSchedulerClock
    ): DiagnosticAlarmScheduleResult {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val canExact = canUseExactAlarms(context)
        val triggerMillis = clock.nowMillis() + (delaySeconds.coerceIn(2, 60) * 1000L)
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
        val adhanCount = PrayerKey.entries.filter { it.hasAdhan }.sumOf { key ->
            (0 until DAYS_TO_SCHEDULE).count { slot ->
                PendingIntent.getBroadcast(
                    context,
                    prayerDayRequestCode(key, slot),
                    Intent(context, AlarmReceiver::class.java).apply {
                        action = ACTION_PRAYER_ADHAN
                        putExtra(EXTRA_PRAYER_KEY, key.name)
                    },
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
                ) != null
            }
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
        val prefs = NusukPreferences(context)
        val scheduleNote = prefs.loadLastAlarmScheduleInfo()
        val lastFiredNote = prefs.loadLastAlarmFiredInfo()
        val modeText = context.getString(
            if (canExact) ly.zadalmuslim.app.R.string.scheduler_mode_exact_full
            else ly.zadalmuslim.app.R.string.scheduler_mode_inexact_full
        )
        // Keep Locale.US here so scheduled counts always render as Latin digits matching "(7 أيام)"
        // and diagnostic tests regardless of the device's Arabic digit numbering settings.
        val baseLine = String.format(
            Locale.US,
            context.getString(ly.zadalmuslim.app.R.string.scheduler_summary_line),
            adhanCount,
            preCount,
            bubbleCount,
            modeText
        )
        val summaryLine = buildString {
            append(baseLine)
            if (scheduleNote.isNotBlank()) {
                append("\n")
                append(scheduleNote)
            }
            if (lastFiredNote.isNotBlank()) {
                append("\n")
                append(lastFiredNote)
            }
        }
        return AlarmDiagnosticSummary(
            canScheduleExactAlarms = canExact,
            scheduledAdhanCount = adhanCount,
            scheduledPreReminderCount = preCount,
            scheduledBubbleCount = bubbleCount,
            summaryLineAr = summaryLine
        )
    }

    fun ensureDailyRefreshScheduled(context: Context, clock: SchedulerClock = SystemSchedulerClock) {
        Log.i(TAG, "ensureDailyRefreshScheduled: unconditionally invoking idempotent rescheduleAll")
        rescheduleAll(context, clock = clock)
    }

    fun rescheduleAll(
        context: Context,
        explicitTimings: Map<PrayerKey, String>? = null,
        justFiredPrayerKey: PrayerKey? = null,
        justFiredPrePrayerKey: PrayerKey? = null,
        justFiredAdhkarCategory: String? = null,
        justFiredKahf: Boolean = false,
        justFiredDailyRefresh: Boolean = false,
        clock: SchedulerClock = SystemSchedulerClock
    ): Int {
        val nowMillis = clock.nowMillis()
        val prefs = NusukPreferences(context)
        val settings = prefs.load()
        val timeZone = if (clock === SystemSchedulerClock) {
            settings.resolvedTimeZone()
        } else {
            clock.timeZone()
        }
        val cached = prefs.loadCachedTimings(nowMillis = nowMillis, timeZone = timeZone)

        Log.i(
            TAG,
            "rescheduleAll START now=${formatDebugTime(nowMillis, timeZone)} tz=${timeZone.id} autoAdhan=${settings.autoAdhanEnabled} muezzin=${settings.muezzinId} city=${settings.cityNameAr}"
        )

        val todayDateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            this.timeZone = timeZone
        }.format(Date(nowMillis))
        val validCachedTimings = cached?.takeIf {
            it.matches(settings, timeZone.id, expectedDate = todayDateStr)
        }?.timings
        if (cached != null && validCachedTimings == null) {
            Log.i(
                TAG,
                "Ignoring stale/mismatched cached timings (cachedDate=${cached.cachedDate} expected=$todayDateStr cachedTz=${cached.timeZoneId} currentTz=${timeZone.id})"
            )
        }

        // Build per-day timings across dayOffset 0..7 so every day uses accurate astronomical times
        // for that specific calendar date and current timezone (plus day 0 API/explicit timings when valid).
        val dayTimingsMap = (0..DAYS_TO_SCHEDULE).associateWith { dayOffset ->
            if (dayOffset == 0) {
                explicitTimings?.takeIf { it.isNotEmpty() }
                    ?: validCachedTimings
                    ?: calculateForDayOffset(settings, nowMillis, timeZone, dayOffset = 0)
            } else {
                calculateForDayOffset(settings, nowMillis, timeZone, dayOffset = dayOffset)
            }
        }

        val todayTimings = dayTimingsMap.getValue(0)
        val tomorrowTimings = dayTimingsMap.getValue(1)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

        var soonestAdhanKey: PrayerKey? = null
        var soonestAdhanMillis = Long.MAX_VALUE
        var scheduledAdhansTotal = 0
        var lastScheduleMode = if (canExact) "alarmClock" else "inexact"

        // Schedule or cancel all 5 Adhan prayers for the next 7 days (unique requestCode per daySlot + prayer)
        // plus pre-prayer reminders for the next upcoming occurrence.
        PrayerKey.entries.filter { it.hasAdhan }.forEach { key ->
            // Clean up legacy 1-day requestCode from older builds if present
            cancelIfExists(
                context = context,
                alarmManager = alarmManager,
                requestCode = legacyPrayerRequestCode(key),
                action = ACTION_PRAYER_ADHAN,
                prayerKey = key
            )

            val prayerAllowed = settings.isPrayerAdhanEnabled(key)
            val prayerOffset = settings.prayerOffsetMinutes(key)

            if (!settings.autoAdhanEnabled || !prayerAllowed) {
                for (slot in 0 until DAYS_TO_SCHEDULE) {
                    cancelPrayerSlot(context, alarmManager, key, slot)
                }
            } else {
                val minLead = if (justFiredPrayerKey == key) 60_000L else 1500L
                val upcomingTriggers = mutableListOf<Long>()
                for (dayOffset in 0..DAYS_TO_SCHEDULE) {
                    if (upcomingTriggers.size >= DAYS_TO_SCHEDULE) break
                    val rawTime = dayTimingsMap[dayOffset]?.get(key) ?: continue
                    val triggerMillis = computeTriggerMillisOnDay(
                        baseNowMillis = nowMillis,
                        timeZone = timeZone,
                        dayOffset = dayOffset,
                        rawTime = rawTime,
                        offsetMinutes = prayerOffset
                    ) ?: continue
                    if (triggerMillis > nowMillis + minLead) {
                        upcomingTriggers.add(triggerMillis)
                    }
                }

                val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                    this.timeZone = timeZone
                }
                for (slot in 0 until DAYS_TO_SCHEDULE) {
                    val triggerMillis = upcomingTriggers.getOrNull(slot)
                    cancelPrayerSlot(context, alarmManager, key, slot)
                    if (triggerMillis != null) {
                        val reqCode = prayerDayRequestCode(key, slot)
                        val triggerDateStr = dateFmt.format(Date(triggerMillis))
                        val logId = "real_${key.name}_${triggerDateStr}_adhan"
                        schedulePrayerAdhanIntent(
                            context = context,
                            alarmManager = alarmManager,
                            prayerKey = key,
                            requestCode = reqCode,
                            triggerMillis = triggerMillis,
                            canExact = canExact,
                            isTest = false,
                            logId = logId,
                            timeZone = timeZone,
                            muezzinId = settings.muezzinId
                        )
                        scheduledAdhansTotal++
                        if (triggerMillis < soonestAdhanMillis) {
                            soonestAdhanMillis = triggerMillis
                            soonestAdhanKey = key
                            lastScheduleMode = if (canExact) "alarmClock" else "inexact"
                        }
                    }
                }
            }

            // Pre-prayer reminder (next upcoming occurrence)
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

            val rawTodayTime = todayTimings[key]
            if (settings.prayerPreReminderMinutes <= 0 || !prayerAllowed || rawTodayTime.isNullOrBlank()) {
                alarmManager.cancel(prePending)
            } else {
                val minLead = if (justFiredPrePrayerKey == key) 60_000L else 1500L
                val preMillis = computeNextTriggerMillis(
                    rawTime = rawTodayTime,
                    offsetMinutes = prayerOffset - settings.prayerPreReminderMinutes,
                    minLeadMillis = minLead,
                    nowMillis = nowMillis,
                    timeZone = timeZone,
                    tomorrowRawTime = tomorrowTimings[key],
                    settings = settings,
                    prayerKey = key
                )
                if (preMillis != null) {
                    val preMode = scheduleExactOrFallback(
                        context = context,
                        alarmManager = alarmManager,
                        triggerMillis = preMillis,
                        requestCode = preReqCode,
                        operation = prePending,
                        canExact = canExact,
                        useAlarmClock = false,
                        label = "preReminder:${key.name}"
                    )
                    Log.i(TAG, "Scheduled pre-reminder ${key.name} req=$preReqCode at ${formatDebugTime(preMillis, timeZone)} mode=$preMode")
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
                rawTime = todayTimings[PrayerKey.FAJR] ?: "05:15",
                offsetMinutes = 25 + settings.prayerOffsetMinutes(PrayerKey.FAJR),
                minLeadMillis = if (justFiredAdhkarCategory == "morning") 60_000L else 1500L,
                nowMillis = nowMillis,
                timeZone = timeZone,
                tomorrowRawTime = tomorrowTimings[PrayerKey.FAJR],
                settings = settings,
                prayerKey = PrayerKey.FAJR
            )
            val eveningTrigger = computeNextTriggerMillis(
                rawTime = todayTimings[PrayerKey.ASR] ?: "16:15",
                offsetMinutes = 25 + settings.prayerOffsetMinutes(PrayerKey.ASR),
                minLeadMillis = if (justFiredAdhkarCategory == "evening") 60_000L else 1500L,
                nowMillis = nowMillis,
                timeZone = timeZone,
                tomorrowRawTime = tomorrowTimings[PrayerKey.ASR],
                settings = settings,
                prayerKey = PrayerKey.ASR
            )
            if (morningTrigger != null) {
                val mMode = scheduleExactOrFallback(
                    context = context,
                    alarmManager = alarmManager,
                    triggerMillis = morningTrigger,
                    requestCode = REQ_MORNING_ADHKAR,
                    operation = morningPending,
                    canExact = canExact,
                    useAlarmClock = false,
                    label = "adhkar:morning"
                )
                Log.i(TAG, "Scheduled morning adhkar bubble at ${formatDebugTime(morningTrigger, timeZone)} mode=$mMode")
            }
            if (eveningTrigger != null) {
                val eMode = scheduleExactOrFallback(
                    context = context,
                    alarmManager = alarmManager,
                    triggerMillis = eveningTrigger,
                    requestCode = REQ_EVENING_ADHKAR,
                    operation = eveningPending,
                    canExact = canExact,
                    useAlarmClock = false,
                    label = "adhkar:evening"
                )
                Log.i(TAG, "Scheduled evening adhkar bubble at ${formatDebugTime(eveningTrigger, timeZone)} mode=$eMode")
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
                minLeadMillis = if (justFiredKahf) 60_000L else 1500L,
                nowMillis = nowMillis,
                timeZone = timeZone
            )
            val kahfMode = scheduleExactOrFallback(
                context = context,
                alarmManager = alarmManager,
                triggerMillis = kahfTrigger,
                requestCode = REQ_FRIDAY_KAHF,
                operation = kahfPending,
                canExact = canExact,
                useAlarmClock = false,
                label = "fridayKahf"
            )
            Log.i(TAG, "Scheduled Friday Kahf reminder at ${formatDebugTime(kahfTrigger, timeZone)} mode=$kahfMode")
        }

        // Daily background refresh at 00:05 AM so timings & audio stay updated even if user never opens app
        scheduleDailyRefreshAlarm(
            context = context,
            alarmManager = alarmManager,
            minLeadMillis = if (justFiredDailyRefresh) 60_000L else 1500L,
            canExact = canExact,
            clock = clock
        )

        val soonestKey = soonestAdhanKey
        val scheduleNote = if (soonestKey != null && soonestAdhanMillis < Long.MAX_VALUE) {
            val fmt = SimpleDateFormat("HH:mm", Locale.US).apply { this.timeZone = timeZone }
            val timeStr = fmt.format(Date(soonestAdhanMillis))
            val modeLabel = context.getString(
                if (canExact) ly.zadalmuslim.app.R.string.scheduler_mode_exact
                else ly.zadalmuslim.app.R.string.scheduler_mode_inexact
            )
            prefs.recordAdhanScheduled(
                AdhanLogEntry(
                    id = "real_${soonestKey.name}_${soonestAdhanMillis / 60_000L}",
                    prayerKey = soonestKey.name,
                    prayerNameAr = soonestKey.nameAr,
                    isTest = false,
                    scheduledAtMillis = soonestAdhanMillis,
                    audioStatus = context.getString(ly.zadalmuslim.app.R.string.scheduler_waiting_mode, modeLabel)
                )
            )
            context.getString(
                ly.zadalmuslim.app.R.string.scheduler_next_scheduled,
                timeStr,
                soonestKey.nameAr,
                modeLabel
            )
        } else {
            context.getString(ly.zadalmuslim.app.R.string.scheduler_auto_disabled)
        }
        prefs.saveLastAlarmScheduleInfo(scheduleNote)
        Log.i(
            TAG,
            "rescheduleAll END totalAdhans=$scheduledAdhansTotal canExact=$canExact mode=$lastScheduleMode summary='$scheduleNote'"
        )
        return scheduledAdhansTotal
    }

    private fun calculateForDayOffset(
        settings: ly.zadalmuslim.app.data.NusukSettingsSnapshot,
        baseNowMillis: Long,
        timeZone: TimeZone,
        dayOffset: Int
    ): Map<PrayerKey, String> {
        val dayCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = baseNowMillis
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, dayOffset)
        }
        return OfflinePrayerCalculator.calculateToday(
            latitude = settings.latitude,
            longitude = settings.longitude,
            methodId = settings.methodId,
            calendar = dayCal,
            asrSchool = settings.asrSchool,
            hijriOffsetDays = settings.hijriOffsetDays
        )
    }

    private fun cancelPrayerSlot(
        context: Context,
        alarmManager: AlarmManager,
        key: PrayerKey,
        slot: Int
    ) {
        cancelIfExists(
            context = context,
            alarmManager = alarmManager,
            requestCode = prayerDayRequestCode(key, slot),
            action = ACTION_PRAYER_ADHAN,
            prayerKey = key
        )
    }

    private fun cancelIfExists(
        context: Context,
        alarmManager: AlarmManager,
        requestCode: Int,
        action: String,
        prayerKey: PrayerKey
    ) {
        val existing = PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, AlarmReceiver::class.java).apply {
                this.action = action
                putExtra(EXTRA_PRAYER_KEY, prayerKey.name)
            },
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        alarmManager.cancel(existing)
        existing.cancel()
    }

    private fun scheduleDailyRefreshAlarm(
        context: Context,
        alarmManager: AlarmManager,
        minLeadMillis: Long,
        canExact: Boolean = canUseExactAlarms(context),
        clock: SchedulerClock = SystemSchedulerClock
    ) {
        val pending = PendingIntent.getBroadcast(
            context,
            REQ_DAILY_REFRESH,
            Intent(context, AlarmReceiver::class.java).apply { action = ACTION_DAILY_REFRESH },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val nowMillis = clock.nowMillis()
        val timeZone = if (clock === SystemSchedulerClock) {
            NusukPreferences(context).load().resolvedTimeZone()
        } else {
            clock.timeZone()
        }
        val target = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 5)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (target.timeInMillis <= nowMillis + minLeadMillis) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }
        val exactAllowed = canExact && canUseExactAlarms(context)
        if (exactAllowed) {
            val exactSet = runCatching {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target.timeInMillis, pending)
            }.onFailure { err ->
                Log.w(TAG, "scheduleDailyRefreshAlarm: setExactAndAllowWhileIdle failed", err)
            }.isSuccess
            if (exactSet) {
                Log.i(TAG, "Scheduled dailyRefresh at ${formatDebugTime(target.timeInMillis, timeZone)} mode=exact")
                return
            }
        }
        runCatching {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target.timeInMillis, pending)
            Log.i(TAG, "Scheduled dailyRefresh at ${formatDebugTime(target.timeInMillis, timeZone)} mode=inexact (exactAllowed=$exactAllowed)")
        }.onFailure { err ->
            Log.w(TAG, "scheduleDailyRefreshAlarm: setAndAllowWhileIdle failed, trying set()", err)
            runCatching {
                alarmManager.set(AlarmManager.RTC_WAKEUP, target.timeInMillis, pending)
                Log.i(TAG, "Scheduled dailyRefresh at ${formatDebugTime(target.timeInMillis, timeZone)} mode=inexact_set")
            }.onFailure { fallbackErr ->
                Log.e(TAG, "scheduleDailyRefreshAlarm: all scheduling methods failed", fallbackErr)
            }
        }
    }

    private fun scheduleExactOrFallback(
        context: Context,
        alarmManager: AlarmManager,
        triggerMillis: Long,
        requestCode: Int,
        operation: PendingIntent,
        canExact: Boolean,
        useAlarmClock: Boolean = true,
        label: String = "req=$requestCode"
    ): String {
        if (canExact) {
            if (useAlarmClock) {
                val alarmClockSet = runCatching {
                    val showIntent = PendingIntent.getActivity(
                        context,
                        5000 + requestCode,
                        Intent(context, MainActivity::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    alarmManager.setAlarmClock(
                        AlarmManager.AlarmClockInfo(triggerMillis, showIntent),
                        operation
                    )
                }.onFailure { err ->
                    Log.w(TAG, "scheduleExactOrFallback($label): setAlarmClock failed", err)
                }.isSuccess
                if (alarmClockSet) return "alarmClock"
            }

            val exactIdleSet = runCatching {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerMillis,
                    operation
                )
            }.onFailure { err ->
                Log.w(TAG, "scheduleExactOrFallback($label): setExactAndAllowWhileIdle failed", err)
            }.isSuccess
            if (exactIdleSet) return "exact"
        }

        val idleFallback = runCatching {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, operation)
        }.onFailure { err ->
            Log.w(TAG, "scheduleExactOrFallback($label): setAndAllowWhileIdle failed", err)
        }.isSuccess
        if (idleFallback) return "inexact"

        runCatching {
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerMillis, operation)
        }.onFailure { err ->
            Log.e(TAG, "scheduleExactOrFallback($label): AlarmManager.set fallback failed", err)
        }
        return "inexact"
    }

    private fun formatDebugTime(millis: Long, timeZone: TimeZone = TimeZone.getDefault()): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { this.timeZone = timeZone }.format(Date(millis))

    fun computeTriggerMillisOnDay(
        baseNowMillis: Long,
        timeZone: TimeZone,
        dayOffset: Int,
        rawTime: String,
        offsetMinutes: Int
    ): Long? {
        val clean = rawTime.substringBefore(" ").trim()
        val parts = clean.split(":")
        if (parts.size < 2) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null

        val target = Calendar.getInstance(timeZone).apply {
            timeInMillis = baseNowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, dayOffset)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            add(Calendar.MINUTE, offsetMinutes)
        }
        return target.timeInMillis
    }

    internal fun computeNextTriggerMillis(
        rawTime: String,
        offsetMinutes: Int,
        minLeadMillis: Long = 1500L,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
        tomorrowRawTime: String? = null,
        settings: ly.zadalmuslim.app.data.NusukSettingsSnapshot? = null,
        prayerKey: PrayerKey? = null
    ): Long? {
        val day0 = computeTriggerMillisOnDay(
            baseNowMillis = nowMillis,
            timeZone = timeZone,
            dayOffset = 0,
            rawTime = rawTime,
            offsetMinutes = offsetMinutes
        ) ?: return null
        if (day0 > nowMillis + minLeadMillis) return day0

        val resolvedTomorrowRaw = tomorrowRawTime
            ?: if (settings != null && prayerKey != null) {
                calculateForDayOffset(settings, nowMillis, timeZone, dayOffset = 1)[prayerKey]
            } else {
                null
            }
            ?: rawTime

        val day1 = computeTriggerMillisOnDay(
            baseNowMillis = nowMillis,
            timeZone = timeZone,
            dayOffset = 1,
            rawTime = resolvedTomorrowRaw,
            offsetMinutes = offsetMinutes
        ) ?: return null
        if (day1 > nowMillis + minLeadMillis) return day1

        val resolvedDay2Raw = if (settings != null && prayerKey != null) {
            calculateForDayOffset(settings, nowMillis, timeZone, dayOffset = 2)[prayerKey] ?: resolvedTomorrowRaw
        } else {
            resolvedTomorrowRaw
        }
        return computeTriggerMillisOnDay(
            baseNowMillis = nowMillis,
            timeZone = timeZone,
            dayOffset = 2,
            rawTime = resolvedDay2Raw,
            offsetMinutes = offsetMinutes
        )
    }

    internal fun computeNextFridayMillis(
        hour: Int,
        minute: Int,
        minLeadMillis: Long = 1500L,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val target = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        while (target.get(Calendar.DAY_OF_WEEK) != Calendar.FRIDAY ||
            target.timeInMillis <= nowMillis + minLeadMillis
        ) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }
        return target.timeInMillis
    }
}

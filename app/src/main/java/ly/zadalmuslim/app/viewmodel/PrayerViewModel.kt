package ly.zadalmuslim.app.viewmodel

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.data.AdhanAudioRepository
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.data.NusukSettingsSnapshot
import ly.zadalmuslim.app.model.HijriDateInfo
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.nativealarm.AlarmScheduler
import ly.zadalmuslim.app.nativealarm.FloatingBubbleService
import ly.zadalmuslim.app.nativealarm.PermissionHelper
import ly.zadalmuslim.app.network.IslamicRepository
import ly.zadalmuslim.app.util.AdhanAudioCache
import ly.zadalmuslim.app.util.OfflinePrayerCalculator
import ly.zadalmuslim.app.util.PrayerTimeFormatter
import ly.zadalmuslim.app.widget.ZadPrayerWidgetProvider
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Feature ViewModel owning prayer calculation, online refresh/cache fallback, live clock ticker,
 * per-prayer toggles/offsets, diagnostic alarm tests, and Room-backed adhan execution logs.
 */
class PrayerViewModel(
    private val appContext: Context,
    private val prefs: NusukPreferences,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<NusukUiState>,
    private val updateSettings: ((NusukSettingsSnapshot) -> NusukSettingsSnapshot) -> Unit
) : ViewModel() {

    private var rawTimings: Map<PrayerKey, String> = emptyMap()

    fun currentTimings(): Map<PrayerKey, String> = rawTimings

    fun loadInitialData(initialSettings: NusukSettingsSnapshot, initialTz: TimeZone, nowMillis: Long): Pair<HijriDateInfo, String> {
        val cached = prefs.loadCachedTimings(nowMillis = nowMillis, timeZone = initialTz)
            ?.takeIf { it.matches(initialSettings, initialTz.id) }
        rawTimings = cached?.timings?.takeIf { it.isNotEmpty() }
            ?: OfflinePrayerCalculator.calculateToday(
                latitude = initialSettings.latitude,
                longitude = initialSettings.longitude,
                methodId = initialSettings.methodId,
                calendar = Calendar.getInstance(initialTz).apply { timeInMillis = nowMillis },
                asrSchool = initialSettings.asrSchool,
                hijriOffsetDays = initialSettings.hijriOffsetDays
            )
        val initialHijri = if (cached != null && cached.hijriDay.isNotBlank()) {
            OfflinePrayerCalculator.adjustHijriDate(
                raw = HijriDateInfo(
                    day = cached.hijriDay,
                    monthAr = cached.hijriMonth,
                    year = cached.hijriYear,
                    weekdayAr = cached.weekdayAr,
                    monthNumber = cached.hijriMonthNumber
                ),
                hijriOffsetDays = initialSettings.hijriOffsetDays,
                fallbackNowMillis = nowMillis,
                timeZone = initialTz
            )
        } else {
            OfflinePrayerCalculator.calculateTodayHijri(nowMillis, initialSettings.hijriOffsetDays, initialTz)
        }
        val initialGregorian = cached?.gregorianDate?.takeIf { it.isNotBlank() }
            ?: SimpleDateFormat("EEEE d MMMM yyyy", Locale.forLanguageTag("ar")).apply {
                timeZone = initialTz
            }.format(Date(nowMillis))
        return initialHijri to initialGregorian
    }

    fun startObserversAndTicker() {
        scope.launch {
            prefs.diagnosticChangesFlow().collect { updateAlarmDiagnostics() }
        }
        scope.launch {
            prefs.diagnosticsRepository.observeLogs().collect { logs ->
                uiState.update { it.copy(adhanLogs = logs) }
            }
        }
        AlarmScheduler.rescheduleAll(appContext, rawTimings)
        updateAlarmDiagnostics()
        startClockTicker()
        refreshPrayerTimes()
    }

    private fun startClockTicker() {
        scope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                val settings = uiState.value.settings
                val settingsTz = settings.resolvedTimeZone()
                val clockText = PrayerTimeFormatter.formatClock(now, settings.use24HourFormat, settingsTz)
                val isFriday = Calendar.getInstance(settingsTz).apply { timeInMillis = now }
                    .get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY
                if (rawTimings.isNotEmpty()) {
                    val computed = PrayerTimeFormatter.computeSchedule(
                        rawTimings, now, settings.use24HourFormat, settings.prayerTimeOffsets, settingsTz
                    )
                    uiState.update {
                        it.copy(
                            liveClockText = clockText,
                            isFridayToday = isFriday,
                            prayerItems = computed.items,
                            nextPrayerNameAr = computed.nextPrayerNameAr,
                            nextPrayerRemaining = computed.nextPrayerRemaining
                        )
                    }
                } else {
                    uiState.update { it.copy(liveClockText = clockText, isFridayToday = isFriday) }
                }
                delay(1000L)
            }
        }
    }

    fun onLocationUpdated(latitude: Double, longitude: Double, timeZone: TimeZone, resetDateUi: Boolean) {
        val updated = uiState.value.settings
        val nowMillis = System.currentTimeMillis()
        rawTimings = OfflinePrayerCalculator.calculateToday(
            latitude = latitude,
            longitude = longitude,
            methodId = updated.methodId,
            calendar = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis },
            asrSchool = updated.asrSchool,
            hijriOffsetDays = updated.hijriOffsetDays
        )
        if (resetDateUi) {
            uiState.update {
                it.copy(
                    hijriDate = OfflinePrayerCalculator.calculateTodayHijri(nowMillis, updated.hijriOffsetDays, timeZone),
                    gregorianDate = SimpleDateFormat("EEEE d MMMM yyyy", Locale.forLanguageTag("ar")).apply {
                        this.timeZone = timeZone
                    }.format(Date(nowMillis)),
                    lastTimingsUpdatedMillis = 0L,
                    isUsingSavedCacheOffline = false
                )
            }
        }
        recomputeScheduleAndReschedule()
        refreshPrayerTimes()
    }

    fun refreshPrayerTimes() {
        val settings = uiState.value.settings
        val requestTz = settings.resolvedTimeZone()
        val requestNowMillis = System.currentTimeMillis()
        scope.launch {
            uiState.update { it.copy(isLoadingPrayers = true, prayerError = null) }
            runCatching {
                withContext(Dispatchers.IO) {
                    IslamicRepository.fetchPrayerTimes(
                        latitude = settings.latitude,
                        longitude = settings.longitude,
                        methodId = settings.methodId,
                        asrSchool = settings.asrSchool,
                        hijriOffsetDays = settings.hijriOffsetDays,
                        timeZone = requestTz,
                        nowMillis = requestNowMillis
                    )
                }
            }.onSuccess { result ->
                val latestBefore = uiState.value.settings
                val resolvedTz = if (
                    result.resolvedTimeZoneId.isNotBlank() &&
                    NusukSettingsSnapshot.isValidTimeZoneId(result.resolvedTimeZoneId)
                ) TimeZone.getTimeZone(result.resolvedTimeZoneId) else latestBefore.resolvedTimeZone()

                if (resolvedTz.id != latestBefore.timeZoneId &&
                    (latestBefore.isGpsActive || latestBefore.cityId.startsWith("custom"))
                ) {
                    updateSettings { it.copy(timeZoneId = resolvedTz.id) }
                }
                val latest = uiState.value.settings
                val updatedAt = System.currentTimeMillis()
                val adjustedHijri = OfflinePrayerCalculator.adjustHijriDate(
                    result.rawHijriDate, latest.hijriOffsetDays, updatedAt, resolvedTz
                )
                rawTimings = result.timings
                prefs.saveCachedTimings(
                    result.timings, result.rawHijriDate.day, result.rawHijriDate.monthAr,
                    result.rawHijriDate.year, result.rawHijriDate.weekdayAr, result.gregorianDate,
                    result.rawHijriDate.monthNumber, latest.methodId, latest.asrSchool,
                    latest.latitude, latest.longitude, latest.prayerTimeOffsets, updatedAt, resolvedTz
                )
                AlarmScheduler.rescheduleAll(appContext, result.timings)
                updateAlarmDiagnostics()
                ZadPrayerWidgetProvider.requestUpdate(appContext)
                AdhanAudioRepository.refreshLocalStates(appContext)
                val computed = PrayerTimeFormatter.computeSchedule(
                    result.timings, updatedAt, latest.use24HourFormat, latest.prayerTimeOffsets, resolvedTz
                )
                uiState.update {
                    it.copy(
                        isLoadingPrayers = false, prayerError = null,
                        lastTimingsUpdatedMillis = updatedAt, isUsingSavedCacheOffline = false,
                        hijriDate = adjustedHijri, gregorianDate = result.gregorianDate,
                        prayerItems = computed.items, nextPrayerNameAr = computed.nextPrayerNameAr,
                        nextPrayerRemaining = computed.nextPrayerRemaining
                    )
                }
            }.onFailure {
                handleOfflinePrayerFallback()
            }
        }
    }

    private fun handleOfflinePrayerFallback() {
        val latest = uiState.value.settings
        val latestTz = latest.resolvedTimeZone()
        val now = System.currentTimeMillis()
        val matchingCache = prefs.loadCachedTimings(nowMillis = now, timeZone = latestTz)
            ?.takeIf { it.matches(latest, latestTz.id) }
        if (matchingCache != null && matchingCache.timings.isNotEmpty()) {
            rawTimings = matchingCache.timings
            val fmt = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = latestTz }
                .format(Date(matchingCache.lastUpdatedMillis))
            recomputeScheduleAndReschedule()
            uiState.update {
                it.copy(
                    isLoadingPrayers = false,
                    lastTimingsUpdatedMillis = matchingCache.lastUpdatedMillis,
                    isUsingSavedCacheOffline = true,
                    prayerError = appContext.getString(R.string.msg_prayer_offline_cache, fmt)
                )
            }
        } else {
            rawTimings = OfflinePrayerCalculator.calculateToday(
                latest.latitude, latest.longitude, latest.methodId,
                Calendar.getInstance(latestTz).apply { timeInMillis = now },
                latest.asrSchool, latest.hijriOffsetDays
            )
            recomputeScheduleAndReschedule()
            uiState.update {
                it.copy(
                    isLoadingPrayers = false,
                    isUsingSavedCacheOffline = false,
                    prayerError = appContext.getString(R.string.msg_prayer_offline_local)
                )
            }
        }
    }

    fun selectCalculationMethod(methodId: Int) {
        prefs.clearCachedTimings()
        updateSettings { it.copy(methodId = methodId) }
        val u = uiState.value.settings
        rawTimings = OfflinePrayerCalculator.calculateToday(
            u.latitude, u.longitude, methodId, Calendar.getInstance(u.resolvedTimeZone()), u.asrSchool, u.hijriOffsetDays
        )
        recomputeScheduleAndReschedule()
        refreshPrayerTimes()
    }

    fun setAsrSchool(asrSchool: Int) {
        val safe = asrSchool.coerceIn(0, 1)
        prefs.clearCachedTimings()
        updateSettings { it.copy(asrSchool = safe) }
        val u = uiState.value.settings
        rawTimings = OfflinePrayerCalculator.calculateToday(
            u.latitude, u.longitude, u.methodId, Calendar.getInstance(u.resolvedTimeZone()), safe, u.hijriOffsetDays
        )
        recomputeScheduleAndReschedule()
        refreshPrayerTimes()
    }

    fun setHijriOffsetDays(offsetDays: Int) {
        val safe = offsetDays.coerceIn(-2, 2)
        updateSettings { it.copy(hijriOffsetDays = safe) }
        val u = uiState.value.settings
        val tz = u.resolvedTimeZone()
        val now = System.currentTimeMillis()
        val cached = prefs.loadCachedTimings(now, tz)?.takeIf { it.matches(u, tz.id) }
        val updatedHijri = if (cached != null && cached.hijriDay.isNotBlank()) {
            OfflinePrayerCalculator.adjustHijriDate(
                HijriDateInfo(cached.hijriDay, cached.hijriMonth, cached.hijriYear, cached.weekdayAr, cached.hijriMonthNumber),
                safe, now, tz
            )
        } else OfflinePrayerCalculator.calculateTodayHijri(now, safe, tz)
        if (cached == null || cached.timings.isEmpty()) {
            rawTimings = OfflinePrayerCalculator.calculateToday(
                u.latitude, u.longitude, u.methodId, Calendar.getInstance(tz).apply { timeInMillis = now }, u.asrSchool, safe
            )
        }
        uiState.update { it.copy(hijriDate = updatedHijri) }
        recomputeScheduleAndReschedule()
        refreshPrayerTimes()
    }

    fun setAutoAdhanEnabled(enabled: Boolean) {
        updateSettings { it.copy(autoAdhanEnabled = enabled) }
        rescheduleAlarms()
    }

    fun setPrayerAdhanEnabled(key: PrayerKey, enabled: Boolean) {
        if (!key.hasAdhan) return
        updateSettings { s -> s.copy(prayerAdhanEnabledMap = s.prayerAdhanEnabledMap.toMutableMap().apply { put(key, enabled) }) }
        rescheduleAlarms()
    }

    fun setPrayerPreReminderMinutes(minutes: Int) {
        updateSettings { it.copy(prayerPreReminderMinutes = minutes.coerceIn(0, 30)) }
        rescheduleAlarms()
    }

    fun adjustPrayerTimeOffset(key: PrayerKey, deltaMinutes: Int) {
        setPrayerTimeOffset(key, uiState.value.settings.prayerOffsetMinutes(key) + deltaMinutes)
    }

    fun setPrayerTimeOffset(key: PrayerKey, minutes: Int) {
        val clamped = minutes.coerceIn(-60, 60)
        updateSettings { s -> s.copy(prayerTimeOffsets = s.prayerTimeOffsets.toMutableMap().apply { put(key, clamped) }) }
        recomputeScheduleAndReschedule()
    }

    fun resetAllPrayerOffsets() {
        updateSettings { it.copy(prayerTimeOffsets = PrayerKey.entries.associateWith { 0 }) }
        recomputeScheduleAndReschedule()
        uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_prayer_offsets_reset)) }
    }

    fun setFridayKahfReminderEnabled(enabled: Boolean) {
        updateSettings { it.copy(fridayKahfReminderEnabled = enabled) }
        rescheduleAlarms()
    }

    fun setAdhkarBubbleEnabled(enabled: Boolean) {
        updateSettings { it.copy(adhkarBubbleEnabled = enabled) }
        rescheduleAlarms()
    }

    fun togglePrayerCompletedToday(key: PrayerKey) {
        if (!key.hasAdhan) return
        updateSettings { s ->
            val set = s.completedPrayersToday.toMutableSet()
            if (!set.add(key)) set.remove(key)
            s.copy(completedPrayersToday = set)
        }
    }

    fun rescheduleAlarms() {
        AlarmScheduler.rescheduleAll(appContext, rawTimings.ifEmpty { null })
        updateAlarmDiagnostics()
    }

    private fun recomputeScheduleAndReschedule() {
        val s = uiState.value.settings
        if (rawTimings.isNotEmpty()) {
            val computed = PrayerTimeFormatter.computeSchedule(
                rawTimings, System.currentTimeMillis(), s.use24HourFormat, s.prayerTimeOffsets, s.resolvedTimeZone()
            )
            uiState.update {
                it.copy(prayerItems = computed.items, nextPrayerNameAr = computed.nextPrayerNameAr, nextPrayerRemaining = computed.nextPrayerRemaining)
            }
        }
        rescheduleAlarms()
        ZadPrayerWidgetProvider.requestUpdate(appContext)
    }

    private fun missingMuezzinAudioWarning(): String {
        val id = uiState.value.settings.muezzinId
        if (id == "system_alarm") return ""
        return if (AdhanAudioCache.getCachedFile(appContext, id) == null) {
            "\n" + appContext.getString(R.string.msg_missing_muezzin_warning)
        } else ""
    }

    fun scheduleRealSystemAdhanTest5s() {
        val audit = PermissionHelper.auditPermissions(appContext)
        uiState.update { it.copy(permissionAudit = audit) }
        val result = AlarmScheduler.scheduleDiagnosticAdhanTest(appContext, delaySeconds = 5)
        updateAlarmDiagnostics()
        val msg = when {
            !audit.notificationsGranted || !audit.exactAlarmGranted -> appContext.getString(R.string.msg_adhan_test_5s_restricted)
            !result.usedExactAlarm -> appContext.getString(R.string.msg_adhan_test_5s_inexact)
            else -> appContext.getString(R.string.msg_adhan_test_5s_ready)
        } + missingMuezzinAudioWarning()
        uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun scheduleTestAllAdhans(enableRebootRestore: Boolean) {
        val audit = PermissionHelper.auditPermissions(appContext)
        val entries = AlarmScheduler.scheduleTestAllAdhans(appContext, enableDiagnosticRestore = enableRebootRestore)
        updateAlarmDiagnostics()
        val restoreNote = if (enableRebootRestore) {
            " • " + appContext.getString(R.string.msg_test_all_reboot_on)
        } else {
            " • " + appContext.getString(R.string.msg_test_all_reboot_off)
        }
        val base = if (!audit.notificationsGranted || !audit.exactAlarmGranted) {
            appContext.getString(R.string.msg_test_all_restricted)
        } else {
            appContext.getString(R.string.msg_test_all_ready, entries.size)
        }
        uiState.update { it.copy(permissionAudit = audit, snackbarMessage = base + restoreNote + missingMuezzinAudioWarning()) }
    }

    fun scheduleRealSystemBubbleTest5s(category: String = "morning") {
        val audit = PermissionHelper.auditPermissions(appContext)
        uiState.update { it.copy(permissionAudit = audit) }
        val result = AlarmScheduler.scheduleDiagnosticBubbleTest(appContext, category = category, delaySeconds = 5)
        updateAlarmDiagnostics()
        val msg = when {
            !audit.overlayGranted -> appContext.getString(R.string.msg_bubble_test_5s_no_overlay)
            !result.usedExactAlarm -> appContext.getString(R.string.msg_bubble_test_5s_inexact)
            else -> appContext.getString(R.string.msg_bubble_test_5s_ready)
        }
        uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun triggerFloatingBubbleTest(category: String) {
        val audit = PermissionHelper.auditPermissions(appContext)
        if (!audit.overlayGranted) {
            uiState.update {
                it.copy(permissionAudit = audit, showPermissionsOnboardingDialog = true, snackbarMessage = appContext.getString(R.string.msg_enable_overlay_for_bubble))
            }
            return
        }
        val intent = Intent(appContext, FloatingBubbleService::class.java).apply {
            putExtra(FloatingBubbleService.EXTRA_CATEGORY, category)
        }
        val started = runCatching { ContextCompat.startForegroundService(appContext, intent) }.isSuccess
        uiState.update {
            it.copy(snackbarMessage = appContext.getString(if (started) R.string.msg_bubble_shown else R.string.msg_bubble_failed))
        }
    }

    fun updateAlarmDiagnostics() {
        val diag = AlarmScheduler.inspectScheduledAlarms(appContext).summaryLineAr
        val logs = prefs.loadAdhanLogs()
        uiState.update { it.copy(diagnosticSummaryText = diag, adhanLogs = logs) }
    }

    fun clearAdhanLogs() {
        prefs.clearAdhanLogs()
        updateAlarmDiagnostics()
        uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_adhan_logs_cleared)) }
    }
}

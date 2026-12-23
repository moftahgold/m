package ly.zadalmuslim.app.viewmodel

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.data.AdhanAudioRepository
import ly.zadalmuslim.app.data.NusukSettingsSnapshot
import ly.zadalmuslim.app.data.SettingsRepository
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
 * Independent [ViewModel] owning prayer calculation, online refresh/cache fallback,
 * live clock ticker, per-prayer toggles/offsets, diagnostic alarm tests, and Room logs.
 * Reactively observes location, timezone, and muezzin changes from [SettingsRepository].
 */
class PrayerViewModel(
    private val appContext: Context,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private data class LocationKey(
        val cityId: String,
        val latitude: Double,
        val longitude: Double,
        val timeZoneId: String
    )

    private val prefs = settingsRepository.preferences
    private var rawTimings: Map<PrayerKey, String> = emptyMap()

    private val _uiState = MutableStateFlow(PrayerUiState())
    val uiState: StateFlow<PrayerUiState> = _uiState.asStateFlow()

    init {
        val initialSettings = settingsRepository.current
        val initialTz = initialSettings.resolvedTimeZone()
        val nowMillis = System.currentTimeMillis()
        val (initialHijri, initialGregorian) = loadInitialData(initialSettings, initialTz, nowMillis)
        val cached = prefs.loadCachedTimings(nowMillis = nowMillis, timeZone = initialTz)
            ?.takeIf { it.matches(initialSettings, initialTz.id) }
        val isFriday = Calendar.getInstance(initialTz).apply { timeInMillis = nowMillis }
            .get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY
        val computed = if (rawTimings.isNotEmpty()) {
            PrayerTimeFormatter.computeSchedule(
                rawTimings, nowMillis, initialSettings.use24HourFormat, initialSettings.prayerTimeOffsets, initialTz
            )
        } else null

        _uiState.value = PrayerUiState(
            hijriDate = initialHijri,
            gregorianDate = initialGregorian,
            isFridayToday = isFriday,
            lastTimingsUpdatedMillis = cached?.lastUpdatedMillis ?: 0L,
            prayerItems = computed?.items.orEmpty(),
            nextPrayerNameAr = computed?.nextPrayerNameAr ?: "الفجر",
            nextPrayerRemaining = computed?.nextPrayerRemaining ?: "--:--:--"
        )

        observeSettingsChanges()
        viewModelScope.launch {
            prefs.diagnosticChangesFlow().collect { updateAlarmDiagnostics() }
        }
        viewModelScope.launch {
            prefs.diagnosticsRepository.observeLogs().collect { logs ->
                _uiState.update { it.copy(adhanLogs = logs) }
            }
        }
        viewModelScope.launch {
            prefs.diagnosticsRepository.observeBootReceipt().collect { receipt ->
                _uiState.update { it.copy(lastBootReceiptSummary = formatBootReceipt(receipt)) }
            }
        }
        AlarmScheduler.rescheduleAll(appContext, rawTimings)
        updateAlarmDiagnostics()
        startClockTicker()
        refreshPrayerTimes()
    }

    private fun observeSettingsChanges() {
        var lastLocationKey = LocationKey(
            cityId = settingsRepository.current.cityId,
            latitude = settingsRepository.current.latitude,
            longitude = settingsRepository.current.longitude,
            timeZoneId = settingsRepository.current.timeZoneId
        )
        viewModelScope.launch {
            settingsRepository.settings
                .map { LocationKey(it.cityId, it.latitude, it.longitude, it.timeZoneId) }
                .distinctUntilChanged()
                .collect { key ->
                    if (key == lastLocationKey) return@collect
                    lastLocationKey = key
                    val tz = if (NusukSettingsSnapshot.isValidTimeZoneId(key.timeZoneId)) {
                        TimeZone.getTimeZone(key.timeZoneId)
                    } else TimeZone.getDefault()
                    onLocationUpdated(key.latitude, key.longitude, tz, resetDateUi = true)
                }
        }
        var lastMuezzinId = settingsRepository.current.muezzinId
        viewModelScope.launch {
            settingsRepository.settings
                .map { it.muezzinId }
                .distinctUntilChanged()
                .collect { muezzinId ->
                    if (muezzinId == lastMuezzinId) return@collect
                    lastMuezzinId = muezzinId
                    updateAlarmDiagnostics()
                }
        }
    }

    fun currentTimings(): Map<PrayerKey, String> = rawTimings

    private fun loadInitialData(initialSettings: NusukSettingsSnapshot, initialTz: TimeZone, nowMillis: Long): Pair<HijriDateInfo, String> {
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

    private fun startClockTicker() {
        viewModelScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                val settings = settingsRepository.current
                val settingsTz = settings.resolvedTimeZone()
                val clockText = PrayerTimeFormatter.formatClock(now, settings.use24HourFormat, settingsTz)
                val isFriday = Calendar.getInstance(settingsTz).apply { timeInMillis = now }
                    .get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY
                if (rawTimings.isNotEmpty()) {
                    val computed = PrayerTimeFormatter.computeSchedule(
                        rawTimings, now, settings.use24HourFormat, settings.prayerTimeOffsets, settingsTz
                    )
                    _uiState.update {
                        it.copy(
                            liveClockText = clockText,
                            isFridayToday = isFriday,
                            prayerItems = computed.items,
                            nextPrayerNameAr = computed.nextPrayerNameAr,
                            nextPrayerRemaining = computed.nextPrayerRemaining
                        )
                    }
                } else {
                    _uiState.update { it.copy(liveClockText = clockText, isFridayToday = isFriday) }
                }
                delay(1000L)
            }
        }
    }

    fun onLocationUpdated(latitude: Double, longitude: Double, timeZone: TimeZone, resetDateUi: Boolean) {
        val updated = settingsRepository.current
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
            _uiState.update {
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
        val settings = settingsRepository.current
        val requestTz = settings.resolvedTimeZone()
        val requestNowMillis = System.currentTimeMillis()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPrayers = true, prayerError = null) }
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
                val latestBefore = settingsRepository.current
                val resolvedTz = if (
                    result.resolvedTimeZoneId.isNotBlank() &&
                    NusukSettingsSnapshot.isValidTimeZoneId(result.resolvedTimeZoneId)
                ) TimeZone.getTimeZone(result.resolvedTimeZoneId) else latestBefore.resolvedTimeZone()

                if (resolvedTz.id != latestBefore.timeZoneId &&
                    (latestBefore.isGpsActive || latestBefore.cityId.startsWith("custom"))
                ) {
                    settingsRepository.update { it.copy(timeZoneId = resolvedTz.id) }
                }
                val latest = settingsRepository.current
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
                _uiState.update {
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
        val latest = settingsRepository.current
        val latestTz = latest.resolvedTimeZone()
        val now = System.currentTimeMillis()
        val matchingCache = prefs.loadCachedTimings(nowMillis = now, timeZone = latestTz)
            ?.takeIf { it.matches(latest, latestTz.id) }
        if (matchingCache != null && matchingCache.timings.isNotEmpty()) {
            rawTimings = matchingCache.timings
            val fmt = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = latestTz }
                .format(Date(matchingCache.lastUpdatedMillis))
            recomputeScheduleAndReschedule()
            _uiState.update {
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
            _uiState.update {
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
        val u = settingsRepository.update { it.copy(methodId = methodId) }
        rawTimings = OfflinePrayerCalculator.calculateToday(
            u.latitude, u.longitude, methodId, Calendar.getInstance(u.resolvedTimeZone()), u.asrSchool, u.hijriOffsetDays
        )
        recomputeScheduleAndReschedule()
        refreshPrayerTimes()
    }

    fun setAsrSchool(asrSchool: Int) {
        val safe = asrSchool.coerceIn(0, 1)
        prefs.clearCachedTimings()
        val u = settingsRepository.update { it.copy(asrSchool = safe) }
        rawTimings = OfflinePrayerCalculator.calculateToday(
            u.latitude, u.longitude, u.methodId, Calendar.getInstance(u.resolvedTimeZone()), safe, u.hijriOffsetDays
        )
        recomputeScheduleAndReschedule()
        refreshPrayerTimes()
    }

    fun setHijriOffsetDays(offsetDays: Int) {
        val safe = offsetDays.coerceIn(-2, 2)
        val u = settingsRepository.update { it.copy(hijriOffsetDays = safe) }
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
        _uiState.update { it.copy(hijriDate = updatedHijri) }
        recomputeScheduleAndReschedule()
        refreshPrayerTimes()
    }

    fun setAutoAdhanEnabled(enabled: Boolean) {
        settingsRepository.update { it.copy(autoAdhanEnabled = enabled) }
        rescheduleAlarms()
    }

    fun setPrayerAdhanEnabled(key: PrayerKey, enabled: Boolean) {
        if (!key.hasAdhan) return
        settingsRepository.update { s -> s.copy(prayerAdhanEnabledMap = s.prayerAdhanEnabledMap.toMutableMap().apply { put(key, enabled) }) }
        rescheduleAlarms()
    }

    fun setPrayerPreReminderMinutes(minutes: Int) {
        settingsRepository.update { it.copy(prayerPreReminderMinutes = minutes.coerceIn(0, 30)) }
        rescheduleAlarms()
    }

    fun adjustPrayerTimeOffset(key: PrayerKey, deltaMinutes: Int) {
        setPrayerTimeOffset(key, settingsRepository.current.prayerOffsetMinutes(key) + deltaMinutes)
    }

    fun setPrayerTimeOffset(key: PrayerKey, minutes: Int) {
        val clamped = minutes.coerceIn(-60, 60)
        settingsRepository.update { s -> s.copy(prayerTimeOffsets = s.prayerTimeOffsets.toMutableMap().apply { put(key, clamped) }) }
        recomputeScheduleAndReschedule()
    }

    fun resetAllPrayerOffsets() {
        settingsRepository.update { it.copy(prayerTimeOffsets = PrayerKey.entries.associateWith { 0 }) }
        recomputeScheduleAndReschedule()
        _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_prayer_offsets_reset)) }
    }

    fun setFridayKahfReminderEnabled(enabled: Boolean) {
        settingsRepository.update { it.copy(fridayKahfReminderEnabled = enabled) }
        rescheduleAlarms()
    }

    fun setAdhkarBubbleEnabled(enabled: Boolean) {
        settingsRepository.update { it.copy(adhkarBubbleEnabled = enabled) }
        rescheduleAlarms()
    }

    fun togglePrayerCompletedToday(key: PrayerKey) {
        if (!key.hasAdhan) return
        settingsRepository.update { s ->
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
        val s = settingsRepository.current
        if (rawTimings.isNotEmpty()) {
            val computed = PrayerTimeFormatter.computeSchedule(
                rawTimings, System.currentTimeMillis(), s.use24HourFormat, s.prayerTimeOffsets, s.resolvedTimeZone()
            )
            _uiState.update {
                it.copy(prayerItems = computed.items, nextPrayerNameAr = computed.nextPrayerNameAr, nextPrayerRemaining = computed.nextPrayerRemaining)
            }
        }
        rescheduleAlarms()
        ZadPrayerWidgetProvider.requestUpdate(appContext)
    }

    private fun missingMuezzinAudioWarning(): String {
        val id = settingsRepository.current.muezzinId
        if (ly.zadalmuslim.app.data.AdhanManifestRepository.isBuiltInDefaultId(id)) return ""
        return if (AdhanAudioCache.getCachedFile(appContext, id) == null) {
            "\n" + appContext.getString(R.string.msg_missing_muezzin_warning)
        } else ""
    }

    private fun validationFailureLabel(failure: ly.zadalmuslim.app.util.AudioValidationFailure?): String =
        when (failure) {
            ly.zadalmuslim.app.util.AudioValidationFailure.MISSING, null -> appContext.getString(R.string.muezzin_validation_missing)
            ly.zadalmuslim.app.util.AudioValidationFailure.TOO_SMALL -> appContext.getString(R.string.muezzin_validation_too_small)
            ly.zadalmuslim.app.util.AudioValidationFailure.SIZE_MISMATCH -> appContext.getString(R.string.muezzin_validation_size_mismatch)
            ly.zadalmuslim.app.util.AudioValidationFailure.SHA256_MISMATCH -> appContext.getString(R.string.muezzin_validation_sha256_mismatch)
            ly.zadalmuslim.app.util.AudioValidationFailure.HASH_ERROR -> appContext.getString(R.string.muezzin_validation_hash_error)
        }

    private fun checkMissingMuezzinBeforeTest(kind: PendingAdhanTestKind): MissingMuezzinTestPrompt? {
        val settings = settingsRepository.current
        val id = settings.muezzinId
        if (ly.zadalmuslim.app.data.AdhanManifestRepository.isBuiltInDefaultId(id)) return null
        val info = ly.zadalmuslim.app.data.AdhanManifestRepository.findMuezzin(appContext, id)
        if (info?.isDefault == true) return null
        val validation = AdhanAudioCache.validateCachedFile(
            context = appContext,
            muezzinId = id,
            expectedSizeBytes = info?.sizeBytes ?: 0L,
            expectedSha256 = info?.sha256.orEmpty()
        )
        if (validation.isValid) return null
        return MissingMuezzinTestPrompt(
            muezzinId = id,
            muezzinNameAr = info?.nameAr ?: id,
            reasonLabel = validationFailureLabel(validation.failure),
            testKind = kind
        )
    }

    fun dismissMissingMuezzinTestPrompt() {
        _uiState.update { it.copy(missingMuezzinTestPrompt = null) }
    }

    fun proceedPendingAdhanTestWithDefault() {
        val prompt = _uiState.value.missingMuezzinTestPrompt ?: return
        _uiState.update { it.copy(missingMuezzinTestPrompt = null) }
        when (prompt.testKind) {
            PendingAdhanTestKind.TEST_5S -> scheduleRealSystemAdhanTest5s(skipMissingWarning = true)
            PendingAdhanTestKind.TEST_ALL_2M -> scheduleTestAllAdhans(enableRebootRestore = false, skipMissingWarning = true)
            PendingAdhanTestKind.TEST_ALL_2M_REBOOT -> scheduleTestAllAdhans(enableRebootRestore = true, skipMissingWarning = true)
        }
    }

    fun scheduleRealSystemAdhanTest5s(skipMissingWarning: Boolean = false) {
        if (!skipMissingWarning) {
            val prompt = checkMissingMuezzinBeforeTest(PendingAdhanTestKind.TEST_5S)
            if (prompt != null) {
                _uiState.update { it.copy(missingMuezzinTestPrompt = prompt) }
                return
            }
        }
        val audit = PermissionHelper.auditPermissions(appContext)
        val result = AlarmScheduler.scheduleDiagnosticAdhanTest(appContext, delaySeconds = 5)
        updateAlarmDiagnostics()
        val msg = when {
            !audit.notificationsGranted || !audit.exactAlarmGranted -> appContext.getString(R.string.msg_adhan_test_5s_restricted)
            !result.usedExactAlarm -> appContext.getString(R.string.msg_adhan_test_5s_inexact)
            else -> appContext.getString(R.string.msg_adhan_test_5s_ready)
        } + missingMuezzinAudioWarning()
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun scheduleTestAllAdhans(enableRebootRestore: Boolean, skipMissingWarning: Boolean = false) {
        if (!skipMissingWarning) {
            val kind = if (enableRebootRestore) PendingAdhanTestKind.TEST_ALL_2M_REBOOT else PendingAdhanTestKind.TEST_ALL_2M
            val prompt = checkMissingMuezzinBeforeTest(kind)
            if (prompt != null) {
                _uiState.update { it.copy(missingMuezzinTestPrompt = prompt) }
                return
            }
        }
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
        _uiState.update { it.copy(snackbarMessage = base + restoreNote + missingMuezzinAudioWarning()) }
    }

    fun scheduleRealSystemBubbleTest5s(category: String = "morning") {
        val audit = PermissionHelper.auditPermissions(appContext)
        val result = AlarmScheduler.scheduleDiagnosticBubbleTest(appContext, category = category, delaySeconds = 5)
        updateAlarmDiagnostics()
        val msg = when {
            !audit.overlayGranted -> appContext.getString(R.string.msg_bubble_test_5s_no_overlay)
            !result.usedExactAlarm -> appContext.getString(R.string.msg_bubble_test_5s_inexact)
            else -> appContext.getString(R.string.msg_bubble_test_5s_ready)
        }
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun triggerFloatingBubbleTest(category: String) {
        val audit = PermissionHelper.auditPermissions(appContext)
        if (!audit.overlayGranted) {
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_enable_overlay_for_bubble)) }
            return
        }
        val intent = Intent(appContext, FloatingBubbleService::class.java).apply {
            putExtra(FloatingBubbleService.EXTRA_CATEGORY, category)
        }
        val started = runCatching { ContextCompat.startForegroundService(appContext, intent) }.isSuccess
        _uiState.update {
            it.copy(snackbarMessage = appContext.getString(if (started) R.string.msg_bubble_shown else R.string.msg_bubble_failed))
        }
    }

    private fun formatBootReceipt(receipt: ly.zadalmuslim.app.data.diagnostics.BootReceiptEntity?): String {
        if (receipt == null || receipt.lastBootTimestampMillis <= 0L) {
            return appContext.getString(R.string.boot_receipt_none)
        }
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply {
            timeZone = settingsRepository.current.resolvedTimeZone()
        }
        val dateStr = fmt.format(Date(receipt.lastBootTimestampMillis))
        val yesNo = appContext.getString(
            if (receipt.rescheduleSucceeded) R.string.boot_receipt_yes else R.string.boot_receipt_no
        )
        return appContext.getString(R.string.boot_receipt_summary, dateStr, yesNo, receipt.scheduledAlarmCount)
    }

    fun updateAlarmDiagnostics() {
        val diag = AlarmScheduler.inspectScheduledAlarms(appContext).summaryLineAr
        val logs = prefs.loadAdhanLogs()
        val bootSummary = formatBootReceipt(prefs.diagnosticsRepository.getBootReceiptSnapshot())
        _uiState.update { it.copy(diagnosticSummaryText = diag, lastBootReceiptSummary = bootSummary, adhanLogs = logs) }
    }

    fun clearAdhanLogs() {
        prefs.clearAdhanLogs()
        updateAlarmDiagnostics()
        _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_adhan_logs_cleared)) }
    }

    fun clearSnackbar() = _uiState.update { it.copy(snackbarMessage = null) }
}

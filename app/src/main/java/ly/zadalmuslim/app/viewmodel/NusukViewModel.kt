package ly.zadalmuslim.app.viewmodel

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.Intent
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.content.SharedPreferences
import ly.zadalmuslim.app.data.AdhkarCatalog
import ly.zadalmuslim.app.data.AdhanAudioRepository
import ly.zadalmuslim.app.data.AdhanManifestRepository
import ly.zadalmuslim.app.data.MuezzinDownloadState
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.data.NusukSettingsSnapshot
import ly.zadalmuslim.app.data.location.LocationRepository
import ly.zadalmuslim.app.data.location.LocationSource
import ly.zadalmuslim.app.data.location.LocationState
import ly.zadalmuslim.app.data.mosque.MosqueRepository
import ly.zadalmuslim.app.data.mosque.MosqueSearchResult
import ly.zadalmuslim.app.data.mosque.MosqueSearchStatus
import ly.zadalmuslim.app.data.quran.AyahEntity
import ly.zadalmuslim.app.data.quran.AyahSearchHit
import ly.zadalmuslim.app.data.quran.BookmarkEntity
import ly.zadalmuslim.app.data.quran.DownloadedRecitationItem
import ly.zadalmuslim.app.data.quran.QuranRepository
import ly.zadalmuslim.app.data.quran.QuranTextSourceMeta
import ly.zadalmuslim.app.data.quran.ReadingProgressEntity
import ly.zadalmuslim.app.data.quran.RecitationAudioRepository
import ly.zadalmuslim.app.data.quran.RecitationDownloadState
import ly.zadalmuslim.app.data.quran.RecitationDownloadWorker
import ly.zadalmuslim.app.data.quran.RecitationManifestRepository
import ly.zadalmuslim.app.model.AdhanLogEntry
import ly.zadalmuslim.app.model.AdhkarCategory
import ly.zadalmuslim.app.model.AppThemePreset
import ly.zadalmuslim.app.model.CityPreset
import ly.zadalmuslim.app.model.HijriDateInfo
import ly.zadalmuslim.app.model.IslamicPatternStyle
import ly.zadalmuslim.app.model.MuezzinDownloadInfo
import ly.zadalmuslim.app.model.MushafEdition
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.model.NusukTab
import ly.zadalmuslim.app.model.PermissionAuditState
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.model.PrayerUiItem
import ly.zadalmuslim.app.model.SurahIndexItem
import ly.zadalmuslim.app.nativealarm.AdhanAlarmActivity
import ly.zadalmuslim.app.nativealarm.AdhanWorkScheduler
import ly.zadalmuslim.app.nativealarm.AlarmScheduler
import ly.zadalmuslim.app.nativealarm.FloatingBubbleService
import ly.zadalmuslim.app.nativealarm.PermissionHelper
import ly.zadalmuslim.app.network.GlobalPlaceResult
import ly.zadalmuslim.app.network.IslamicRepository
import ly.zadalmuslim.app.util.AdhanAudioCache
import ly.zadalmuslim.app.util.AdhanPreviewPlayer
import ly.zadalmuslim.app.util.CompassSensorMonitor
import ly.zadalmuslim.app.util.MushafAudioState
import ly.zadalmuslim.app.util.MushafPageAudioPlayer
import ly.zadalmuslim.app.util.OfflinePrayerCalculator
import ly.zadalmuslim.app.util.PrayerTimeFormatter
import ly.zadalmuslim.app.util.QiblaMath
import ly.zadalmuslim.app.util.TasbihHaptics
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.zadalmuslim.app.widget.ZadPrayerWidgetProvider
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class NusukUiState(
    val currentTab: NusukTab = NusukTab.PRAYER,
    val isMushafFullscreen: Boolean = false,
    val showTasbihStandalone: Boolean = false,
    val tasbihTargetReachedPulse: Int = 0,
    val settings: NusukSettingsSnapshot = NusukSettingsSnapshot(),
    val liveClockText: String = "",
    val prayerItems: List<PrayerUiItem> = emptyList(),
    val nextPrayerNameAr: String = "الفجر",
    val nextPrayerRemaining: String = "--:--:--",
    val hijriDate: HijriDateInfo = HijriDateInfo(),
    val gregorianDate: String = SimpleDateFormat("EEEE d MMMM yyyy", Locale("ar")).format(Date()),
    val isFridayToday: Boolean = Calendar.getInstance().get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY,
    val isLoadingPrayers: Boolean = false,
    val prayerError: String? = null,
    val lastTimingsUpdatedMillis: Long = 0L,
    val isUsingSavedCacheOffline: Boolean = false,
    val isPreviewingAdhan: Boolean = false,
    val isPreviewLoadingAdhan: Boolean = false,
    val previewingMuezzinId: String? = null,
    val muezzinCatalog: List<MuezzinDownloadInfo> = NusukCatalog.muezzins,
    val muezzinDownloadStates: Map<String, MuezzinDownloadState> = emptyMap(),
    val surahList: List<SurahIndexItem> = NusukCatalog.defaultSurahList,
    val surahSearchQuery: String = "",
    val quranSourceMeta: QuranTextSourceMeta = QuranTextSourceMeta(),
    val activeReaderSurahNumber: Int = 1,
    val activeReaderTargetAyah: Int = 1,
    val activeReaderAyahs: List<AyahEntity> = emptyList(),
    val ayahSearchHits: List<AyahSearchHit> = emptyList(),
    val quranBookmarks: List<BookmarkEntity> = emptyList(),
    val readingProgress: ReadingProgressEntity? = null,
    val recitationDownloadStates: Map<String, RecitationDownloadState> = emptyMap(),
    val showMushafStorage: Boolean = false,
    val quranDbSizeBytes: Long = 0L,
    val totalRecitationsSizeBytes: Long = 0L,
    val downloadedRecitations: List<DownloadedRecitationItem> = emptyList(),
    val mushafAudioState: MushafAudioState = MushafAudioState(),
    val qiblaBearingDeg: Double = 109.0,
    val distanceToKaabaKm: Double = 2850.0,
    val compassAzimuthDeg: Float? = null,
    val hasCompassSensor: Boolean = false,
    val compassNeedsCalibration: Boolean = false,
    val magneticDeclinationDeg: Float = 0f,
    val isQiblaAligned: Boolean = false,
    val isFetchingGps: Boolean = false,
    val gpsStatusMessage: String? = null,
    val locationState: LocationState = LocationState(),
    val mosqueSearchResult: MosqueSearchResult = MosqueSearchResult(),
    val locationSearchQuery: String = "",
    val locationSearchResults: List<GlobalPlaceResult> = emptyList(),
    val isSearchingLocation: Boolean = false,
    val locationSearchError: String? = null,
    val selectedAdhkarCategory: AdhkarCategory = AdhkarCategory.MORNING,
    val adhkarRemainingMap: Map<String, Int> = emptyMap(),
    val permissionAudit: PermissionAuditState = PermissionAuditState(),
    val diagnosticSummaryText: String = "",
    val adhanLogs: List<AdhanLogEntry> = emptyList(),
    val showPermissionsOnboardingDialog: Boolean = false,
    val snackbarMessage: String? = null
)

class NusukViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val prefs = NusukPreferences(appContext)
    private val quranRepository = QuranRepository.getInstance(appContext)
    private val locationRepository = LocationRepository(appContext)
    private val mosqueRepository = MosqueRepository(appContext)
    private val rawSharedPrefs: SharedPreferences =
        appContext.getSharedPreferences("nusuk_prefs", Context.MODE_PRIVATE)
    private val adhanPreviewPlayer = AdhanPreviewPlayer(appContext)
    private val mushafAudioPlayer = MushafPageAudioPlayer()
    private val compassMonitor = CompassSensorMonitor(appContext)

    private val logPrefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "adhan_execution_logs_json" || key == "diag_last_fired_info" || key == "diag_last_schedule_info") {
            updateAlarmDiagnostics()
        }
    }

    private var rawTimings: Map<PrayerKey, String> = emptyMap()
    private var locationSearchJob: Job? = null
    private var readerLoadJob: Job? = null
    private var ayahSearchJob: Job? = null

    private val _uiState = MutableStateFlow(NusukUiState())
    val uiState: StateFlow<NusukUiState> = _uiState.asStateFlow()

    init {
        PermissionHelper.ensureNotificationChannels(appContext)
        val initialSettings = prefs.load()
        val initialTz = initialSettings.resolvedTimeZone()
        val nowMillis = System.currentTimeMillis()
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

        val initialAdhkarMap = buildMap {
            AdhkarCatalog.allTrackedItems().forEach { put(it.id, it.repeatCount) }
        }

        val qiblaDeg = QiblaMath.calculateQiblaBearing(initialSettings.latitude, initialSettings.longitude)
        val distanceKm = QiblaMath.calculateDistanceKm(initialSettings.latitude, initialSettings.longitude)
        val audit = PermissionHelper.auditPermissions(appContext)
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
            OfflinePrayerCalculator.calculateTodayHijri(
                nowMillis = nowMillis,
                hijriOffsetDays = initialSettings.hijriOffsetDays,
                timeZone = initialTz
            )
        }

        compassMonitor.updateLocation(initialSettings.latitude, initialSettings.longitude)
        val initialDeclination = QiblaMath.calculateMagneticDeclinationDeg(
            initialSettings.latitude,
            initialSettings.longitude
        )

        val initialGregorian = cached?.gregorianDate?.takeIf { it.isNotBlank() }
            ?: SimpleDateFormat("EEEE d MMMM yyyy", Locale("ar")).apply {
                timeZone = initialTz
            }.format(Date(nowMillis))

        _uiState.value = NusukUiState(
            settings = initialSettings,
            hijriDate = initialHijri,
            gregorianDate = initialGregorian,
            isFridayToday = Calendar.getInstance(initialTz).apply { timeInMillis = nowMillis }
                .get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY,
            lastTimingsUpdatedMillis = cached?.lastUpdatedMillis ?: 0L,
            qiblaBearingDeg = qiblaDeg,
            distanceToKaabaKm = distanceKm,
            hasCompassSensor = compassMonitor.hasCompassSensor,
            magneticDeclinationDeg = initialDeclination,
            adhkarRemainingMap = initialAdhkarMap,
            permissionAudit = audit
        )

        // Immediately schedule prayer alarms + Kahf + Adhkar on launch (works even offline on first launch)
        rawSharedPrefs.registerOnSharedPreferenceChangeListener(logPrefListener)
        AlarmScheduler.rescheduleAll(appContext, rawTimings)
        updateAlarmDiagnostics()
        val manifestCatalog = AdhanManifestRepository.getAllMuezzins(appContext)
        AdhanAudioRepository.refreshLocalStates(appContext)
        _uiState.update {
            it.copy(
                muezzinCatalog = manifestCatalog,
                muezzinDownloadStates = AdhanAudioRepository.downloadStates.value
            )
        }

        observeAudioFlows()
        observeQuranFlows()
        observeLocationFlows()
        observeCompassFlow()
        startClockTicker()
        refreshPrayerTimes()
        initQuranLocalDatabase()
    }

    private fun observeLocationFlows() {
        viewModelScope.launch {
            locationRepository.state.collect { locState ->
                _uiState.update {
                    it.copy(
                        locationState = locState,
                        isFetchingGps = locState.isFetching,
                        gpsStatusMessage = locState.statusMessageAr ?: it.gpsStatusMessage
                    )
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val s = _uiState.value.settings
            val cached = mosqueRepository.loadCached(s.latitude, s.longitude, 3000)
            if (cached != null) {
                _uiState.update { it.copy(mosqueSearchResult = cached) }
            }
        }
    }

    private fun observeAudioFlows() {
        viewModelScope.launch {
            AdhanAudioRepository.downloadStates.collect { states ->
                _uiState.update { it.copy(muezzinDownloadStates = states) }
            }
        }
        viewModelScope.launch {
            adhanPreviewPlayer.state.collect { preview ->
                _uiState.update {
                    it.copy(
                        isPreviewingAdhan = preview.isPlaying,
                        isPreviewLoadingAdhan = preview.isLoading,
                        previewingMuezzinId = preview.activeMuezzinId
                    )
                }
            }
        }
        viewModelScope.launch {
            mushafAudioPlayer.state.collect { audioState ->
                _uiState.update { it.copy(mushafAudioState = audioState) }
            }
        }
        viewModelScope.launch {
            RecitationAudioRepository.downloadStates.collect { recStates ->
                _uiState.update { it.copy(recitationDownloadStates = recStates) }
            }
        }
    }

    private fun observeQuranFlows() {
        viewModelScope.launch {
            quranRepository.sourceMeta.collect { meta ->
                _uiState.update { it.copy(quranSourceMeta = meta) }
            }
        }
        viewModelScope.launch {
            quranRepository.surahsFlow.collect { entities ->
                if (entities.isNotEmpty()) {
                    val mapped = entities.map { s ->
                        SurahIndexItem(
                            number = s.number,
                            nameAr = s.nameAr,
                            revelationTypeAr = s.revelationTypeAr,
                            ayahsCount = s.ayahsCount,
                            startPage = s.startPage
                        )
                    }
                    _uiState.update { it.copy(surahList = mapped) }
                }
            }
        }
        viewModelScope.launch {
            quranRepository.bookmarksFlow.collect { list ->
                _uiState.update { it.copy(quranBookmarks = list) }
            }
        }
        viewModelScope.launch {
            quranRepository.readingProgressFlow.collect { progress ->
                _uiState.update { it.copy(readingProgress = progress) }
            }
        }
    }

    private fun initQuranLocalDatabase() {
        viewModelScope.launch(Dispatchers.IO) {
            val meta = runCatching { quranRepository.ensureInitialized() }
                .getOrDefault(QuranTextSourceMeta())
            val qariId = _uiState.value.settings.qariId
            runCatching { RecitationAudioRepository.refreshLocalStates(appContext, qariId) }
            val progress = runCatching { quranRepository.getReadingProgress() }.getOrNull()
            val initialSurah = progress?.surahNumber?.coerceIn(1, 114) ?: 1
            val initialAyahs = if (meta.isLoaded) {
                runCatching { quranRepository.getAyahsBySurah(initialSurah) }.getOrDefault(emptyList())
            } else emptyList()
            val dbSize = runCatching { quranRepository.getDatabaseSizeBytes() }.getOrDefault(0L)
            val recItems = runCatching { RecitationAudioRepository.getDownloadedEntries(appContext) }.getOrDefault(emptyList())
            val recTotal = runCatching { RecitationAudioRepository.getTotalRecitationsSizeBytes(appContext) }.getOrDefault(0L)
            _uiState.update {
                it.copy(
                    quranSourceMeta = meta,
                    activeReaderSurahNumber = initialSurah,
                    activeReaderTargetAyah = progress?.ayahNumber ?: 1,
                    activeReaderAyahs = initialAyahs,
                    quranDbSizeBytes = dbSize,
                    downloadedRecitations = recItems,
                    totalRecitationsSizeBytes = recTotal
                )
            }
        }
    }

    private fun observeCompassFlow() {
        viewModelScope.launch {
            compassMonitor.azimuthDegrees.collect { azimuth ->
                _uiState.update { state ->
                    val aligned = azimuth != null &&
                        QiblaMath.shortestAngleDiff(azimuth.toDouble(), state.qiblaBearingDeg) <= 6.0
                    state.copy(
                        compassAzimuthDeg = azimuth,
                        isQiblaAligned = aligned
                    )
                }
            }
        }
        viewModelScope.launch {
            compassMonitor.needsCalibration.collect { needsCal ->
                _uiState.update { it.copy(compassNeedsCalibration = needsCal) }
            }
        }
    }

    private fun startClockTicker() {
        viewModelScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                val settings = _uiState.value.settings
                val settingsTz = settings.resolvedTimeZone()
                val clockText = PrayerTimeFormatter.formatClock(now, settings.use24HourFormat, settingsTz)
                val isFriday = Calendar.getInstance(settingsTz).apply { timeInMillis = now }
                    .get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY
                if (rawTimings.isNotEmpty()) {
                    val computed = PrayerTimeFormatter.computeSchedule(
                        rawTimings,
                        now,
                        settings.use24HourFormat,
                        settings.prayerTimeOffsets,
                        settingsTz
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

    fun setCompassActive(active: Boolean) {
        if (active) compassMonitor.start() else compassMonitor.stop()
    }

    fun selectTab(tab: NusukTab) {
        if (tab == NusukTab.ADHKAR) {
            clearPendingBubbleAndNotifications()
        }
        _uiState.update {
            it.copy(
                currentTab = tab,
                showTasbihStandalone = false,
                isMushafFullscreen = if (tab != NusukTab.MUSHAF) false else it.isMushafFullscreen
            )
        }
        setCompassActive(tab == NusukTab.QIBLA)
    }

    fun openTasbihScreen() {
        _uiState.update {
            it.copy(
                showTasbihStandalone = true,
                isMushafFullscreen = false
            )
        }
        setCompassActive(false)
    }

    fun closeTasbihScreen() {
        _uiState.update { it.copy(showTasbihStandalone = false) }
        setCompassActive(_uiState.value.currentTab == NusukTab.QIBLA)
    }

    fun setMushafFullscreen(enabled: Boolean) {
        _uiState.update { it.copy(isMushafFullscreen = enabled) }
    }

    fun toggleMushafFullscreen() {
        _uiState.update { it.copy(isMushafFullscreen = !it.isMushafFullscreen) }
    }

    fun handleIncomingAdhkarIntent(categoryExtra: String?) {
        if (categoryExtra.isNullOrBlank()) return
        clearPendingBubbleAndNotifications()
        val category = if (categoryExtra == "evening") AdhkarCategory.EVENING else AdhkarCategory.MORNING
        _uiState.update {
            it.copy(
                currentTab = NusukTab.ADHKAR,
                selectedAdhkarCategory = category
            )
        }
    }

    fun restorePendingAdhkarBubbleIfNeeded() {
        if (_uiState.value.currentTab == NusukTab.ADHKAR) return
        val pendingCategory = prefs.getPendingAdhkarBubbleCategory() ?: return
        if (Settings.canDrawOverlays(appContext)) {
            val intent = Intent(appContext, FloatingBubbleService::class.java).apply {
                putExtra(FloatingBubbleService.EXTRA_CATEGORY, pendingCategory)
            }
            runCatching { ContextCompat.startForegroundService(appContext, intent) }
        }
    }

    private fun clearPendingBubbleAndNotifications() {
        prefs.clearPendingAdhkarBubble()
        FloatingBubbleService.cancelAdhkarReminderNotifications(appContext)
        runCatching { appContext.stopService(Intent(appContext, FloatingBubbleService::class.java)) }
    }

    fun handleIncomingMushafIntent(pageExtra: Int) {
        if (pageExtra !in 1..604) return
        goToMushafPage(pageExtra)
        selectTab(NusukTab.MUSHAF)
    }

    fun openSurahAlKahf() {
        goToMushafPage(293)
        selectTab(NusukTab.MUSHAF)
    }

    fun refreshPrayerTimes() {
        val settings = _uiState.value.settings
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
                val latestBeforeUpdate = _uiState.value.settings
                val resolvedTz = if (
                    result.resolvedTimeZoneId.isNotBlank() &&
                    ly.zadalmuslim.app.data.NusukSettingsSnapshot.isValidTimeZoneId(result.resolvedTimeZoneId)
                ) {
                    java.util.TimeZone.getTimeZone(result.resolvedTimeZoneId)
                } else {
                    latestBeforeUpdate.resolvedTimeZone()
                }
                if (resolvedTz.id != latestBeforeUpdate.timeZoneId &&
                    (latestBeforeUpdate.isGpsActive || latestBeforeUpdate.cityId.startsWith("custom"))
                ) {
                    updateSettings { it.copy(timeZoneId = resolvedTz.id) }
                }
                val latestSettings = _uiState.value.settings
                val updatedAtMillis = System.currentTimeMillis()
                val adjustedHijri = OfflinePrayerCalculator.adjustHijriDate(
                    raw = result.rawHijriDate,
                    hijriOffsetDays = latestSettings.hijriOffsetDays,
                    fallbackNowMillis = updatedAtMillis,
                    timeZone = resolvedTz
                )
                rawTimings = result.timings
                prefs.saveCachedTimings(
                    timings = result.timings,
                    hijriDay = result.rawHijriDate.day,
                    hijriMonth = result.rawHijriDate.monthAr,
                    hijriYear = result.rawHijriDate.year,
                    weekdayAr = result.rawHijriDate.weekdayAr,
                    gregorianDate = result.gregorianDate,
                    hijriMonthNumber = result.rawHijriDate.monthNumber,
                    methodId = latestSettings.methodId,
                    asrSchool = latestSettings.asrSchool,
                    latitude = latestSettings.latitude,
                    longitude = latestSettings.longitude,
                    prayerTimeOffsets = latestSettings.prayerTimeOffsets,
                    nowMillis = updatedAtMillis,
                    timeZone = resolvedTz
                )
                AlarmScheduler.rescheduleAll(appContext, result.timings)
                updateAlarmDiagnostics()
                ZadPrayerWidgetProvider.requestUpdate(appContext)
                AdhanAudioRepository.refreshLocalStates(appContext)
                val computed = PrayerTimeFormatter.computeSchedule(
                    result.timings,
                    updatedAtMillis,
                    latestSettings.use24HourFormat,
                    latestSettings.prayerTimeOffsets,
                    resolvedTz
                )
                _uiState.update {
                    it.copy(
                        isLoadingPrayers = false,
                        prayerError = null,
                        lastTimingsUpdatedMillis = updatedAtMillis,
                        isUsingSavedCacheOffline = false,
                        hijriDate = adjustedHijri,
                        gregorianDate = result.gregorianDate,
                        prayerItems = computed.items,
                        nextPrayerNameAr = computed.nextPrayerNameAr,
                        nextPrayerRemaining = computed.nextPrayerRemaining
                    )
                }
            }.onFailure {
                val latestSettings = _uiState.value.settings
                val latestTz = latestSettings.resolvedTimeZone()
                val nowFallback = System.currentTimeMillis()
                val matchingCache = prefs.loadCachedTimings(nowMillis = nowFallback, timeZone = latestTz)
                    ?.takeIf { it.matches(latestSettings, latestTz.id) }
                if (matchingCache != null && matchingCache.timings.isNotEmpty()) {
                    rawTimings = matchingCache.timings
                    val updatedFmt = SimpleDateFormat("HH:mm", Locale.US).apply {
                        timeZone = latestTz
                    }.format(Date(matchingCache.lastUpdatedMillis))
                    recomputeScheduleAndReschedule()
                    _uiState.update {
                        it.copy(
                            isLoadingPrayers = false,
                            lastTimingsUpdatedMillis = matchingCache.lastUpdatedMillis,
                            isUsingSavedCacheOffline = true,
                            prayerError = "يتم استخدام آخر بيانات محفوظة بسبب عدم توفر الإنترنت. (آخر تحديث: $updatedFmt)"
                        )
                    }
                } else {
                    rawTimings = OfflinePrayerCalculator.calculateToday(
                        latitude = latestSettings.latitude,
                        longitude = latestSettings.longitude,
                        methodId = latestSettings.methodId,
                        calendar = Calendar.getInstance(latestTz).apply { timeInMillis = nowFallback },
                        asrSchool = latestSettings.asrSchool,
                        hijriOffsetDays = latestSettings.hijriOffsetDays
                    )
                    recomputeScheduleAndReschedule()
                    _uiState.update {
                        it.copy(
                            isLoadingPrayers = false,
                            isUsingSavedCacheOffline = false,
                            prayerError = "وضع عدم الاتصال: يتم حساب المواقيت محلياً بدقة"
                        )
                    }
                }
            }
        }
    }

    fun selectCity(city: CityPreset) {
        prefs.clearCachedTimings()
        val cityTzId = city.timeZoneId.takeIf {
            ly.zadalmuslim.app.data.NusukSettingsSnapshot.isValidTimeZoneId(it)
        } ?: java.util.TimeZone.getDefault().id
        val cityTz = java.util.TimeZone.getTimeZone(cityTzId)
        val nowMillis = System.currentTimeMillis()
        updateSettings {
            it.copy(
                cityId = city.id,
                cityNameAr = city.nameAr,
                latitude = city.latitude,
                longitude = city.longitude,
                timeZoneId = cityTzId,
                methodId = city.methodId,
                isGpsActive = false
            )
        }
        val updated = _uiState.value.settings
        locationRepository.selectManualCity(city.nameAr)
        recomputeQibla(city.latitude, city.longitude)
        viewModelScope.launch(Dispatchers.IO) {
            val radius = _uiState.value.mosqueSearchResult.radiusMeters
            val cached = mosqueRepository.loadCached(city.latitude, city.longitude, radius)
            _uiState.update {
                it.copy(
                    mosqueSearchResult = cached ?: MosqueSearchResult(
                        status = MosqueSearchStatus.IDLE,
                        radiusMeters = radius,
                        centerLatitude = city.latitude,
                        centerLongitude = city.longitude
                    )
                )
            }
        }
        rawTimings = OfflinePrayerCalculator.calculateToday(
            latitude = city.latitude,
            longitude = city.longitude,
            methodId = city.methodId,
            calendar = Calendar.getInstance(cityTz).apply { timeInMillis = nowMillis },
            asrSchool = updated.asrSchool,
            hijriOffsetDays = updated.hijriOffsetDays
        )
        _uiState.update {
            it.copy(
                hijriDate = OfflinePrayerCalculator.calculateTodayHijri(
                    nowMillis = nowMillis,
                    hijriOffsetDays = updated.hijriOffsetDays,
                    timeZone = cityTz
                ),
                gregorianDate = SimpleDateFormat("EEEE d MMMM yyyy", Locale("ar")).apply {
                    timeZone = cityTz
                }.format(Date(nowMillis)),
                lastTimingsUpdatedMillis = 0L,
                isUsingSavedCacheOffline = false
            )
        }
        recomputeScheduleAndReschedule()
        refreshPrayerTimes()
    }

    fun selectCalculationMethod(methodId: Int) {
        prefs.clearCachedTimings()
        updateSettings { it.copy(methodId = methodId) }
        val updated = _uiState.value.settings
        val tz = updated.resolvedTimeZone()
        rawTimings = OfflinePrayerCalculator.calculateToday(
            latitude = updated.latitude,
            longitude = updated.longitude,
            methodId = methodId,
            calendar = Calendar.getInstance(tz),
            asrSchool = updated.asrSchool,
            hijriOffsetDays = updated.hijriOffsetDays
        )
        recomputeScheduleAndReschedule()
        refreshPrayerTimes()
    }

    fun setAsrSchool(asrSchool: Int) {
        val safeSchool = asrSchool.coerceIn(0, 1)
        prefs.clearCachedTimings()
        updateSettings { it.copy(asrSchool = safeSchool) }
        val updated = _uiState.value.settings
        val tz = updated.resolvedTimeZone()
        rawTimings = OfflinePrayerCalculator.calculateToday(
            latitude = updated.latitude,
            longitude = updated.longitude,
            methodId = updated.methodId,
            calendar = Calendar.getInstance(tz),
            asrSchool = safeSchool,
            hijriOffsetDays = updated.hijriOffsetDays
        )
        recomputeScheduleAndReschedule()
        refreshPrayerTimes()
    }

    fun setHijriOffsetDays(offsetDays: Int) {
        val safeOffset = offsetDays.coerceIn(-2, 2)
        updateSettings { it.copy(hijriOffsetDays = safeOffset) }
        val updated = _uiState.value.settings
        val tz = updated.resolvedTimeZone()
        val nowMillis = System.currentTimeMillis()
        val cached = prefs.loadCachedTimings(nowMillis = nowMillis, timeZone = tz)
            ?.takeIf { it.matches(updated, tz.id) }
        val updatedHijri = if (cached != null && cached.hijriDay.isNotBlank()) {
            OfflinePrayerCalculator.adjustHijriDate(
                raw = HijriDateInfo(
                    day = cached.hijriDay,
                    monthAr = cached.hijriMonth,
                    year = cached.hijriYear,
                    weekdayAr = cached.weekdayAr,
                    monthNumber = cached.hijriMonthNumber
                ),
                hijriOffsetDays = safeOffset,
                fallbackNowMillis = nowMillis,
                timeZone = tz
            )
        } else {
            OfflinePrayerCalculator.calculateTodayHijri(
                nowMillis = nowMillis,
                hijriOffsetDays = safeOffset,
                timeZone = tz
            )
        }
        if (cached == null || cached.timings.isEmpty()) {
            rawTimings = OfflinePrayerCalculator.calculateToday(
                latitude = updated.latitude,
                longitude = updated.longitude,
                methodId = updated.methodId,
                calendar = Calendar.getInstance(tz).apply { timeInMillis = nowMillis },
                asrSchool = updated.asrSchool,
                hijriOffsetDays = safeOffset
            )
        }
        _uiState.update { it.copy(hijriDate = updatedHijri) }
        recomputeScheduleAndReschedule()
        refreshPrayerTimes()
    }

    fun onLocationPermissionResult(granted: Boolean) {
        val audit = PermissionHelper.auditPermissions(appContext)
        _uiState.update { it.copy(permissionAudit = audit) }
        if (granted) {
            requestGpsLocation()
        } else {
            locationRepository.markPermissionDenied()
            _uiState.update {
                it.copy(
                    isFetchingGps = false,
                    gpsStatusMessage = "تم رفض إذن الموقع — يمكنك اختيار المدينة يدويًا أو استخدام آخر موقع محفوظ.",
                    mosqueSearchResult = if (it.mosqueSearchResult.mosques.isEmpty()) {
                        it.mosqueSearchResult.copy(
                            status = MosqueSearchStatus.LOCATION_DENIED,
                            messageAr = "إذن الموقع مرفوض — يتم استخدام المدينة المختارة (${it.settings.cityNameAr})."
                        )
                    } else it.mosqueSearchResult
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun requestGpsLocation() {
        val audit = PermissionHelper.auditPermissions(appContext)
        if (!audit.locationGranted) {
            val msg = "يرجى تفعيل صلاحية الموقع أولًا — يمكنك أيضًا اختيار المدينة يدويًا أو استخدام آخر موقع محفوظ."
            locationRepository.markPermissionDenied(msg)
            _uiState.update {
                it.copy(
                    permissionAudit = audit,
                    isFetchingGps = false,
                    showPermissionsOnboardingDialog = true,
                    gpsStatusMessage = msg
                )
            }
            return
        }

        if (locationRepository.shouldThrottleRequest()) {
            _uiState.update {
                it.copy(
                    snackbarMessage = "تم طلب الموقع قبل قليل — انتظر لحظات قبل إعادة المحاولة."
                )
            }
            return
        }

        locationRepository.markFetching()
        _uiState.update { it.copy(isFetchingGps = true, gpsStatusMessage = "جارٍ تحديد الموقع...") }

        val gmsAvailable = runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(appContext) ==
                ConnectionResult.SUCCESS
        }.getOrDefault(false)

        if (!gmsAvailable) {
            tryAndroidLocationManagerFallback()
            return
        }

        var completed = false
        val cts = CancellationTokenSource()
        val timeoutJob = viewModelScope.launch {
            delay(5500L)
            if (!completed) {
                completed = true
                cts.cancel()
                tryAndroidLocationManagerFallback()
            }
        }

        runCatching {
            val fusedClient = LocationServices.getFusedLocationProviderClient(appContext)
            fusedClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
                .addOnSuccessListener { location ->
                    if (completed) return@addOnSuccessListener
                    completed = true
                    timeoutJob.cancel()
                    if (location != null) {
                        applyDetectedLocation(location)
                    } else {
                        tryAndroidLocationManagerFallback()
                    }
                }
                .addOnFailureListener {
                    if (completed) return@addOnFailureListener
                    completed = true
                    timeoutJob.cancel()
                    tryAndroidLocationManagerFallback()
                }
        }.onFailure {
            if (!completed) {
                completed = true
                timeoutJob.cancel()
                tryAndroidLocationManagerFallback()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun tryAndroidLocationManagerFallback() {
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val activeProvider = listOf(
            LocationManager.NETWORK_PROVIDER,
            LocationManager.GPS_PROVIDER
        ).firstOrNull { provider ->
            runCatching { lm.isProviderEnabled(provider) }.getOrDefault(false)
        }

        if (activeProvider != null) {
            var resolved = false
            val cancelSignal = CancellationSignal()
            val timeoutJob = viewModelScope.launch {
                delay(5500L)
                if (!resolved) {
                    resolved = true
                    cancelSignal.cancel()
                    finishWithLastKnownLocationOrError(lm)
                }
            }
            runCatching {
                LocationManagerCompat.getCurrentLocation(
                    lm,
                    activeProvider,
                    cancelSignal,
                    ContextCompat.getMainExecutor(appContext)
                ) { location ->
                    if (resolved) return@getCurrentLocation
                    resolved = true
                    timeoutJob.cancel()
                    if (location != null) {
                        applyDetectedLocation(location)
                    } else {
                        finishWithLastKnownLocationOrError(lm)
                    }
                }
            }.onFailure {
                if (!resolved) {
                    resolved = true
                    timeoutJob.cancel()
                    finishWithLastKnownLocationOrError(lm)
                }
            }
        } else {
            finishWithLastKnownLocationOrError(lm)
        }
    }

    @SuppressLint("MissingPermission")
    private fun finishWithLastKnownLocationOrError(lm: LocationManager) {
        val loc = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        ).firstNotNullOfOrNull { provider ->
            runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
        }
        if (loc != null) {
            applyDetectedLocation(loc)
        } else {
            val saved = locationRepository.loadLastValidLocation()
            if (saved != null) {
                val msg = "تعذر الحصول على إشارة GPS حاليًا — تم استخدام آخر موقع صالح محفوظ."
                recomputeQibla(saved.latitude, saved.longitude)
                locationRepository.markUnavailable(msg)
                _uiState.update { it.copy(isFetchingGps = false, gpsStatusMessage = msg) }
            } else {
                val msg = "تعذر الحصول على إشارة GPS — تأكد من تفعيل خدمة الموقع أو اختر المدينة يدويًا."
                locationRepository.markProviderDisabled(msg)
                _uiState.update { it.copy(isFetchingGps = false, gpsStatusMessage = msg) }
            }
        }
    }

    private fun applyDetectedLocation(location: Location) {
        viewModelScope.launch {
            val resolvedCity = withContext(Dispatchers.IO) {
                runCatching {
                    @Suppress("DEPRECATION")
                    val list = Geocoder(appContext, Locale("ar"))
                        .getFromLocation(location.latitude, location.longitude, 1)
                    val addr = list?.firstOrNull()
                    addr?.locality ?: addr?.adminArea ?: addr?.countryName
                }.getOrNull()
            } ?: "موقعي الحالي (${(location.latitude * 100).roundToInt() / 100.0})"

            prefs.clearCachedTimings()
            val deviceTz = java.util.TimeZone.getDefault()
            val nowMillis = System.currentTimeMillis()
            updateSettings {
                it.copy(
                    cityId = "gps",
                    cityNameAr = resolvedCity,
                    latitude = location.latitude,
                    longitude = location.longitude,
                    timeZoneId = deviceTz.id,
                    isGpsActive = true
                )
            }
            val updated = _uiState.value.settings
            locationRepository.saveValidLocation(
                latitude = location.latitude,
                longitude = location.longitude,
                accuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
                labelAr = resolvedCity,
                source = LocationSource.GPS
            )
            recomputeQibla(location.latitude, location.longitude)
            rawTimings = OfflinePrayerCalculator.calculateToday(
                latitude = location.latitude,
                longitude = location.longitude,
                methodId = updated.methodId,
                calendar = Calendar.getInstance(deviceTz).apply { timeInMillis = nowMillis },
                asrSchool = updated.asrSchool,
                hijriOffsetDays = updated.hijriOffsetDays
            )
            recomputeScheduleAndReschedule()
            _uiState.update {
                it.copy(
                    isFetchingGps = false,
                    gpsStatusMessage = "تم تحديث الموقع: $resolvedCity"
                )
            }
            refreshPrayerTimes()
        }
    }

    fun clearSavedLocation() {
        locationRepository.clearSavedLocation()
        mosqueRepository.clearAllCache()
        _uiState.update {
            it.copy(
                mosqueSearchResult = MosqueSearchResult(
                    status = MosqueSearchStatus.IDLE,
                    radiusMeters = it.mosqueSearchResult.radiusMeters
                ),
                snackbarMessage = "تم حذف الموقع المحفوظ وذاكرة المساجد المؤقتة."
            )
        }
    }

    fun useSavedLocationForQibla() {
        val saved = locationRepository.loadLastValidLocation()
        if (saved == null) {
            _uiState.update { it.copy(snackbarMessage = "لا يوجد موقع GPS محفوظ بعد — اختر مدينة أو فعّل الموقع.") }
            return
        }
        val label = saved.labelAr.ifBlank { "آخر موقع محفوظ" }
        selectCustomLocation(label, saved.latitude, saved.longitude)
    }

    fun setMosqueSearchRadius(radiusMeters: Int) {
        val safeRadius = radiusMeters.coerceIn(500, 15_000)
        _uiState.update {
            it.copy(mosqueSearchResult = it.mosqueSearchResult.copy(radiusMeters = safeRadius))
        }
        searchNearbyMosques(forceRefresh = false)
    }

    fun searchNearbyMosques(forceRefresh: Boolean = false) {
        val settings = _uiState.value.settings
        val radius = _uiState.value.mosqueSearchResult.radiusMeters.coerceIn(500, 15_000)
        _uiState.update {
            it.copy(
                mosqueSearchResult = it.mosqueSearchResult.copy(
                    status = MosqueSearchStatus.LOADING,
                    radiusMeters = radius,
                    messageAr = "جارٍ البحث عن المساجد القريبة..."
                )
            )
        }
        viewModelScope.launch {
            val result = mosqueRepository.searchNearbyMosques(
                latitude = settings.latitude,
                longitude = settings.longitude,
                radiusMeters = radius,
                forceRefresh = forceRefresh
            )
            _uiState.update { it.copy(mosqueSearchResult = result) }
        }
    }

    private fun recomputeQibla(lat: Double, lon: Double) {
        compassMonitor.updateLocation(lat, lon)
        val qiblaDeg = QiblaMath.calculateQiblaBearing(lat, lon)
        val distKm = QiblaMath.calculateDistanceKm(lat, lon)
        val declination = QiblaMath.calculateMagneticDeclinationDeg(lat, lon)
        _uiState.update {
            it.copy(
                qiblaBearingDeg = qiblaDeg,
                distanceToKaabaKm = distKm,
                magneticDeclinationDeg = declination
            )
        }
    }

    fun updateLocationSearchQuery(query: String) {
        val trimmed = query.trim()
        locationSearchJob?.cancel()

        if (trimmed.isBlank()) {
            _uiState.update {
                it.copy(
                    locationSearchQuery = query,
                    locationSearchResults = emptyList(),
                    isSearchingLocation = false,
                    locationSearchError = null
                )
            }
            return
        }

        // Instant local matches + direct coordinate parsing even while offline
        val localMatches = NusukCatalog.cities.filter {
            it.nameAr.contains(trimmed, ignoreCase = true) ||
                it.countryAr.contains(trimmed, ignoreCase = true)
        }.map {
            GlobalPlaceResult(
                nameAr = it.nameAr,
                subtitleAr = "${it.countryAr} • قائمة مدن التطبيق",
                latitude = it.latitude,
                longitude = it.longitude
            )
        }

        val parsedCoords = IslamicRepository.parseCoordinates(trimmed)?.let { (lat, lon) ->
            GlobalPlaceResult(
                nameAr = "موقع مخصص (${(lat * 1000).roundToInt() / 1000.0}, ${(lon * 1000).roundToInt() / 1000.0})",
                subtitleAr = "إحداثيات مباشرة — اضغط للتطبيق",
                latitude = lat,
                longitude = lon
            )
        }

        val immediate = buildList {
            if (parsedCoords != null) add(parsedCoords)
            addAll(localMatches)
        }

        _uiState.update {
            it.copy(
                locationSearchQuery = query,
                locationSearchResults = immediate,
                isSearchingLocation = trimmed.length >= 2 && parsedCoords == null,
                locationSearchError = null
            )
        }

        if (trimmed.length < 2 || parsedCoords != null) return

        locationSearchJob = viewModelScope.launch {
            delay(500L)
            if (!AdhanAudioCache.isNetworkConnected(appContext)) {
                _uiState.update {
                    it.copy(
                        isSearchingLocation = false,
                        locationSearchError = if (immediate.isEmpty()) {
                            "أنت غير متصل بالإنترنت — يمكنك اختيار مدينة من القائمة أو إدخال الإحداثيات يدوياً"
                        } else null
                    )
                }
                return@launch
            }

            val remoteResult = IslamicRepository.searchPlacesOnlineResult(trimmed)
            val remote = remoteResult.getOrDefault(emptyList())
            val remoteErrorMessage = remoteResult.exceptionOrNull()?.message
            val finalRemote = if (remote.isNotEmpty()) {
                remote
            } else {
                withContext(Dispatchers.IO) {
                    runCatching {
                        @Suppress("DEPRECATION")
                        Geocoder(appContext, Locale("ar"))
                            .getFromLocationName(trimmed, 8)
                            .orEmpty()
                            .mapNotNull { addr ->
                                val label = addr.locality ?: addr.subAdminArea ?: addr.adminArea ?: addr.featureName
                                    ?: return@mapNotNull null
                                val sub = listOfNotNull(addr.adminArea, addr.countryName)
                                    .filter { it.isNotBlank() && it != label }
                                    .distinct()
                                    .joinToString(" • ")
                                GlobalPlaceResult(
                                    nameAr = label,
                                    subtitleAr = sub.ifBlank { "نتيجة البحث العالمي" },
                                    latitude = addr.latitude,
                                    longitude = addr.longitude
                                )
                            }
                    }.getOrDefault(emptyList())
                }
            }

            val merged = (immediate + finalRemote).fold(mutableListOf<GlobalPlaceResult>()) { acc, item ->
                val duplicate = acc.any { existing ->
                    abs(existing.latitude - item.latitude) < 0.02 &&
                        abs(existing.longitude - item.longitude) < 0.02 &&
                        existing.nameAr == item.nameAr
                }
                if (!duplicate) acc.add(item)
                acc
            }

            _uiState.update {
                it.copy(
                    locationSearchResults = merged,
                    isSearchingLocation = false,
                    locationSearchError = if (merged.isEmpty()) {
                        remoteErrorMessage ?: "لم يتم العثور على نتائج مطابقة — جرّب اسماً آخر أو أدخل الإحداثيات"
                    } else null
                )
            }
        }
    }

    fun selectCustomLocation(nameAr: String, latitude: Double, longitude: Double) {
        val safeLat = latitude.coerceIn(-89.9, 89.9)
        val safeLon = longitude.coerceIn(-180.0, 180.0)
        val cleanName = nameAr.trim().ifBlank {
            "موقع مخصص (${(safeLat * 100).roundToInt() / 100.0}, ${(safeLon * 100).roundToInt() / 100.0})"
        }
        val fallbackTz = java.util.TimeZone.getDefault()
        val nowMillis = System.currentTimeMillis()
        prefs.clearCachedTimings()
        updateSettings {
            it.copy(
                cityId = "custom_${(safeLat * 100).roundToInt()}_${(safeLon * 100).roundToInt()}",
                cityNameAr = cleanName,
                latitude = safeLat,
                longitude = safeLon,
                timeZoneId = fallbackTz.id,
                isGpsActive = false
            )
        }
        val updated = _uiState.value.settings
        recomputeQibla(safeLat, safeLon)
        rawTimings = OfflinePrayerCalculator.calculateToday(
            latitude = safeLat,
            longitude = safeLon,
            methodId = updated.methodId,
            calendar = Calendar.getInstance(fallbackTz).apply { timeInMillis = nowMillis },
            asrSchool = updated.asrSchool,
            hijriOffsetDays = updated.hijriOffsetDays
        )
        recomputeScheduleAndReschedule()
        _uiState.update {
            it.copy(
                isFetchingGps = false,
                gpsStatusMessage = "تم تحديد الموقع: $cleanName",
                locationSearchQuery = "",
                locationSearchResults = emptyList(),
                locationSearchError = null,
                lastTimingsUpdatedMillis = 0L,
                isUsingSavedCacheOffline = false
            )
        }
        refreshPrayerTimes()
    }

    fun toggle24HourFormat() {
        updateSettings { it.copy(use24HourFormat = !it.use24HourFormat) }
        ZadPrayerWidgetProvider.requestUpdate(appContext)
    }

    fun set24HourFormat(use24h: Boolean) {
        updateSettings { it.copy(use24HourFormat = use24h) }
        ZadPrayerWidgetProvider.requestUpdate(appContext)
    }

    fun selectMuezzin(muezzinId: String) {
        val currentPreviewId = _uiState.value.previewingMuezzinId
        if (currentPreviewId != null && currentPreviewId != muezzinId) {
            adhanPreviewPlayer.stop()
        }
        updateSettings { it.copy(muezzinId = muezzinId) }
        AlarmScheduler.rescheduleAll(appContext, rawTimings.ifEmpty { null })
        updateAlarmDiagnostics()
    }

    fun toggleMuezzinPreview(muezzinId: String? = null) {
        val targetId = muezzinId ?: _uiState.value.settings.muezzinId
        val muezzin = AdhanManifestRepository.findMuezzin(appContext, targetId)
            ?: AdhanManifestRepository.getDefaultMuezzin(appContext)
        adhanPreviewPlayer.togglePreview(muezzin.id, muezzin.audioUrl)
    }

    fun setDownloadOnWifiOnly(wifiOnly: Boolean) {
        updateSettings { it.copy(downloadOnWifiOnly = wifiOnly) }
    }

    fun downloadMuezzin(muezzinId: String) {
        val info = AdhanManifestRepository.findMuezzin(appContext, muezzinId) ?: return
        if (info.isDefault || info.id == "system_alarm") return
        if (!AdhanAudioCache.isHttpsUrl(info.audioUrl)) {
            _uiState.update {
                it.copy(snackbarMessage = "لا يوجد رابط HTTPS مرخّص مهيّأ لهذا المؤذن حاليًا؛ سيعمل الصوت الافتراضي المحلي.")
            }
            AdhanAudioRepository.refreshLocalStates(appContext)
            return
        }
        val wifiOnly = _uiState.value.settings.downloadOnWifiOnly
        val enqueued = AdhanWorkScheduler.enqueueMuezzinDownload(appContext, info.id, wifiOnly)
        if (enqueued) {
            _uiState.update {
                it.copy(
                    snackbarMessage = if (wifiOnly) {
                        "تمت جدولة تحميل ${info.nameAr} عند توفر Wi-Fi."
                    } else {
                        "تمت جدولة تحميل ${info.nameAr}."
                    }
                )
            }
        }
    }

    fun pauseMuezzinDownload(muezzinId: String) {
        AdhanAudioRepository.pauseDownload(muezzinId)
    }

    fun cancelMuezzinDownload(muezzinId: String) {
        AdhanWorkScheduler.cancelMuezzinDownload(appContext, muezzinId)
    }

    fun retryMuezzinDownload(muezzinId: String) {
        downloadMuezzin(muezzinId)
    }

    fun deleteMuezzinAudio(muezzinId: String) {
        val info = AdhanManifestRepository.findMuezzin(appContext, muezzinId) ?: return
        if (info.isDefault || info.id == "system_alarm") return
        val deleted = AdhanAudioRepository.deleteDownloadedAudio(appContext, muezzinId)
        _uiState.update {
            it.copy(
                snackbarMessage = if (deleted) {
                    "تم حذف الملف المحلي لصوت ${info.nameAr}."
                } else {
                    "تعذّر حذف الملف المحلي لصوت ${info.nameAr}."
                }
            )
        }
    }

    fun deleteAllMuezzinAudio() {
        val removed = AdhanAudioRepository.deleteAllDownloadedAudio(appContext)
        _uiState.update {
            it.copy(
                snackbarMessage = if (removed > 0) {
                    "تم حذف جميع أصوات الأذان المحمّلة ($removed ملف)."
                } else {
                    "لا توجد أصوات أذان محمّلة لحذفها."
                }
            )
        }
    }

    fun stopMuezzinPreview() {
        adhanPreviewPlayer.stop()
    }

    fun setAutoAdhanEnabled(enabled: Boolean) {
        updateSettings { it.copy(autoAdhanEnabled = enabled) }
        AlarmScheduler.rescheduleAll(appContext, rawTimings.ifEmpty { null })
        updateAlarmDiagnostics()
    }

    fun setPrayerAdhanEnabled(key: PrayerKey, enabled: Boolean) {
        if (!key.hasAdhan) return
        updateSettings { snapshot ->
            val updatedMap = snapshot.prayerAdhanEnabledMap.toMutableMap()
            updatedMap[key] = enabled
            snapshot.copy(prayerAdhanEnabledMap = updatedMap)
        }
        AlarmScheduler.rescheduleAll(appContext, rawTimings.ifEmpty { null })
        updateAlarmDiagnostics()
    }

    fun setPrayerPreReminderMinutes(minutes: Int) {
        updateSettings { it.copy(prayerPreReminderMinutes = minutes.coerceIn(0, 30)) }
        AlarmScheduler.rescheduleAll(appContext, rawTimings.ifEmpty { null })
        updateAlarmDiagnostics()
    }

    fun adjustPrayerTimeOffset(key: PrayerKey, deltaMinutes: Int) {
        val current = _uiState.value.settings.prayerOffsetMinutes(key)
        setPrayerTimeOffset(key, current + deltaMinutes)
    }

    fun setPrayerTimeOffset(key: PrayerKey, minutes: Int) {
        val clamped = minutes.coerceIn(-60, 60)
        updateSettings { snapshot ->
            val updatedOffsets = snapshot.prayerTimeOffsets.toMutableMap()
            updatedOffsets[key] = clamped
            snapshot.copy(prayerTimeOffsets = updatedOffsets)
        }
        recomputeScheduleAndReschedule()
    }

    fun resetAllPrayerOffsets() {
        updateSettings { snapshot ->
            snapshot.copy(prayerTimeOffsets = PrayerKey.entries.associateWith { 0 })
        }
        recomputeScheduleAndReschedule()
        _uiState.update { it.copy(snackbarMessage = "تمت إعادة ضبط أوقات الصلوات إلى التوقيت الأصلي") }
    }

    private fun recomputeScheduleAndReschedule() {
        val settings = _uiState.value.settings
        val settingsTz = settings.resolvedTimeZone()
        if (rawTimings.isNotEmpty()) {
            val computed = PrayerTimeFormatter.computeSchedule(
                rawTimings,
                System.currentTimeMillis(),
                settings.use24HourFormat,
                settings.prayerTimeOffsets,
                settingsTz
            )
            _uiState.update {
                it.copy(
                    prayerItems = computed.items,
                    nextPrayerNameAr = computed.nextPrayerNameAr,
                    nextPrayerRemaining = computed.nextPrayerRemaining
                )
            }
        }
        AlarmScheduler.rescheduleAll(appContext, rawTimings.ifEmpty { null })
        updateAlarmDiagnostics()
        ZadPrayerWidgetProvider.requestUpdate(appContext)
    }

    fun setFridayKahfReminderEnabled(enabled: Boolean) {
        updateSettings { it.copy(fridayKahfReminderEnabled = enabled) }
        AlarmScheduler.rescheduleAll(appContext, rawTimings.ifEmpty { null })
        updateAlarmDiagnostics()
    }

    fun togglePrayerCompletedToday(key: PrayerKey) {
        if (!key.hasAdhan) return
        updateSettings { snapshot ->
            val mutable = snapshot.completedPrayersToday.toMutableSet()
            if (mutable.contains(key)) mutable.remove(key) else mutable.add(key)
            snapshot.copy(completedPrayersToday = mutable)
        }
    }

    fun setAdhankrBubbleEnabled(enabled: Boolean) {
        updateSettings { it.copy(adhkarBubbleEnabled = enabled) }
        AlarmScheduler.rescheduleAll(appContext, rawTimings.ifEmpty { null })
        updateAlarmDiagnostics()
    }

    fun launchFullScreenAdhanPreview() {
        adhanPreviewPlayer.stop()
        val settings = _uiState.value.settings
        val intent = Intent(appContext, AdhanAlarmActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, _uiState.value.nextPrayerNameAr)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, settings.muezzinId)
            putExtra(AdhanAlarmActivity.EXTRA_CITY_NAME, settings.cityNameAr)
            putExtra(AdhanAlarmActivity.EXTRA_IS_TEST, true)
        }
        appContext.startActivity(intent)
    }

    private fun missingMuezzinAudioWarning(): String {
        val selectedId = _uiState.value.settings.muezzinId
        if (selectedId == "system_alarm") return ""
        val cached = AdhanAudioCache.getCachedFile(appContext, selectedId)
        return if (cached == null) {
            "\nتنبيه: صوت المؤذن المختار غير محمّل محليًا بعد، لذلك سيعمل صوت منبه الهاتف الاحتياطي حتى تضغط «تحميل» بجانب المؤذن في الإعدادات."
        } else {
            ""
        }
    }

    fun scheduleRealSystemAdhanTest5s() {
        val audit = PermissionHelper.auditPermissions(appContext)
        _uiState.update { it.copy(permissionAudit = audit) }
        val result = AlarmScheduler.scheduleDiagnosticAdhanTest(appContext, delaySeconds = 5)
        updateAlarmDiagnostics()
        val msg = when {
            !audit.notificationsGranted || !audit.exactAlarmGranted ->
                "تمت جدولة اختبار بعد 5 ثوانٍ بوضع مقيّد — يرجى تفعيل «الإشعارات» و«المنبهات الدقيقة» أولاً لضمان العمل في الخلفية"
            !result.usedExactAlarm ->
                "تمت جدولة الاختبار (5 ث) بوضع غير دقيق — فعّل إذن المنبهات الدقيقة من الإعدادات"
            else ->
                "سيعمل الأذان الحقيقي خلال 5 ثوانٍ عبر منبه النظام — اقفل الشاشة أو اخرج من التطبيق الآن للمعاينة الفعلية"
        } + missingMuezzinAudioWarning()
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun scheduleTestAllAdhans() {
        scheduleTestAllAdhansInternal(enableRebootRestore = false)
    }

    fun scheduleTestAllAdhansWithRebootRestore() {
        scheduleTestAllAdhansInternal(enableRebootRestore = true)
    }

    private fun scheduleTestAllAdhansInternal(enableRebootRestore: Boolean) {
        val audit = PermissionHelper.auditPermissions(appContext)
        val entries = AlarmScheduler.scheduleTestAllAdhans(
            context = appContext,
            enableDiagnosticRestore = enableRebootRestore
        )
        updateAlarmDiagnostics()
        val restoreNote = if (enableRebootRestore) {
            " • سيتم استكمال الصلوات المتبقية تلقائيًا بعد إعادة التشغيل وفتح قفل الشاشة (خلال مدة الاختبار فقط)"
        } else {
            " • هذا الاختبار مؤقت ولا يُستأنف بعد إعادة التشغيل (بخلاف أذانات الصلوات الحقيقية الـ35)"
        }
        val msg = (if (!audit.notificationsGranted || !audit.exactAlarmGranted) {
            "تمت جدولة الصلوات الخمس (كل دقيقتين) بوضع مقيّد — فعّل «الإشعارات» و«المنبهات الدقيقة» أولاً"
        } else {
            "تمت جدولة اختبار الصلوات الخمس (${entries.size} أذانات) بفاصل دقيقتين بين كل أذان — تابع السجل أدناه"
        }) + restoreNote + missingMuezzinAudioWarning()
        _uiState.update { it.copy(permissionAudit = audit, snackbarMessage = msg) }
    }

    fun refreshAdhanLogs() {
        updateAlarmDiagnostics()
    }

    fun clearAdhanLogs() {
        prefs.clearAdhanLogs()
        updateAlarmDiagnostics()
        _uiState.update { it.copy(snackbarMessage = "تم مسح سجل تنفيذ الأذان") }
    }

    fun scheduleRealSystemBubbleTest5s(category: String = "morning") {
        val audit = PermissionHelper.auditPermissions(appContext)
        _uiState.update { it.copy(permissionAudit = audit) }
        val result = AlarmScheduler.scheduleDiagnosticBubbleTest(appContext, category = category, delaySeconds = 5)
        updateAlarmDiagnostics()
        val msg = when {
            !audit.overlayGranted ->
                "تمت جدولة تذكير الأذكار بعد 5 ثوانٍ (سيصل كإشعار لأن صلاحية «الظهور فوق التطبيقات» غير مفعلة)"
            !result.usedExactAlarm ->
                "تمت جدولة اختبار الفقاعة بعد 5 ثوانٍ بوضع غير دقيق — فعّل المنبهات الدقيقة لضمان التوقيت"
            else ->
                "ستظهر فقاعة الأذكار خلال 5 ثوانٍ عبر النظام — يمكنك الخروج للشاشة الرئيسية الآن للتأكد"
        }
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun triggerFloatingBubbleTest(category: String) {
        val audit = PermissionHelper.auditPermissions(appContext)
        if (!audit.overlayGranted) {
            _uiState.update {
                it.copy(
                    permissionAudit = audit,
                    showPermissionsOnboardingDialog = true,
                    snackbarMessage = "يرجى تفعيل صلاحية الظهور فوق التطبيقات لتشغيل فقاعة الشاشة"
                )
            }
            return
        }
        val intent = Intent(appContext, FloatingBubbleService::class.java).apply {
            putExtra(FloatingBubbleService.EXTRA_CATEGORY, category)
        }
        val started = runCatching {
            ContextCompat.startForegroundService(appContext, intent)
        }.isSuccess
        _uiState.update {
            it.copy(
                snackbarMessage = if (started) {
                    "تم إظهار فقاعة الأذكار فوق شاشة الهاتف — ستبقى حتى تضغط عليها"
                } else {
                    "تعذر تشغيل الخدمة العائمة حالياً — تم إرسال تنبيه الأذكار بدلاً منها"
                }
            )
        }
    }

    // Mushaf actions
    fun goToMushafPage(page: Int) {
        val safePage = page.coerceIn(1, 604)
        if (mushafAudioPlayer.state.value.isPlaying) {
            mushafAudioPlayer.stop()
        }
        updateSettings { it.copy(currentPage = safePage) }
    }

    fun saveBookmarkCurrentPage() {
        val page = _uiState.value.settings.currentPage
        updateSettings { it.copy(bookmarkPage = page) }
        _uiState.update { it.copy(snackbarMessage = "تم حفظ العلامة عند الصفحة $page") }
    }

    fun goToBookmarkedPage() {
        goToMushafPage(_uiState.value.settings.bookmarkPage)
    }

    fun updateSurahSearch(query: String) {
        _uiState.update { it.copy(surahSearchQuery = query) }
        ayahSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _uiState.update { it.copy(ayahSearchHits = emptyList()) }
            return
        }
        ayahSearchJob = viewModelScope.launch {
            delay(180L)
            val hits = runCatching {
                quranRepository.searchAyahsOffline(trimmed, limit = 60)
            }.getOrDefault(emptyList())
            _uiState.update { it.copy(ayahSearchHits = hits) }
        }
    }

    fun openSurahInReader(surahNumber: Int, targetAyah: Int = 1) {
        val safeSurah = surahNumber.coerceIn(1, 114)
        val safeAyah = targetAyah.coerceAtLeast(1)
        val startPage = NusukCatalog.surahStartPages.getOrElse(safeSurah - 1) { 1 }
        _uiState.update {
            it.copy(
                activeReaderSurahNumber = safeSurah,
                activeReaderTargetAyah = safeAyah
            )
        }
        readerLoadJob?.cancel()
        readerLoadJob = viewModelScope.launch {
            val ayahs = runCatching { quranRepository.getAyahsBySurah(safeSurah) }
                .getOrDefault(emptyList())
            val resolvedPage = ayahs.firstOrNull { it.numberInSurah == safeAyah }?.page?.takeIf { it > 0 }
                ?: startPage
            _uiState.update {
                it.copy(
                    activeReaderAyahs = ayahs,
                    activeReaderTargetAyah = safeAyah
                )
            }
            runCatching {
                quranRepository.saveReadingProgress(
                    surahNumber = safeSurah,
                    ayahNumber = safeAyah,
                    page = resolvedPage
                )
            }
        }
    }

    fun saveReaderProgress(
        surahNumber: Int,
        ayahNumber: Int,
        page: Int,
        scrollIndex: Int = 0,
        scrollOffset: Int = 0
    ) {
        viewModelScope.launch {
            runCatching {
                quranRepository.saveReadingProgress(
                    surahNumber = surahNumber,
                    ayahNumber = ayahNumber,
                    page = page,
                    scrollIndex = scrollIndex,
                    scrollOffset = scrollOffset
                )
            }
        }
    }

    fun toggleAyahBookmark(surahNumber: Int, surahNameAr: String, ayahNumber: Int, page: Int) {
        viewModelScope.launch {
            val added = runCatching {
                quranRepository.toggleBookmark(
                    surahNumber = surahNumber,
                    surahNameAr = surahNameAr,
                    ayahNumber = ayahNumber,
                    page = page
                )
            }.getOrNull() ?: return@launch
            _uiState.update {
                it.copy(
                    snackbarMessage = if (added) {
                        "تم حفظ علامة: $surahNameAr، آية $ayahNumber"
                    } else {
                        "تمت إزالة العلامة: $surahNameAr، آية $ayahNumber"
                    }
                )
            }
        }
    }

    fun removeBookmarkById(id: Long) {
        viewModelScope.launch {
            runCatching { quranRepository.removeBookmarkById(id) }
            _uiState.update { it.copy(snackbarMessage = "تم حذف العلامة المرجعية") }
        }
    }

    fun setQuranFontSize(sizeSp: Int) {
        updateSettings { it.copy(quranFontSizeSp = sizeSp.coerceIn(16, 40)) }
    }

    fun setQuranFontFamily(familyId: String) {
        val safe = if (familyId == "ibm_plex") "ibm_plex" else "amiri"
        updateSettings { it.copy(quranFontFamilyId = safe) }
    }

    fun setShowMushafStorage(show: Boolean) {
        _uiState.update { it.copy(showMushafStorage = show) }
        if (show) refreshMushafStorageInfo()
    }

    fun refreshMushafStorageInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            val dbSize = runCatching { quranRepository.getDatabaseSizeBytes() }.getOrDefault(0L)
            val recItems = runCatching { RecitationAudioRepository.getDownloadedEntries(appContext) }
                .getOrDefault(emptyList())
            val recTotal = runCatching { RecitationAudioRepository.getTotalRecitationsSizeBytes(appContext) }
                .getOrDefault(0L)
            _uiState.update {
                it.copy(
                    quranDbSizeBytes = dbSize,
                    downloadedRecitations = recItems,
                    totalRecitationsSizeBytes = recTotal
                )
            }
        }
    }

    fun toggleSurahRecitation(surahNumber: Int, surahNameAr: String) {
        val audioState = _uiState.value.mushafAudioState
        val qariId = _uiState.value.settings.qariId
        if (audioState.isPlaying && audioState.activeSurahNumber == surahNumber && audioState.activeQariId == qariId) {
            mushafAudioPlayer.stop()
            return
        }
        viewModelScope.launch {
            val (localFile, entry) = withContext(Dispatchers.IO) {
                val manifestEntry = RecitationManifestRepository.findEntry(appContext, qariId, surahNumber)
                val valid = RecitationAudioRepository.getValidLocalSurahFile(
                    context = appContext,
                    qariId = qariId,
                    surahNumber = surahNumber,
                    expectedSizeBytes = manifestEntry.sizeBytes,
                    expectedSha256 = manifestEntry.sha256
                )
                valid to manifestEntry
            }
            val started = mushafAudioPlayer.playSurah(
                context = appContext,
                qariId = qariId,
                surahNumber = surahNumber,
                surahNameAr = surahNameAr,
                localFile = localFile,
                streamUrl = entry.audioUrl
            )
            if (!started) {
                val errMsg = mushafAudioPlayer.state.value.errorMessage
                if (!errMsg.isNullOrBlank()) {
                    _uiState.update { it.copy(snackbarMessage = errMsg) }
                }
            }
        }
    }

    fun downloadSurahRecitation(surahNumber: Int) {
        val qariId = _uiState.value.settings.qariId
        val entry = RecitationManifestRepository.findEntry(appContext, qariId, surahNumber)
        if (!RecitationManifestRepository.isValidHttpsUrl(entry.audioUrl)) {
            _uiState.update {
                it.copy(snackbarMessage = "لا يوجد رابط HTTPS مرخّص مهيّأ لهذه التلاوة في recitation_manifest.json بعد.")
            }
            return
        }
        val wifiOnly = _uiState.value.settings.downloadOnWifiOnly
        RecitationDownloadWorker.enqueueDownload(appContext, qariId, surahNumber, wifiOnly)
        _uiState.update { it.copy(snackbarMessage = "تم جدولة تحميل التلاوة للاستماع دون إنترنت.") }
    }

    fun pauseSurahRecitationDownload(surahNumber: Int) {
        RecitationAudioRepository.pauseDownload(_uiState.value.settings.qariId, surahNumber)
    }

    fun cancelSurahRecitationDownload(surahNumber: Int) {
        RecitationDownloadWorker.cancelDownload(appContext, _uiState.value.settings.qariId, surahNumber)
        refreshMushafStorageInfo()
    }

    fun deleteSurahRecitation(qariId: String, surahNumber: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val deleted = RecitationAudioRepository.deleteRecitation(appContext, qariId, surahNumber)
            refreshMushafStorageInfo()
            _uiState.update {
                it.copy(
                    snackbarMessage = if (deleted) {
                        "تم حذف ملف التلاوة المحلي."
                    } else {
                        "تعذّر حذف ملف التلاوة."
                    }
                )
            }
        }
    }

    fun deleteAllSurahRecitations() {
        viewModelScope.launch(Dispatchers.IO) {
            val count = RecitationAudioRepository.deleteAllRecitations(appContext)
            refreshMushafStorageInfo()
            _uiState.update {
                it.copy(snackbarMessage = "تم حذف $count من ملفات التلاوات المحمّلة.")
            }
        }
    }

    fun selectMushafEdition(edition: MushafEdition) {
        updateSettings { it.copy(mushafEditionId = edition.id) }
    }

    fun selectQari(qariId: String) {
        updateSettings { it.copy(qariId = qariId) }
        viewModelScope.launch(Dispatchers.IO) {
            RecitationAudioRepository.refreshLocalStates(appContext, qariId)
        }
    }

    fun togglePageAudioPlayback() {
        if (_uiState.value.mushafAudioState.isPlaying) {
            mushafAudioPlayer.stop()
            return
        }
        val page = _uiState.value.settings.currentPage
        val surahNumber = NusukCatalog.surahStartPages
            .indexOfLast { it <= page }
            .let { if (it >= 0) it + 1 else 1 }
        val surahName = NusukCatalog.defaultSurahList
            .firstOrNull { it.number == surahNumber }?.nameAr ?: "سورة $surahNumber"
        toggleSurahRecitation(surahNumber, surahName)
    }

    fun setKhatmahTargetDays(days: Int) {
        updateSettings { it.copy(khatmahTargetDays = days.coerceIn(7, 365)) }
    }

    fun markCurrentMushafPageRead() {
        val updated = prefs.update { snapshot ->
            val nextTotal = (snapshot.khatmahCompletedTotal + 1).coerceAtMost(604)
            val nextToday = snapshot.khatmahReadTodayPages + 1
            snapshot.copy(
                khatmahCompletedTotal = nextTotal,
                khatmahReadTodayPages = nextToday
            )
        }
        _uiState.update { state ->
            val target = updated.khatmahDailyTargetPages
            val msg = when {
                updated.khatmahCompletedTotal >= 604 -> "ما شاء الله! أتممت الختمة المباركة (604 صفحات)"
                updated.khatmahReadTodayPages == target -> "أحسنت! أتممت ورد اليوم ($target صفحات)"
                else -> "تم تسجيل قراءة الصفحة (${updated.khatmahReadTodayPages}/$target اليوم)"
            }
            state.copy(settings = updated, snackbarMessage = msg)
        }
    }

    fun resetKhatmahProgress() {
        updateSettings { it.copy(khatmahCompletedTotal = 0, khatmahReadTodayPages = 0) }
        _uiState.update { it.copy(snackbarMessage = "تم تصفير خطة الختمة للبدء من جديد") }
    }

    // Adhkar & Tasbih actions
    fun selectAdhkarCategory(category: AdhkarCategory) {
        _uiState.update { it.copy(selectedAdhkarCategory = category) }
    }

    fun decrementDhikr(id: String) {
        _uiState.update { state ->
            val current = state.adhkarRemainingMap[id] ?: 0
            if (current <= 0) return@update state
            val mutable = state.adhkarRemainingMap.toMutableMap()
            mutable[id] = current - 1
            state.copy(adhkarRemainingMap = mutable)
        }
    }

    fun resetAdhkarCategory(category: AdhkarCategory) {
        val source = AdhkarCatalog.itemsForCategory(category)
        _uiState.update { state ->
            val mutable = state.adhkarRemainingMap.toMutableMap()
            source.forEach { mutable[it.id] = it.repeatCount }
            state.copy(adhkarRemainingMap = mutable)
        }
    }

    fun incrementTasbih() {
        var hitTarget = false
        val updated = prefs.update { snapshot ->
            val target = snapshot.tasbihTargetCount
            val nextCount = if (target > 0 && snapshot.tasbihCount >= target) {
                1
            } else {
                snapshot.tasbihCount + 1
            }
            val nextCycles = if (target > 0 && nextCount == target) {
                hitTarget = true
                snapshot.tasbihCyclesCount + 1
            } else {
                snapshot.tasbihCyclesCount
            }
            snapshot.copy(
                tasbihCount = nextCount,
                tasbihTotalCount = snapshot.tasbihTotalCount + 1L,
                tasbihCyclesCount = nextCycles
            )
        }
        if (hitTarget) {
            when {
                updated.tasbihVibrateOnTarget -> TasbihHaptics.vibrateTargetReached(appContext)
                updated.tasbihVibrateOnTap -> TasbihHaptics.vibrateTap(appContext)
            }
            _uiState.update {
                it.copy(
                    settings = updated,
                    tasbihTargetReachedPulse = it.tasbihTargetReachedPulse + 1
                )
            }
        } else {
            if (updated.tasbihVibrateOnTap) {
                TasbihHaptics.vibrateTap(appContext)
            }
            _uiState.update { it.copy(settings = updated) }
        }
    }

    fun decrementTasbih() {
        updateSettings { snapshot ->
            if (snapshot.tasbihCount <= 0) return@updateSettings snapshot
            snapshot.copy(
                tasbihCount = (snapshot.tasbihCount - 1).coerceAtLeast(0),
                tasbihTotalCount = (snapshot.tasbihTotalCount - 1L).coerceAtLeast(0L)
            )
        }
    }

    fun resetTasbih() {
        updateSettings { it.copy(tasbihCount = 0, tasbihCyclesCount = 0) }
    }

    fun resetTasbihTotal() {
        updateSettings { it.copy(tasbihCount = 0, tasbihCyclesCount = 0, tasbihTotalCount = 0L) }
        _uiState.update { it.copy(snackbarMessage = "تم تصفير العداد الإجمالي للمسبحة") }
    }

    fun setTasbihTarget(target: Int) {
        val safeTarget = target.coerceIn(0, 100000)
        updateSettings { snapshot ->
            val wrappedCount = if (safeTarget > 0 && snapshot.tasbihCount > safeTarget) {
                snapshot.tasbihCount % safeTarget
            } else {
                snapshot.tasbihCount
            }
            snapshot.copy(tasbihTargetCount = safeTarget, tasbihCount = wrappedCount)
        }
    }

    fun setTasbihVibrateOnTap(enabled: Boolean) {
        updateSettings { it.copy(tasbihVibrateOnTap = enabled) }
        if (enabled) {
            TasbihHaptics.vibrateTap(appContext)
        }
    }

    fun setTasbihVibrateOnTarget(enabled: Boolean) {
        updateSettings { it.copy(tasbihVibrateOnTarget = enabled) }
        if (enabled) {
            TasbihHaptics.vibrateTap(appContext)
        }
    }

    fun selectTasbihPhrase(phrase: String) {
        updateSettings { it.copy(tasbihPhrase = phrase.trim().ifBlank { NusukCatalog.tasbihPhrases.first() }, tasbihCount = 0) }
    }

    // Theme & Appearance actions
    fun selectThemePreset(preset: AppThemePreset) {
        updateSettings { it.copy(themePresetId = preset.id) }
    }

    fun selectPatternStyle(style: IslamicPatternStyle) {
        updateSettings { it.copy(patternStyleId = style.id) }
    }

    fun setDarkMode(dark: Boolean) {
        updateSettings { it.copy(isDarkMode = dark) }
    }

    // Permissions onboarding & audit
    fun refreshPermissionAudit() {
        val audit = PermissionHelper.auditPermissions(appContext)
        AlarmScheduler.rescheduleAll(appContext, rawTimings.ifEmpty { null })
        val diag = AlarmScheduler.inspectScheduledAlarms(appContext).summaryLineAr
        val logs = prefs.loadAdhanLogs()
        _uiState.update {
            it.copy(
                permissionAudit = audit,
                diagnosticSummaryText = diag,
                adhanLogs = logs
            )
        }
    }

    private fun updateAlarmDiagnostics() {
        val diag = AlarmScheduler.inspectScheduledAlarms(appContext).summaryLineAr
        val logs = prefs.loadAdhanLogs()
        _uiState.update {
            it.copy(
                diagnosticSummaryText = diag,
                adhanLogs = logs
            )
        }
    }

    fun onFirstLaunchRuntimePermissionsHandled() {
        val audit = PermissionHelper.auditPermissions(appContext)
        val shouldShowModal = !audit.allGranted && !_uiState.value.settings.firstLaunchPermissionsAsked
        if (!audit.allGranted) {
            PermissionHelper.sendMissingPermissionGuideNotifications(appContext)
        }
        updateSettings { it.copy(firstLaunchPermissionsAsked = true) }
        _uiState.update {
            it.copy(
                permissionAudit = audit,
                showPermissionsOnboardingDialog = shouldShowModal
            )
        }
    }

    fun shouldRequestInitialRuntimePermissions(): Boolean {
        return !_uiState.value.settings.firstLaunchPermissionsAsked
    }

    fun openPermissionsDialog() {
        refreshPermissionAudit()
        _uiState.update { it.copy(showPermissionsOnboardingDialog = true) }
    }

    fun dismissPermissionsDialog() {
        _uiState.update { it.copy(showPermissionsOnboardingDialog = false) }
    }

    fun sendPermissionGuideNotificationsNow() {
        val audit = PermissionHelper.auditPermissions(appContext)
        _uiState.update { it.copy(permissionAudit = audit) }
        if (!audit.notificationsGranted) {
            _uiState.update {
                it.copy(snackbarMessage = "يرجى تفعيل صلاحية الإشعارات أولاً لإرسال إشعارات الدليل")
            }
            return
        }
        if (audit.allGranted) {
            _uiState.update { it.copy(snackbarMessage = "جميع الصلاحيات الأساسية مفعلة بالفعل") }
        } else {
            PermissionHelper.sendMissingPermissionGuideNotifications(appContext)
            _uiState.update {
                it.copy(snackbarMessage = "تم إرسال إشعارات تفصيلية بشرح تفعيل الصلاحيات المتبقية")
            }
        }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun updateSettings(transform: (NusukSettingsSnapshot) -> NusukSettingsSnapshot) {
        val updated = prefs.update(transform)
        _uiState.update { it.copy(settings = updated) }
    }

    override fun onCleared() {
        rawSharedPrefs.unregisterOnSharedPreferenceChangeListener(logPrefListener)
        compassMonitor.stop()
        adhanPreviewPlayer.stop()
        mushafAudioPlayer.stop()
        super.onCleared()
    }
}

package com.example.viewmodel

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
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AdhkarCatalog
import com.example.data.NusukPreferences
import com.example.data.NusukSettingsSnapshot
import com.example.model.AdhkarCategory
import com.example.model.AppThemePreset
import com.example.model.CityPreset
import com.example.model.HijriDateInfo
import com.example.model.IslamicPatternStyle
import com.example.model.MushafEdition
import com.example.model.NusukCatalog
import com.example.model.NusukTab
import com.example.model.PermissionAuditState
import com.example.model.PrayerKey
import com.example.model.PrayerUiItem
import com.example.model.SurahIndexItem
import com.example.nativealarm.AdhanAlarmActivity
import com.example.nativealarm.AlarmScheduler
import com.example.nativealarm.FloatingBubbleService
import com.example.nativealarm.PermissionHelper
import com.example.network.IslamicRepository
import com.example.util.AdhanPreviewPlayer
import com.example.util.CompassSensorMonitor
import com.example.util.MushafAudioState
import com.example.util.MushafPageAudioPlayer
import com.example.util.PrayerTimeFormatter
import com.example.util.QiblaMath
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class NusukUiState(
    val currentTab: NusukTab = NusukTab.PRAYER,
    val settings: NusukSettingsSnapshot = NusukSettingsSnapshot(),
    val liveClockText: String = "",
    val prayerItems: List<PrayerUiItem> = emptyList(),
    val nextPrayerNameAr: String = "الفجر",
    val nextPrayerRemaining: String = "--:--:--",
    val hijriDate: HijriDateInfo = HijriDateInfo(),
    val gregorianDate: String = SimpleDateFormat("EEEE d MMMM yyyy", Locale("ar")).format(Date()),
    val isLoadingPrayers: Boolean = false,
    val prayerError: String? = null,
    val isPreviewingAdhan: Boolean = false,
    val surahList: List<SurahIndexItem> = NusukCatalog.defaultSurahList,
    val surahSearchQuery: String = "",
    val mushafAudioState: MushafAudioState = MushafAudioState(),
    val qiblaBearingDeg: Double = 109.0,
    val distanceToKaabaKm: Double = 2850.0,
    val compassAzimuthDeg: Float? = null,
    val hasCompassSensor: Boolean = false,
    val isQiblaAligned: Boolean = false,
    val isFetchingGps: Boolean = false,
    val gpsStatusMessage: String? = null,
    val selectedAdhkarCategory: AdhkarCategory = AdhkarCategory.MORNING,
    val adhkarRemainingMap: Map<String, Int> = emptyMap(),
    val permissionAudit: PermissionAuditState = PermissionAuditState(),
    val showPermissionsOnboardingDialog: Boolean = false,
    val snackbarMessage: String? = null
)

class NusukViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val prefs = NusukPreferences(appContext)
    private val adhanPreviewPlayer = AdhanPreviewPlayer(appContext)
    private val mushafAudioPlayer = MushafPageAudioPlayer()
    private val compassMonitor = CompassSensorMonitor(appContext)

    private var rawTimings: Map<PrayerKey, String> = emptyMap()

    private val _uiState = MutableStateFlow(NusukUiState())
    val uiState: StateFlow<NusukUiState> = _uiState.asStateFlow()

    init {
        PermissionHelper.ensureNotificationChannels(appContext)
        val initialSettings = prefs.load()
        val cached = prefs.loadCachedTimings()
        if (cached != null) {
            rawTimings = cached.timings
        }

        val initialAdhkarMap = buildMap {
            AdhkarCatalog.morningAdhkar.forEach { put(it.id, it.repeatCount) }
            AdhkarCatalog.eveningAdhkar.forEach { put(it.id, it.repeatCount) }
        }

        val qiblaDeg = QiblaMath.calculateQiblaBearing(initialSettings.latitude, initialSettings.longitude)
        val distanceKm = QiblaMath.calculateDistanceKm(initialSettings.latitude, initialSettings.longitude)
        val audit = PermissionHelper.auditPermissions(appContext)

        _uiState.value = NusukUiState(
            settings = initialSettings,
            hijriDate = if (cached != null) {
                HijriDateInfo(cached.hijriDay, cached.hijriMonth, cached.hijriYear, cached.weekdayAr)
            } else HijriDateInfo(),
            gregorianDate = cached?.gregorianDate?.takeIf { it.isNotBlank() }
                ?: SimpleDateFormat("EEEE d MMMM yyyy", Locale("ar")).format(Date()),
            qiblaBearingDeg = qiblaDeg,
            distanceToKaabaKm = distanceKm,
            hasCompassSensor = compassMonitor.hasCompassSensor,
            adhkarRemainingMap = initialAdhkarMap,
            permissionAudit = audit
        )

        observeAudioFlows()
        observeCompassFlow()
        startClockTicker()
        refreshPrayerTimes()
        loadSurahMetadata()
    }

    private fun observeAudioFlows() {
        viewModelScope.launch {
            adhanPreviewPlayer.isPlaying.collect { playing ->
                _uiState.update { it.copy(isPreviewingAdhan = playing) }
            }
        }
        viewModelScope.launch {
            mushafAudioPlayer.state.collect { audioState ->
                _uiState.update { it.copy(mushafAudioState = audioState) }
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
    }

    private fun startClockTicker() {
        viewModelScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                val settings = _uiState.value.settings
                val clockText = PrayerTimeFormatter.formatClock(now, settings.use24HourFormat)
                if (rawTimings.isNotEmpty()) {
                    val computed = PrayerTimeFormatter.computeSchedule(
                        rawTimings,
                        now,
                        settings.use24HourFormat
                    )
                    _uiState.update {
                        it.copy(
                            liveClockText = clockText,
                            prayerItems = computed.items,
                            nextPrayerNameAr = computed.nextPrayerNameAr,
                            nextPrayerRemaining = computed.nextPrayerRemaining
                        )
                    }
                } else {
                    _uiState.update { it.copy(liveClockText = clockText) }
                }
                delay(1000L)
            }
        }
    }

    fun setCompassActive(active: Boolean) {
        if (active) compassMonitor.start() else compassMonitor.stop()
    }

    fun selectTab(tab: NusukTab) {
        _uiState.update { it.copy(currentTab = tab) }
        setCompassActive(tab == NusukTab.QIBLA)
    }

    fun handleIncomingAdhkarIntent(categoryExtra: String?) {
        if (categoryExtra.isNullOrBlank()) return
        val category = if (categoryExtra == "evening") AdhkarCategory.EVENING else AdhkarCategory.MORNING
        _uiState.update {
            it.copy(
                currentTab = NusukTab.ADHKAR,
                selectedAdhkarCategory = category
            )
        }
    }

    fun refreshPrayerTimes() {
        val settings = _uiState.value.settings
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPrayers = true, prayerError = null) }
            runCatching {
                withContext(Dispatchers.IO) {
                    IslamicRepository.fetchPrayerTimes(
                        latitude = settings.latitude,
                        longitude = settings.longitude,
                        methodId = settings.methodId
                    )
                }
            }.onSuccess { result ->
                rawTimings = result.timings
                prefs.saveCachedTimings(
                    timings = result.timings,
                    hijriDay = result.hijriDate.day,
                    hijriMonth = result.hijriDate.monthAr,
                    hijriYear = result.hijriDate.year,
                    weekdayAr = result.hijriDate.weekdayAr,
                    gregorianDate = result.gregorianDate
                )
                AlarmScheduler.rescheduleAll(appContext, result.timings)
                val computed = PrayerTimeFormatter.computeSchedule(
                    result.timings,
                    System.currentTimeMillis(),
                    settings.use24HourFormat
                )
                _uiState.update {
                    it.copy(
                        isLoadingPrayers = false,
                        prayerError = null,
                        hijriDate = result.hijriDate,
                        gregorianDate = result.gregorianDate,
                        prayerItems = computed.items,
                        nextPrayerNameAr = computed.nextPrayerNameAr,
                        nextPrayerRemaining = computed.nextPrayerRemaining
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingPrayers = false,
                        prayerError = if (rawTimings.isNotEmpty()) {
                            "يتم عرض المواقيت المخزنة (تعذر التحديث عبر الإنترنت)"
                        } else {
                            err.localizedMessage ?: "تعذر الاتصال بخادم مواقيت الصلاة"
                        }
                    )
                }
            }
        }
    }

    private fun loadSurahMetadata() {
        viewModelScope.launch {
            val surahs = withContext(Dispatchers.IO) { IslamicRepository.fetchSurahs() }
            _uiState.update { it.copy(surahList = surahs) }
        }
    }

    fun selectCity(city: CityPreset) {
        updateSettings {
            it.copy(
                cityId = city.id,
                cityNameAr = city.nameAr,
                latitude = city.latitude,
                longitude = city.longitude,
                methodId = city.methodId,
                isGpsActive = false
            )
        }
        recomputeQibla(city.latitude, city.longitude)
        refreshPrayerTimes()
    }

    fun selectCalculationMethod(methodId: Int) {
        updateSettings { it.copy(methodId = methodId) }
        refreshPrayerTimes()
    }

    @SuppressLint("MissingPermission")
    fun requestGpsLocation() {
        val audit = PermissionHelper.auditPermissions(appContext)
        if (!audit.locationGranted) {
            _uiState.update {
                it.copy(
                    permissionAudit = audit,
                    gpsStatusMessage = "يرجى تفعيل صلاحية الموقع أولاً من الإعدادات أو عبر الحوار",
                    showPermissionsOnboardingDialog = true
                )
            }
            return
        }

        _uiState.update { it.copy(isFetchingGps = true, gpsStatusMessage = "جارٍ تحديد الموقع...") }
        val fusedClient = LocationServices.getFusedLocationProviderClient(appContext)
        val cts = CancellationTokenSource()
        fusedClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
            .addOnSuccessListener { location ->
                if (location != null) {
                    applyDetectedLocation(location)
                } else {
                    tryAndroidLocationManagerFallback()
                }
            }
            .addOnFailureListener {
                tryAndroidLocationManagerFallback()
            }
    }

    @SuppressLint("MissingPermission")
    private fun tryAndroidLocationManagerFallback() {
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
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
            _uiState.update {
                it.copy(
                    isFetchingGps = false,
                    gpsStatusMessage = "تعذر الحصول على إشارة GPS، يمكنك اختيار المدينة يدوياً"
                )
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

            updateSettings {
                it.copy(
                    cityId = "gps",
                    cityNameAr = resolvedCity,
                    latitude = location.latitude,
                    longitude = location.longitude,
                    isGpsActive = true
                )
            }
            recomputeQibla(location.latitude, location.longitude)
            _uiState.update {
                it.copy(
                    isFetchingGps = false,
                    gpsStatusMessage = "تم تحديث الموقع: $resolvedCity"
                )
            }
            refreshPrayerTimes()
        }
    }

    private fun recomputeQibla(lat: Double, lon: Double) {
        val qiblaDeg = QiblaMath.calculateQiblaBearing(lat, lon)
        val distKm = QiblaMath.calculateDistanceKm(lat, lon)
        _uiState.update {
            it.copy(
                qiblaBearingDeg = qiblaDeg,
                distanceToKaabaKm = distKm
            )
        }
    }

    fun toggle24HourFormat() {
        updateSettings { it.copy(use24HourFormat = !it.use24HourFormat) }
    }

    fun set24HourFormat(use24h: Boolean) {
        updateSettings { it.copy(use24HourFormat = use24h) }
    }

    fun selectMuezzin(muezzinId: String) {
        adhanPreviewPlayer.stop()
        updateSettings { it.copy(muezzinId = muezzinId) }
        AlarmScheduler.rescheduleAll(appContext, rawTimings)
    }

    fun toggleMuezzinPreview() {
        val muezzin = NusukCatalog.muezzins.firstOrNull { it.id == _uiState.value.settings.muezzinId }
            ?: NusukCatalog.muezzins.first()
        adhanPreviewPlayer.togglePreview(muezzin.audioUrl)
    }

    fun setAutoAdhanEnabled(enabled: Boolean) {
        updateSettings { it.copy(autoAdhanEnabled = enabled) }
        AlarmScheduler.rescheduleAll(appContext, rawTimings)
    }

    fun setAdhankrBubbleEnabled(enabled: Boolean) {
        updateSettings { it.copy(adhkarBubbleEnabled = enabled) }
        AlarmScheduler.rescheduleAll(appContext, rawTimings)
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
        ContextCompat.startForegroundService(appContext, intent)
        _uiState.update {
            it.copy(snackbarMessage = "تم إظهار فقاعة الأذكار فوق شاشة الهاتف — ستبقى حتى تضغط عليها")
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
    }

    fun selectMushafEdition(edition: MushafEdition) {
        updateSettings { it.copy(mushafEditionId = edition.id) }
    }

    fun selectQari(qariId: String) {
        updateSettings { it.copy(qariId = qariId) }
    }

    fun togglePageAudioPlayback() {
        if (_uiState.value.mushafAudioState.isPlaying) {
            mushafAudioPlayer.stop()
            return
        }
        val page = _uiState.value.settings.currentPage
        val qariId = _uiState.value.settings.qariId
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { IslamicRepository.fetchPageAyahs(page) }
            }.onSuccess { ayahs ->
                mushafAudioPlayer.playPage(ayahs, qariId)
            }.onFailure {
                _uiState.update {
                    it.copy(snackbarMessage = "تعذر تحميل آيات الصفحة — تحقق من اتصال الإنترنت")
                }
            }
        }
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
        val source = when (category) {
            AdhkarCategory.MORNING -> AdhkarCatalog.morningAdhkar
            AdhkarCategory.EVENING -> AdhkarCatalog.eveningAdhkar
            AdhkarCategory.TASBIH -> emptyList()
        }
        _uiState.update { state ->
            val mutable = state.adhkarRemainingMap.toMutableMap()
            source.forEach { mutable[it.id] = it.repeatCount }
            state.copy(adhkarRemainingMap = mutable)
        }
    }

    fun incrementTasbih() {
        updateSettings { it.copy(tasbihCount = it.tasbihCount + 1) }
    }

    fun resetTasbih() {
        updateSettings { it.copy(tasbihCount = 0) }
    }

    fun selectTasbihPhrase(phrase: String) {
        updateSettings { it.copy(tasbihPhrase = phrase, tasbihCount = 0) }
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
        _uiState.update { it.copy(permissionAudit = audit) }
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
        compassMonitor.stop()
        adhanPreviewPlayer.stop()
        mushafAudioPlayer.stop()
        super.onCleared()
    }
}

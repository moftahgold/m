package ly.zadalmuslim.app.viewmodel

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.data.NusukSettingsSnapshot
import ly.zadalmuslim.app.model.AdhkarCategory
import ly.zadalmuslim.app.model.AppThemePreset
import ly.zadalmuslim.app.model.CityPreset
import ly.zadalmuslim.app.model.IslamicPatternStyle
import ly.zadalmuslim.app.model.MushafEdition
import ly.zadalmuslim.app.model.NusukTab
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.nativealarm.FloatingBubbleService
import ly.zadalmuslim.app.nativealarm.PermissionHelper
import ly.zadalmuslim.app.util.QiblaMath
import java.util.Calendar

/**
 * Slim coordinating ViewModel delegating domain logic to focused feature ViewModels:
 * [PrayerViewModel], [QuranViewModel], [SettingsViewModel],
 * [QiblaViewModel], [MosquesViewModel], and [TasbihViewModel].
 */
class NusukViewModel @JvmOverloads constructor(
    application: Application,
    internal val prefs: NusukPreferences = NusukPreferences(application.applicationContext)
) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val _uiState = MutableStateFlow(NusukUiState())
    val uiState: StateFlow<NusukUiState> = _uiState.asStateFlow()

    private val updateSettings: ((NusukSettingsSnapshot) -> NusukSettingsSnapshot) -> Unit = { transform ->
        val updated = prefs.update(transform)
        _uiState.update { it.copy(settings = updated) }
    }

    val tasbihVm = TasbihViewModel(appContext, prefs, _uiState, updateSettings)
    val qiblaVm = QiblaViewModel(appContext, viewModelScope, _uiState)
    val prayerVm = PrayerViewModel(appContext, prefs, viewModelScope, _uiState, updateSettings)
    val quranVm = QuranViewModel(appContext, prefs, viewModelScope, _uiState, updateSettings)
    val settingsVm = SettingsViewModel(
        appContext = appContext,
        scope = viewModelScope,
        uiState = _uiState,
        updateSettings = updateSettings,
        onRescheduleAlarms = { prayerVm.rescheduleAlarms() },
        onRefreshDiagnostics = { prayerVm.updateAlarmDiagnostics() }
    )
    val mosquesVm = MosquesViewModel(
        appContext = appContext,
        prefs = prefs,
        scope = viewModelScope,
        uiState = _uiState,
        updateSettings = updateSettings,
        onLocationChanged = { lat, lon, tz, resetDateUi ->
            qiblaVm.recomputeQibla(lat, lon)
            prayerVm.onLocationUpdated(lat, lon, tz, resetDateUi)
        }
    )

    init {
        PermissionHelper.ensureNotificationChannels(appContext)
        val initialSettings = prefs.load()
        val initialTz = initialSettings.resolvedTimeZone()
        val nowMillis = System.currentTimeMillis()
        val (initialHijri, initialGregorian) = prayerVm.loadInitialData(initialSettings, initialTz, nowMillis)
        val cached = prefs.loadCachedTimings(nowMillis = nowMillis, timeZone = initialTz)
            ?.takeIf { it.matches(initialSettings, initialTz.id) }

        _uiState.value = NusukUiState(
            settings = initialSettings,
            hijriDate = initialHijri,
            gregorianDate = initialGregorian,
            isFridayToday = Calendar.getInstance(initialTz).apply { timeInMillis = nowMillis }
                .get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY,
            lastTimingsUpdatedMillis = cached?.lastUpdatedMillis ?: 0L,
            qiblaBearingDeg = QiblaMath.calculateQiblaBearing(initialSettings.latitude, initialSettings.longitude),
            distanceToKaabaKm = QiblaMath.calculateDistanceKm(initialSettings.latitude, initialSettings.longitude),
            hasCompassSensor = qiblaVm.hasCompassSensor,
            magneticDeclinationDeg = QiblaMath.calculateMagneticDeclinationDeg(
                initialSettings.latitude,
                initialSettings.longitude
            ),
            adhkarRemainingMap = tasbihVm.initialAdhkarRemainingMap(),
            permissionAudit = PermissionHelper.auditPermissions(appContext)
        )

        qiblaVm.initialize(initialSettings.latitude, initialSettings.longitude)
        settingsVm.initialize()
        mosquesVm.initialize()
        prayerVm.startObserversAndTicker()
        quranVm.initialize()
    }

    // Navigation & intent handlers
    fun selectTab(tab: NusukTab) {
        if (tab == NusukTab.ADHKAR) clearPendingBubbleAndNotifications()
        _uiState.update {
            it.copy(
                currentTab = tab,
                showTasbihStandalone = false,
                isMushafFullscreen = if (tab != NusukTab.MUSHAF) false else it.isMushafFullscreen
            )
        }
        qiblaVm.setCompassActive(tab == NusukTab.QIBLA)
    }

    fun openTasbihScreen() {
        _uiState.update { it.copy(showTasbihStandalone = true, isMushafFullscreen = false) }
        qiblaVm.setCompassActive(false)
    }

    fun closeTasbihScreen() {
        _uiState.update { it.copy(showTasbihStandalone = false) }
        qiblaVm.setCompassActive(_uiState.value.currentTab == NusukTab.QIBLA)
    }

    fun setMushafFullscreen(enabled: Boolean) = _uiState.update { it.copy(isMushafFullscreen = enabled) }
    fun toggleMushafFullscreen() = _uiState.update { it.copy(isMushafFullscreen = !it.isMushafFullscreen) }

    fun handleIncomingAdhkarIntent(categoryExtra: String?) {
        if (categoryExtra.isNullOrBlank()) return
        clearPendingBubbleAndNotifications()
        val category = if (categoryExtra == "evening") AdhkarCategory.EVENING else AdhkarCategory.MORNING
        _uiState.update { it.copy(currentTab = NusukTab.ADHKAR, selectedAdhkarCategory = category) }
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
        quranVm.goToMushafPage(pageExtra)
        selectTab(NusukTab.MUSHAF)
    }

    fun openSurahAlKahf() {
        quranVm.goToMushafPage(293)
        selectTab(NusukTab.MUSHAF)
    }

    fun clearSnackbar() = _uiState.update { it.copy(snackbarMessage = null) }

    // Delegations: Prayer
    fun refreshPrayerTimes() = prayerVm.refreshPrayerTimes()
    fun selectCalculationMethod(methodId: Int) = prayerVm.selectCalculationMethod(methodId)
    fun setAsrSchool(asrSchool: Int) = prayerVm.setAsrSchool(asrSchool)
    fun setHijriOffsetDays(offsetDays: Int) = prayerVm.setHijriOffsetDays(offsetDays)
    fun setAutoAdhanEnabled(enabled: Boolean) = prayerVm.setAutoAdhanEnabled(enabled)
    fun setPrayerAdhanEnabled(key: PrayerKey, enabled: Boolean) = prayerVm.setPrayerAdhanEnabled(key, enabled)
    fun setPrayerPreReminderMinutes(minutes: Int) = prayerVm.setPrayerPreReminderMinutes(minutes)
    fun adjustPrayerTimeOffset(key: PrayerKey, deltaMinutes: Int) = prayerVm.adjustPrayerTimeOffset(key, deltaMinutes)
    fun setPrayerTimeOffset(key: PrayerKey, minutes: Int) = prayerVm.setPrayerTimeOffset(key, minutes)
    fun resetAllPrayerOffsets() = prayerVm.resetAllPrayerOffsets()
    fun setFridayKahfReminderEnabled(enabled: Boolean) = prayerVm.setFridayKahfReminderEnabled(enabled)
    fun togglePrayerCompletedToday(key: PrayerKey) = prayerVm.togglePrayerCompletedToday(key)
    fun setAdhankrBubbleEnabled(enabled: Boolean) = prayerVm.setAdhkarBubbleEnabled(enabled)
    fun scheduleRealSystemAdhanTest5s() = prayerVm.scheduleRealSystemAdhanTest5s()
    fun scheduleTestAllAdhans() = prayerVm.scheduleTestAllAdhans(enableRebootRestore = false)
    fun scheduleTestAllAdhansWithRebootRestore() = prayerVm.scheduleTestAllAdhans(enableRebootRestore = true)
    fun refreshAdhanLogs() = prayerVm.updateAlarmDiagnostics()
    fun clearAdhanLogs() = prayerVm.clearAdhanLogs()
    fun scheduleRealSystemBubbleTest5s(category: String = "morning") = prayerVm.scheduleRealSystemBubbleTest5s(category)
    fun triggerFloatingBubbleTest(category: String) = prayerVm.triggerFloatingBubbleTest(category)

    // Delegations: Qibla
    fun setCompassActive(active: Boolean) = qiblaVm.setCompassActive(active)

    // Delegations: Location & Mosques
    fun selectCity(city: CityPreset) = mosquesVm.selectCity(city)
    fun onLocationPermissionResult(granted: Boolean) = mosquesVm.onLocationPermissionResult(granted)
    fun requestGpsLocation() = mosquesVm.requestGpsLocation()
    fun clearSavedLocation() = mosquesVm.clearSavedLocation()
    fun useSavedLocationForQibla() = mosquesVm.useSavedLocationForQibla()
    fun setMosqueSearchRadius(radiusMeters: Int) = mosquesVm.setMosqueSearchRadius(radiusMeters)
    fun searchNearbyMosques(forceRefresh: Boolean = false) = mosquesVm.searchNearbyMosques(forceRefresh)
    fun updateLocationSearchQuery(query: String) = mosquesVm.updateLocationSearchQuery(query)
    fun selectCustomLocation(nameAr: String, latitude: Double, longitude: Double) =
        mosquesVm.selectCustomLocation(nameAr, latitude, longitude)

    // Delegations: Settings & Audio
    fun toggle24HourFormat() = settingsVm.toggle24HourFormat()
    fun set24HourFormat(use24h: Boolean) = settingsVm.set24HourFormat(use24h)
    fun selectMuezzin(muezzinId: String) = settingsVm.selectMuezzin(muezzinId)
    fun toggleMuezzinPreview(muezzinId: String? = null) = settingsVm.toggleMuezzinPreview(muezzinId)
    fun stopMuezzinPreview() = settingsVm.stopMuezzinPreview()
    fun launchFullScreenAdhanPreview() = settingsVm.launchFullScreenAdhanPreview()
    fun setDownloadOnWifiOnly(wifiOnly: Boolean) = settingsVm.setDownloadOnWifiOnly(wifiOnly)
    fun downloadMuezzin(muezzinId: String) = settingsVm.downloadMuezzin(muezzinId)
    fun pauseMuezzinDownload(muezzinId: String) = settingsVm.pauseMuezzinDownload(muezzinId)
    fun cancelMuezzinDownload(muezzinId: String) = settingsVm.cancelMuezzinDownload(muezzinId)
    fun retryMuezzinDownload(muezzinId: String) = settingsVm.retryMuezzinDownload(muezzinId)
    fun deleteMuezzinAudio(muezzinId: String) = settingsVm.deleteMuezzinAudio(muezzinId)
    fun deleteAllMuezzinAudio() = settingsVm.deleteAllMuezzinAudio()
    fun selectThemePreset(preset: AppThemePreset) = settingsVm.selectThemePreset(preset)
    fun selectPatternStyle(style: IslamicPatternStyle) = settingsVm.selectPatternStyle(style)
    fun setDarkMode(dark: Boolean) = settingsVm.setDarkMode(dark)
    fun refreshPermissionAudit() = settingsVm.refreshPermissionAudit()
    fun onFirstLaunchRuntimePermissionsHandled() = settingsVm.onFirstLaunchRuntimePermissionsHandled()
    fun shouldRequestInitialRuntimePermissions(): Boolean = settingsVm.shouldRequestInitialRuntimePermissions()
    fun openPermissionsDialog() = settingsVm.openPermissionsDialog()
    fun dismissPermissionsDialog() = settingsVm.dismissPermissionsDialog()
    fun sendPermissionGuideNotificationsNow() = settingsVm.sendPermissionGuideNotificationsNow()

    // Delegations: Quran
    fun goToMushafPage(page: Int) = quranVm.goToMushafPage(page)
    fun saveBookmarkCurrentPage() = quranVm.saveBookmarkCurrentPage()
    fun goToBookmarkedPage() = quranVm.goToBookmarkedPage()
    fun updateSurahSearch(query: String) = quranVm.updateSurahSearch(query)
    fun openSurahInReader(surahNumber: Int, targetAyah: Int = 1) = quranVm.openSurahInReader(surahNumber, targetAyah)
    fun saveReaderProgress(surahNumber: Int, ayahNumber: Int, page: Int, scrollIndex: Int = 0, scrollOffset: Int = 0) =
        quranVm.saveReaderProgress(surahNumber, ayahNumber, page, scrollIndex, scrollOffset)
    fun toggleAyahBookmark(surahNumber: Int, surahNameAr: String, ayahNumber: Int, page: Int) =
        quranVm.toggleAyahBookmark(surahNumber, surahNameAr, ayahNumber, page)
    fun removeBookmarkById(id: Long) = quranVm.removeBookmarkById(id)
    fun setQuranFontSize(sizeSp: Int) = quranVm.setQuranFontSize(sizeSp)
    fun setQuranFontFamily(familyId: String) = quranVm.setQuranFontFamily(familyId)
    fun setShowMushafStorage(show: Boolean) = quranVm.setShowMushafStorage(show)
    fun refreshMushafStorageInfo() = quranVm.refreshMushafStorageInfo()
    fun toggleSurahRecitation(surahNumber: Int, surahNameAr: String) = quranVm.toggleSurahRecitation(surahNumber, surahNameAr)
    fun downloadSurahRecitation(surahNumber: Int) = quranVm.downloadSurahRecitation(surahNumber)
    fun pauseSurahRecitationDownload(surahNumber: Int) = quranVm.pauseSurahRecitationDownload(surahNumber)
    fun cancelSurahRecitationDownload(surahNumber: Int) = quranVm.cancelSurahRecitationDownload(surahNumber)
    fun deleteSurahRecitation(qariId: String, surahNumber: Int) = quranVm.deleteSurahRecitation(qariId, surahNumber)
    fun deleteAllSurahRecitations() = quranVm.deleteAllSurahRecitations()
    fun selectMushafEdition(edition: MushafEdition) = quranVm.selectMushafEdition(edition)
    fun selectQari(qariId: String) = quranVm.selectQari(qariId)
    fun togglePageAudioPlayback() = quranVm.togglePageAudioPlayback()
    fun setKhatmahTargetDays(days: Int) = quranVm.setKhatmahTargetDays(days)
    fun markCurrentMushafPageRead() = quranVm.markCurrentMushafPageRead()
    fun resetKhatmahProgress() = quranVm.resetKhatmahProgress()

    // Delegations: Adhkar & Tasbih
    fun selectAdhkarCategory(category: AdhkarCategory) = tasbihVm.selectAdhkarCategory(category)
    fun decrementDhikr(id: String) = tasbihVm.decrementDhikr(id)
    fun resetAdhkarCategory(category: AdhkarCategory) = tasbihVm.resetAdhkarCategory(category)
    fun incrementTasbih() = tasbihVm.incrementTasbih()
    fun decrementTasbih() = tasbihVm.decrementTasbih()
    fun resetTasbih() = tasbihVm.resetTasbih()
    fun resetTasbihTotal() = tasbihVm.resetTasbihTotal()
    fun setTasbihTarget(target: Int) = tasbihVm.setTasbihTarget(target)
    fun setTasbihVibrateOnTap(enabled: Boolean) = tasbihVm.setTasbihVibrateOnTap(enabled)
    fun setTasbihVibrateOnTarget(enabled: Boolean) = tasbihVm.setTasbihVibrateOnTarget(enabled)
    fun selectTasbihPhrase(phrase: String) = tasbihVm.selectTasbihPhrase(phrase)

    override fun onCleared() {
        qiblaVm.release()
        settingsVm.release()
        quranVm.release()
        super.onCleared()
    }
}

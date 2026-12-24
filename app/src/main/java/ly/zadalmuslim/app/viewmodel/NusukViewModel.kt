package ly.zadalmuslim.app.viewmodel

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.data.SettingsRepository
import ly.zadalmuslim.app.model.AdhkarCategory
import ly.zadalmuslim.app.model.AppThemePreset
import ly.zadalmuslim.app.model.CityPreset
import ly.zadalmuslim.app.model.IslamicPatternStyle
import ly.zadalmuslim.app.model.MushafEdition
import ly.zadalmuslim.app.model.NusukTab
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.nativealarm.FloatingBubbleService
import ly.zadalmuslim.app.nativealarm.PermissionHelper

data class NavigationUiState(
    val currentTab: NusukTab = NusukTab.PRAYER,
    val isMushafFullscreen: Boolean = false,
    val showTasbihStandalone: Boolean = false,
    val pendingAdhkarCategory: AdhkarCategory? = null,
    val snackbarMessage: String? = null
)

/**
 * Slim top-level navigation and intent-handling [AndroidViewModel].
 *
 * In production ([MainActivity]), [createDelegates] is `false` and the 6 real feature
 * [ViewModel]s ([PrayerViewModel], [QuranViewModel], [SettingsViewModel], [QiblaViewModel],
 * [MosquesViewModel], [TasbihViewModel]) are owned directly by the Activity's [ViewModelStore]
 * via [ly.zadalmuslim.app.di.AppContainer] factories.
 *
 * When constructed directly in unit tests (`NusukViewModel(application)`), [createDelegates]
 * defaults to `true`, wiring the 6 real feature [ViewModel]s inside an internal [ViewModelStore]
 * so existing integration tests continue to exercise the real ViewModels and [SettingsRepository]
 * without duplicating [NusukPreferences].
 */
class NusukViewModel @JvmOverloads constructor(
    application: Application,
    internal val prefs: NusukPreferences = NusukPreferences(application.applicationContext),
    val settingsRepository: SettingsRepository = SettingsRepository(prefs),
    private val createDelegates: Boolean = true
) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val childStore = if (createDelegates) ViewModelStore() else null

    private val _navState = MutableStateFlow(NavigationUiState())
    val navState: StateFlow<NavigationUiState> = _navState.asStateFlow()

    private val _uiState = MutableStateFlow(
        NusukUiState(settings = settingsRepository.current)
    )
    val uiState: StateFlow<NusukUiState> = _uiState.asStateFlow()

    private val tasbihVmDelegate: TasbihViewModel?
    private val qiblaVmDelegate: QiblaViewModel?
    private val prayerVmDelegate: PrayerViewModel?
    private val quranVmDelegate: QuranViewModel?
    private val settingsVmDelegate: SettingsViewModel?
    private val mosquesVmDelegate: MosquesViewModel?

    init {
        PermissionHelper.ensureNotificationChannels(appContext)
        if (childStore != null) {
            tasbihVmDelegate = createChild(childStore, TasbihViewModel::class.java) {
                TasbihViewModel(appContext, settingsRepository)
            }
            qiblaVmDelegate = createChild(childStore, QiblaViewModel::class.java) {
                QiblaViewModel(appContext, settingsRepository)
            }
            prayerVmDelegate = createChild(childStore, PrayerViewModel::class.java) {
                PrayerViewModel(appContext, settingsRepository)
            }
            quranVmDelegate = createChild(childStore, QuranViewModel::class.java) {
                QuranViewModel(appContext, settingsRepository)
            }
            settingsVmDelegate = createChild(childStore, SettingsViewModel::class.java) {
                SettingsViewModel(appContext, settingsRepository)
            }
            mosquesVmDelegate = createChild(childStore, MosquesViewModel::class.java) {
                MosquesViewModel(appContext, settingsRepository)
            }
            syncCombinedState()
            observeCombinedState()
        } else {
            tasbihVmDelegate = null
            qiblaVmDelegate = null
            prayerVmDelegate = null
            quranVmDelegate = null
            settingsVmDelegate = null
            mosquesVmDelegate = null
            viewModelScope.launch {
                settingsRepository.settings.collect { snapshot ->
                    _uiState.update { it.copy(settings = snapshot) }
                }
            }
        }
    }

    private fun <VM : ViewModel> createChild(
        store: ViewModelStore,
        modelClass: Class<VM>,
        creator: () -> VM
    ): VM {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = creator() as T
        }
        return ViewModelProvider(store, factory)[modelClass]
    }

    private fun observeCombinedState() {
        val pVm = prayerVmDelegate ?: return
        val qVm = quranVmDelegate ?: return
        val sVm = settingsVmDelegate ?: return
        val qiVm = qiblaVmDelegate ?: return
        val mVm = mosquesVmDelegate ?: return
        val tVm = tasbihVmDelegate ?: return

        viewModelScope.launch {
            combine(
                combine(_navState, settingsRepository.settings, pVm.uiState, qVm.uiState) { nav, settings, prayer, quran ->
                    PartialA(nav, settings, prayer, quran)
                },
                combine(sVm.uiState, qiVm.uiState, mVm.uiState, tVm.uiState) { settingsUi, qibla, mosques, tasbih ->
                    PartialB(settingsUi, qibla, mosques, tasbih)
                }
            ) { a, b ->
                if (b.mosques.permissionRequestTrigger > lastPermissionTrigger) {
                    lastPermissionTrigger = b.mosques.permissionRequestTrigger
                    sVm.openPermissionsDialog()
                }
                NusukUiState.combine(
                    currentTab = a.nav.currentTab,
                    isMushafFullscreen = a.nav.isMushafFullscreen,
                    showTasbihStandalone = a.nav.showTasbihStandalone,
                    settings = a.settings,
                    prayer = a.prayer,
                    quran = a.quran,
                    settingsUi = sVm.uiState.value,
                    qibla = b.qibla,
                    mosques = b.mosques,
                    tasbih = b.tasbih,
                    snackbarMessage = a.nav.snackbarMessage
                )
            }.collect { combined ->
                _uiState.value = combined
            }
        }
    }

    private var lastPermissionTrigger: Int = 0

    private fun checkPermissionTriggerAndSync() {
        val mVm = mosquesVmDelegate
        val sVm = settingsVmDelegate
        if (mVm != null && sVm != null) {
            val trigger = mVm.uiState.value.permissionRequestTrigger
            if (trigger > lastPermissionTrigger) {
                lastPermissionTrigger = trigger
                sVm.openPermissionsDialog()
            }
        }
        syncCombinedState()
    }

    private fun syncCombinedState() {
        val pVm = prayerVmDelegate ?: return
        val qVm = quranVmDelegate ?: return
        val sVm = settingsVmDelegate ?: return
        val qiVm = qiblaVmDelegate ?: return
        val mVm = mosquesVmDelegate ?: return
        val tVm = tasbihVmDelegate ?: return
        val nav = _navState.value
        _uiState.value = NusukUiState.combine(
            currentTab = nav.currentTab,
            isMushafFullscreen = nav.isMushafFullscreen,
            showTasbihStandalone = nav.showTasbihStandalone,
            settings = settingsRepository.current,
            prayer = pVm.uiState.value,
            quran = qVm.uiState.value,
            settingsUi = sVm.uiState.value,
            qibla = qiVm.uiState.value,
            mosques = mVm.uiState.value,
            tasbih = tVm.uiState.value,
            snackbarMessage = nav.snackbarMessage
        )
    }

    private data class PartialA(
        val nav: NavigationUiState,
        val settings: ly.zadalmuslim.app.data.NusukSettingsSnapshot,
        val prayer: PrayerUiState,
        val quran: QuranUiState
    )

    private data class PartialB(
        val settingsUi: SettingsUiState,
        val qibla: QiblaUiState,
        val mosques: MosquesUiState,
        val tasbih: TasbihUiState
    )

    // Navigation & intent handlers
    fun selectTab(tab: NusukTab) {
        if (tab == NusukTab.ADHKAR) clearPendingBubbleAndNotifications()
        _navState.update {
            it.copy(
                currentTab = tab,
                showTasbihStandalone = false,
                isMushafFullscreen = if (tab != NusukTab.MUSHAF) false else it.isMushafFullscreen
            )
        }
        qiblaVmDelegate?.setCompassActive(tab == NusukTab.QIBLA)
        syncCombinedState()
    }

    fun openTasbihScreen() {
        _navState.update { it.copy(showTasbihStandalone = true, isMushafFullscreen = false) }
        qiblaVmDelegate?.setCompassActive(false)
        syncCombinedState()
    }

    fun closeTasbihScreen() {
        _navState.update { it.copy(showTasbihStandalone = false) }
        qiblaVmDelegate?.setCompassActive(_navState.value.currentTab == NusukTab.QIBLA)
        syncCombinedState()
    }

    fun setMushafFullscreen(enabled: Boolean) {
        _navState.update { it.copy(isMushafFullscreen = enabled) }
        syncCombinedState()
    }

    fun toggleMushafFullscreen() {
        _navState.update { it.copy(isMushafFullscreen = !it.isMushafFullscreen) }
        syncCombinedState()
    }

    fun handleIncomingAdhkarIntent(categoryExtra: String?): AdhkarCategory? {
        if (categoryExtra.isNullOrBlank()) return null
        clearPendingBubbleAndNotifications()
        val category = if (categoryExtra == "evening") AdhkarCategory.EVENING else AdhkarCategory.MORNING
        _navState.update { it.copy(currentTab = NusukTab.ADHKAR, pendingAdhkarCategory = category) }
        tasbihVmDelegate?.selectAdhkarCategory(category)
        syncCombinedState()
        return category
    }

    fun consumePendingAdhkarCategory() {
        _navState.update { it.copy(pendingAdhkarCategory = null) }
    }

    fun restorePendingAdhkarBubbleIfNeeded() {
        if (_navState.value.currentTab == NusukTab.ADHKAR) return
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

    fun handleIncomingMushafIntent(pageExtra: Int): Boolean {
        if (pageExtra !in 1..604) return false
        quranVmDelegate?.goToMushafPage(pageExtra)
        selectTab(NusukTab.MUSHAF)
        return true
    }

    fun openSurahAlKahf() {
        quranVmDelegate?.goToMushafPage(293)
        selectTab(NusukTab.MUSHAF)
    }

    fun clearSnackbar() {
        _navState.update { it.copy(snackbarMessage = null) }
        prayerVmDelegate?.clearSnackbar()
        quranVmDelegate?.clearSnackbar()
        settingsVmDelegate?.clearSnackbar()
        mosquesVmDelegate?.clearSnackbar()
        tasbihVmDelegate?.clearSnackbar()
        syncCombinedState()
    }

    // Compatibility delegations used by standalone integration tests (no-op when createDelegates = false)
    fun refreshPrayerTimes() = prayerVmDelegate?.refreshPrayerTimes()
    fun selectCalculationMethod(methodId: Int) = prayerVmDelegate?.selectCalculationMethod(methodId)
    fun setAsrSchool(asrSchool: Int) = prayerVmDelegate?.setAsrSchool(asrSchool)
    fun setHijriOffsetDays(offsetDays: Int) = prayerVmDelegate?.setHijriOffsetDays(offsetDays)
    fun setAutoAdhanEnabled(enabled: Boolean) = prayerVmDelegate?.setAutoAdhanEnabled(enabled)
    fun setPrayerAdhanEnabled(key: PrayerKey, enabled: Boolean) = prayerVmDelegate?.setPrayerAdhanEnabled(key, enabled)
    fun setPrayerPreReminderMinutes(minutes: Int) = prayerVmDelegate?.setPrayerPreReminderMinutes(minutes)
    fun adjustPrayerTimeOffset(key: PrayerKey, deltaMinutes: Int) = prayerVmDelegate?.adjustPrayerTimeOffset(key, deltaMinutes)
    fun setPrayerTimeOffset(key: PrayerKey, minutes: Int) = prayerVmDelegate?.setPrayerTimeOffset(key, minutes)
    fun resetAllPrayerOffsets() = prayerVmDelegate?.resetAllPrayerOffsets()
    fun setFridayKahfReminderEnabled(enabled: Boolean) = prayerVmDelegate?.setFridayKahfReminderEnabled(enabled)
    fun togglePrayerCompletedToday(key: PrayerKey) = prayerVmDelegate?.togglePrayerCompletedToday(key)
    fun setAdhankrBubbleEnabled(enabled: Boolean) = prayerVmDelegate?.setAdhkarBubbleEnabled(enabled)
    fun scheduleRealSystemAdhanTest5s() = prayerVmDelegate?.scheduleRealSystemAdhanTest5s()
    fun scheduleTestAllAdhans() = prayerVmDelegate?.scheduleTestAllAdhans(enableRebootRestore = false)
    fun scheduleTestAllAdhansWithRebootRestore() = prayerVmDelegate?.scheduleTestAllAdhans(enableRebootRestore = true)
    fun refreshAdhanLogs() = prayerVmDelegate?.updateAlarmDiagnostics()
    fun clearAdhanLogs() = prayerVmDelegate?.clearAdhanLogs()
    fun scheduleRealSystemBubbleTest5s(category: String = "morning") = prayerVmDelegate?.scheduleRealSystemBubbleTest5s(category)
    fun triggerFloatingBubbleTest(category: String) = prayerVmDelegate?.triggerFloatingBubbleTest(category)

    fun setCompassActive(active: Boolean) = qiblaVmDelegate?.setCompassActive(active)

    fun selectCity(city: CityPreset) {
        mosquesVmDelegate?.selectCity(city)
        syncCombinedState()
    }
    fun onLocationPermissionResult(granted: Boolean, shouldShowRationale: Boolean = true) {
        mosquesVmDelegate?.onLocationPermissionResult(granted, shouldShowRationale)
        checkPermissionTriggerAndSync()
    }
    fun onLocationSettingsResolutionResult(approved: Boolean) {
        mosquesVmDelegate?.onLocationSettingsResolutionResult(approved)
        syncCombinedState()
    }
    fun requestGpsLocation() {
        mosquesVmDelegate?.requestGpsLocation()
        checkPermissionTriggerAndSync()
    }
    fun clearSavedLocation() {
        mosquesVmDelegate?.clearSavedLocation()
        syncCombinedState()
    }
    fun useSavedLocationForQibla() {
        mosquesVmDelegate?.useSavedLocationForQibla()
        syncCombinedState()
    }
    fun updateLocationSearchQuery(query: String) {
        mosquesVmDelegate?.updateLocationSearchQuery(query)
        syncCombinedState()
    }
    fun selectCustomLocation(nameAr: String, latitude: Double, longitude: Double) {
        mosquesVmDelegate?.selectCustomLocation(nameAr, latitude, longitude)
        syncCombinedState()
    }

    fun toggle24HourFormat() = settingsVmDelegate?.toggle24HourFormat()
    fun set24HourFormat(use24h: Boolean) = settingsVmDelegate?.set24HourFormat(use24h)
    fun selectMuezzin(muezzinId: String) = settingsVmDelegate?.selectMuezzin(muezzinId)
    fun tapMuezzinForPreview(muezzinId: String) = settingsVmDelegate?.tapMuezzinForPreview(muezzinId)
    fun requestConfirmMuezzin(muezzinId: String) = settingsVmDelegate?.requestConfirmMuezzin(muezzinId)
    fun confirmPendingMuezzinDownload() = settingsVmDelegate?.confirmPendingMuezzinDownload()
    fun dismissPendingMuezzinDownload() = settingsVmDelegate?.dismissPendingMuezzinDownload()
    fun toggleMuezzinPreview(muezzinId: String? = null) = settingsVmDelegate?.toggleMuezzinPreview(muezzinId)
    fun stopMuezzinPreview() = settingsVmDelegate?.stopMuezzinPreview()
    fun launchFullScreenAdhanPreview() =
        settingsVmDelegate?.launchFullScreenAdhanPreview(prayerVmDelegate?.uiState?.value?.nextPrayerNameAr ?: "الفجر")
    fun setDownloadOnWifiOnly(wifiOnly: Boolean) = settingsVmDelegate?.setDownloadOnWifiOnly(wifiOnly)
    fun downloadMuezzin(muezzinId: String) = settingsVmDelegate?.downloadMuezzin(muezzinId)
    fun pauseMuezzinDownload(muezzinId: String) = settingsVmDelegate?.pauseMuezzinDownload(muezzinId)
    fun cancelMuezzinDownload(muezzinId: String) = settingsVmDelegate?.cancelMuezzinDownload(muezzinId)
    fun retryMuezzinDownload(muezzinId: String) = settingsVmDelegate?.retryMuezzinDownload(muezzinId)
    fun deleteMuezzinAudio(muezzinId: String) = settingsVmDelegate?.deleteMuezzinAudio(muezzinId)
    fun deleteAllMuezzinAudio() = settingsVmDelegate?.deleteAllMuezzinAudio()
    fun selectThemePreset(preset: AppThemePreset) = settingsVmDelegate?.selectThemePreset(preset)
    fun selectPatternStyle(style: IslamicPatternStyle) = settingsVmDelegate?.selectPatternStyle(style)
    fun setDarkMode(dark: Boolean) = settingsVmDelegate?.setDarkMode(dark)
    fun refreshPermissionAudit() {
        settingsVmDelegate?.refreshPermissionAudit()
        prayerVmDelegate?.updateAlarmDiagnostics()
        syncCombinedState()
    }
    fun onFirstLaunchRuntimePermissionsHandled() = settingsVmDelegate?.onFirstLaunchRuntimePermissionsHandled()
    fun shouldRequestInitialRuntimePermissions(): Boolean = settingsVmDelegate?.shouldRequestInitialRuntimePermissions() ?: false
    fun openPermissionsDialog() = settingsVmDelegate?.openPermissionsDialog()
    fun dismissPermissionsDialog() = settingsVmDelegate?.dismissPermissionsDialog()
    fun sendPermissionGuideNotificationsNow() = settingsVmDelegate?.sendPermissionGuideNotificationsNow()

    fun goToMushafPage(page: Int) = quranVmDelegate?.goToMushafPage(page)
    fun saveBookmarkCurrentPage() = quranVmDelegate?.saveBookmarkCurrentPage()
    fun goToBookmarkedPage() = quranVmDelegate?.goToBookmarkedPage()
    fun updateSurahSearch(query: String) = quranVmDelegate?.updateSurahSearch(query)
    fun openSurahInReader(surahNumber: Int, targetAyah: Int = 1) = quranVmDelegate?.openSurahInReader(surahNumber, targetAyah)
    fun saveReaderProgress(surahNumber: Int, ayahNumber: Int, page: Int, scrollIndex: Int = 0, scrollOffset: Int = 0) =
        quranVmDelegate?.saveReaderProgress(surahNumber, ayahNumber, page, scrollIndex, scrollOffset)
    fun toggleAyahBookmark(surahNumber: Int, surahNameAr: String, ayahNumber: Int, page: Int) =
        quranVmDelegate?.toggleAyahBookmark(surahNumber, surahNameAr, ayahNumber, page)
    fun removeBookmarkById(id: Long) = quranVmDelegate?.removeBookmarkById(id)
    fun setQuranFontSize(sizeSp: Int) = quranVmDelegate?.setQuranFontSize(sizeSp)
    fun setQuranFontFamily(familyId: String) = quranVmDelegate?.setQuranFontFamily(familyId)
    fun setShowMushafStorage(show: Boolean) = quranVmDelegate?.setShowMushafStorage(show)
    fun refreshMushafStorageInfo() = quranVmDelegate?.refreshMushafStorageInfo()
    fun toggleSurahRecitation(surahNumber: Int, surahNameAr: String) = quranVmDelegate?.toggleSurahRecitation(surahNumber, surahNameAr)
    fun downloadSurahRecitation(surahNumber: Int) = quranVmDelegate?.downloadSurahRecitation(surahNumber)
    fun pauseSurahRecitationDownload(surahNumber: Int) = quranVmDelegate?.pauseSurahRecitationDownload(surahNumber)
    fun cancelSurahRecitationDownload(surahNumber: Int) = quranVmDelegate?.cancelSurahRecitationDownload(surahNumber)
    fun deleteSurahRecitation(qariId: String, surahNumber: Int) = quranVmDelegate?.deleteSurahRecitation(qariId, surahNumber)
    fun deleteAllSurahRecitations() = quranVmDelegate?.deleteAllSurahRecitations()
    fun selectMushafEdition(edition: MushafEdition) = quranVmDelegate?.selectMushafEdition(edition)
    fun selectQari(qariId: String) = quranVmDelegate?.selectQari(qariId)
    fun togglePageAudioPlayback() = quranVmDelegate?.togglePageAudioPlayback()
    fun setKhatmahTargetDays(days: Int) = quranVmDelegate?.setKhatmahTargetDays(days)
    fun markCurrentMushafPageRead() = quranVmDelegate?.markCurrentMushafPageRead()
    fun resetKhatmahProgress() = quranVmDelegate?.resetKhatmahProgress()

    fun selectAdhkarCategory(category: AdhkarCategory) = tasbihVmDelegate?.selectAdhkarCategory(category)
    fun decrementDhikr(id: String) = tasbihVmDelegate?.decrementDhikr(id)
    fun resetAdhkarCategory(category: AdhkarCategory) = tasbihVmDelegate?.resetAdhkarCategory(category)
    fun incrementTasbih() = tasbihVmDelegate?.incrementTasbih()
    fun decrementTasbih() = tasbihVmDelegate?.decrementTasbih()
    fun resetTasbih() = tasbihVmDelegate?.resetTasbih()
    fun resetTasbihTotal() = tasbihVmDelegate?.resetTasbihTotal()
    fun setTasbihTarget(target: Int) = tasbihVmDelegate?.setTasbihTarget(target)
    fun setTasbihVibrateOnTap(enabled: Boolean) = tasbihVmDelegate?.setTasbihVibrateOnTap(enabled)
    fun setTasbihVibrateOnTarget(enabled: Boolean) = tasbihVmDelegate?.setTasbihVibrateOnTarget(enabled)
    fun selectTasbihPhrase(phrase: String) = tasbihVmDelegate?.selectTasbihPhrase(phrase)

    override fun onCleared() {
        childStore?.clear()
        super.onCleared()
    }
}

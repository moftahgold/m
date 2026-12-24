package ly.zadalmuslim.app.viewmodel

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.data.AdhanAudioRepository
import ly.zadalmuslim.app.data.AdhanDownloadStatus
import ly.zadalmuslim.app.data.AdhanManifestRepository
import ly.zadalmuslim.app.data.SettingsRepository
import ly.zadalmuslim.app.model.AppThemePreset
import ly.zadalmuslim.app.model.IslamicPatternStyle
import ly.zadalmuslim.app.nativealarm.AdhanAlarmActivity
import ly.zadalmuslim.app.nativealarm.AdhanWorkScheduler
import ly.zadalmuslim.app.nativealarm.AlarmScheduler
import ly.zadalmuslim.app.nativealarm.PermissionHelper
import ly.zadalmuslim.app.util.AdhanAudioCache
import ly.zadalmuslim.app.util.AdhanPreviewPlayer
import ly.zadalmuslim.app.widget.ZadPrayerWidgetProvider

/**
 * Independent [ViewModel] owning appearance, time format, muezzin selection/downloads/previews,
 * Wi-Fi-only preference, and permissions audit/onboarding state.
 */
class SettingsViewModel(
    private val appContext: Context,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val adhanPreviewPlayer = AdhanPreviewPlayer(appContext)

    private val _uiState = MutableStateFlow(
        SettingsUiState(
            muezzinCatalog = AdhanManifestRepository.getVisibleMuezzins(appContext),
            muezzinDownloadStates = AdhanAudioRepository.downloadStates.value,
            pendingDefaultMuezzinId = settingsRepository.current.pendingDefaultMuezzinId,
            permissionAudit = PermissionHelper.auditPermissions(appContext)
        )
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        AdhanAudioRepository.refreshLocalStates(appContext)
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                _uiState.update { it.copy(pendingDefaultMuezzinId = settings.pendingDefaultMuezzinId) }
            }
        }
        viewModelScope.launch {
            AdhanAudioRepository.downloadStates.collect { states ->
                _uiState.update { it.copy(muezzinDownloadStates = states) }
                val pendingId = settingsRepository.current.pendingDefaultMuezzinId
                if (!pendingId.isNullOrBlank()) {
                    val dlState = states[pendingId]
                    if (dlState?.status == AdhanDownloadStatus.DOWNLOADED && dlState.isOfflineReady) {
                        promotePendingMuezzinToDefault(pendingId)
                    }
                }
            }
        }
        viewModelScope.launch {
            adhanPreviewPlayer.state.collect { preview ->
                _uiState.update {
                    it.copy(
                        isPreviewingAdhan = preview.isPlaying,
                        isPreviewLoadingAdhan = preview.isLoading,
                        previewingMuezzinId = preview.activeMuezzinId,
                        previewErrorMessage = preview.errorMessage
                    )
                }
            }
        }
    }

    private fun promotePendingMuezzinToDefault(muezzinId: String) {
        val info = AdhanManifestRepository.findMuezzin(appContext, muezzinId)
        settingsRepository.update {
            it.copy(
                muezzinId = muezzinId,
                muezzinExplicitlyChosen = true,
                pendingDefaultMuezzinId = null
            )
        }
        AlarmScheduler.rescheduleAll(appContext)
        _uiState.update {
            it.copy(
                pendingDefaultMuezzinId = null,
                snackbarMessage = appContext.getString(
                    R.string.muezzin_auto_default_applied,
                    info?.nameAr ?: muezzinId
                )
            )
        }
    }

    fun toggle24HourFormat() {
        settingsRepository.update { it.copy(use24HourFormat = !it.use24HourFormat) }
        ZadPrayerWidgetProvider.requestUpdate(appContext)
    }

    fun set24HourFormat(use24h: Boolean) {
        settingsRepository.update { it.copy(use24HourFormat = use24h) }
        ZadPrayerWidgetProvider.requestUpdate(appContext)
    }

    /**
     * Tapping a muezzin card previews its audio ONLY.
     * Never changes active settings, schedules alarms, or starts a download.
     */
    fun tapMuezzinForPreview(muezzinId: String) {
        val muezzin = AdhanManifestRepository.findMuezzin(appContext, muezzinId) ?: return
        _uiState.update { it.copy(selectedPreviewMuezzinId = muezzin.id, previewErrorMessage = null) }
        adhanPreviewPlayer.togglePreview(muezzin.id, muezzin.audioUrl)
    }

    /**
     * Clicking the explicit Confirm ("اعتماد") button applies bundled/downloaded muezzins immediately,
     * or asks for download confirmation when the muezzin is not yet downloaded locally.
     */
    fun requestConfirmMuezzin(muezzinId: String) {
        val info = AdhanManifestRepository.findMuezzin(appContext, muezzinId) ?: return
        val isBuiltIn = info.isBundled || info.isDefault || AdhanManifestRepository.isBuiltInDefaultId(muezzinId)
        if (isBuiltIn) {
            if (info.isBundled && AdhanManifestRepository.resolveBundledRawResId(appContext, info.id) == 0) {
                _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.muezzin_preview_failed)) }
                return
            }
            applyActiveMuezzinImmediately(info.id, info.nameAr)
            return
        }

        val validation = AdhanAudioCache.validateCachedFile(
            context = appContext,
            muezzinId = muezzinId,
            expectedSizeBytes = info.sizeBytes,
            expectedSha256 = info.sha256
        )
        if (validation.isValid) {
            applyActiveMuezzinImmediately(info.id, info.nameAr)
            return
        }

        if (!AdhanAudioCache.isHttpsUrl(info.audioUrl)) {
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_muezzin_no_https)) }
            AdhanAudioRepository.refreshLocalStates(appContext)
            return
        }

        _uiState.update { it.copy(pendingConfirmDownloadMuezzin = info) }
    }

    fun confirmPendingMuezzinDownload() {
        val info = _uiState.value.pendingConfirmDownloadMuezzin ?: return
        adhanPreviewPlayer.stop()
        val currentActive = settingsRepository.current.muezzinId
        val activeStillValid = AdhanManifestRepository.isBuiltInDefaultId(currentActive) ||
            AdhanAudioCache.getCachedFile(appContext, currentActive) != null
        val fallbackActive = if (activeStillValid) currentActive else AdhanManifestRepository.DEFAULT_MUEZZIN_ID
        settingsRepository.update {
            it.copy(
                muezzinId = fallbackActive,
                muezzinExplicitlyChosen = true,
                pendingDefaultMuezzinId = info.id
            )
        }
        AlarmScheduler.rescheduleAll(appContext)
        val wifiOnly = settingsRepository.current.downloadOnWifiOnly
        AdhanWorkScheduler.enqueueMuezzinDownload(appContext, info.id, wifiOnly)
        _uiState.update {
            it.copy(
                pendingConfirmDownloadMuezzin = null,
                selectedPreviewMuezzinId = null,
                pendingDefaultMuezzinId = info.id,
                snackbarMessage = appContext.getString(R.string.muezzin_auto_default_started, info.nameAr)
            )
        }
    }

    fun dismissPendingMuezzinDownload() {
        _uiState.update { it.copy(pendingConfirmDownloadMuezzin = null) }
    }

    private fun applyActiveMuezzinImmediately(muezzinId: String, nameAr: String) {
        adhanPreviewPlayer.stop()
        settingsRepository.update {
            it.copy(
                muezzinId = muezzinId,
                muezzinExplicitlyChosen = true,
                pendingDefaultMuezzinId = null
            )
        }
        AlarmScheduler.rescheduleAll(appContext)
        _uiState.update {
            it.copy(
                pendingDefaultMuezzinId = null,
                selectedPreviewMuezzinId = null,
                pendingConfirmDownloadMuezzin = null,
                previewErrorMessage = null,
                snackbarMessage = appContext.getString(R.string.muezzin_confirmed_snackbar, nameAr)
            )
        }
    }

    fun selectMuezzin(muezzinId: String) {
        val currentPreviewId = _uiState.value.previewingMuezzinId
        if (currentPreviewId != null && currentPreviewId != muezzinId) {
            adhanPreviewPlayer.stop()
        }
        val info = AdhanManifestRepository.findMuezzin(appContext, muezzinId)
        val isBuiltIn = info?.isBundled == true || info?.isDefault == true || AdhanManifestRepository.isBuiltInDefaultId(muezzinId)
        if (isBuiltIn) {
            applyActiveMuezzinImmediately(muezzinId, info?.nameAr ?: muezzinId)
            return
        }

        val validation = AdhanAudioCache.validateCachedFile(
            context = appContext,
            muezzinId = muezzinId,
            expectedSizeBytes = info?.sizeBytes ?: 0L,
            expectedSha256 = info?.sha256.orEmpty()
        )
        if (validation.isValid) {
            applyActiveMuezzinImmediately(muezzinId, info?.nameAr ?: muezzinId)
            return
        }

        if (info == null || !AdhanAudioCache.isHttpsUrl(info.audioUrl)) {
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_muezzin_no_https)) }
            AdhanAudioRepository.refreshLocalStates(appContext)
            return
        }

        // Not downloaded yet: keep a guaranteed local default active while downloading,
        // and automatically promote this muezzin to default once download finishes validly.
        val currentActive = settingsRepository.current.muezzinId
        val activeStillValid = AdhanManifestRepository.isBuiltInDefaultId(currentActive) ||
            AdhanAudioCache.getCachedFile(appContext, currentActive) != null
        val fallbackActive = if (activeStillValid) currentActive else AdhanManifestRepository.DEFAULT_MUEZZIN_ID
        settingsRepository.update {
            it.copy(
                muezzinId = fallbackActive,
                muezzinExplicitlyChosen = true,
                pendingDefaultMuezzinId = muezzinId
            )
        }
        AlarmScheduler.rescheduleAll(appContext)
        val wifiOnly = settingsRepository.current.downloadOnWifiOnly
        AdhanWorkScheduler.enqueueMuezzinDownload(appContext, info.id, wifiOnly)
        _uiState.update {
            it.copy(
                pendingDefaultMuezzinId = muezzinId,
                snackbarMessage = appContext.getString(R.string.muezzin_auto_default_started, info.nameAr)
            )
        }
    }

    fun toggleMuezzinPreview(muezzinId: String? = null) {
        val targetId = muezzinId ?: settingsRepository.current.muezzinId
        val muezzin = AdhanManifestRepository.findMuezzin(appContext, targetId)
            ?: AdhanManifestRepository.getDefaultMuezzin(appContext)
        _uiState.update { it.copy(selectedPreviewMuezzinId = muezzin.id, previewErrorMessage = null) }
        adhanPreviewPlayer.togglePreview(muezzin.id, muezzin.audioUrl)
    }

    fun stopMuezzinPreview() {
        adhanPreviewPlayer.stop()
    }

    fun launchFullScreenAdhanPreview(nextPrayerNameAr: String = "الفجر") {
        adhanPreviewPlayer.stop()
        val settings = settingsRepository.current
        val intent = Intent(appContext, AdhanAlarmActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, nextPrayerNameAr)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, settings.muezzinId)
            putExtra(AdhanAlarmActivity.EXTRA_CITY_NAME, settings.cityNameAr)
            putExtra(AdhanAlarmActivity.EXTRA_IS_TEST, true)
        }
        appContext.startActivity(intent)
    }

    fun setDownloadOnWifiOnly(wifiOnly: Boolean) {
        settingsRepository.update { it.copy(downloadOnWifiOnly = wifiOnly) }
    }

    fun setAdhanAudioStream(stream: String) {
        val valid = if (stream == ly.zadalmuslim.app.data.NusukSettingsSnapshot.AUDIO_STREAM_MUSIC) {
            ly.zadalmuslim.app.data.NusukSettingsSnapshot.AUDIO_STREAM_MUSIC
        } else {
            ly.zadalmuslim.app.data.NusukSettingsSnapshot.AUDIO_STREAM_ALARM
        }
        settingsRepository.update { it.copy(adhanAudioStream = valid) }
    }

    fun downloadMuezzin(muezzinId: String, autoSetDefaultWhenDone: Boolean = false) {
        val info = AdhanManifestRepository.findMuezzin(appContext, muezzinId) ?: return
        if (info.isDefault || AdhanManifestRepository.isBuiltInDefaultId(info.id)) return
        if (!AdhanAudioCache.isHttpsUrl(info.audioUrl)) {
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_muezzin_no_https)) }
            AdhanAudioRepository.refreshLocalStates(appContext)
            return
        }
        if (autoSetDefaultWhenDone) {
            settingsRepository.update { it.copy(pendingDefaultMuezzinId = info.id) }
            _uiState.update { it.copy(pendingDefaultMuezzinId = info.id) }
        }
        val wifiOnly = settingsRepository.current.downloadOnWifiOnly
        val enqueued = AdhanWorkScheduler.enqueueMuezzinDownload(appContext, info.id, wifiOnly)
        if (enqueued) {
            _uiState.update {
                it.copy(
                    snackbarMessage = if (wifiOnly) {
                        appContext.getString(R.string.msg_muezzin_download_wifi, info.nameAr)
                    } else {
                        appContext.getString(R.string.msg_muezzin_download_queued, info.nameAr)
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
        if (settingsRepository.current.pendingDefaultMuezzinId == muezzinId) {
            settingsRepository.update { it.copy(pendingDefaultMuezzinId = null) }
            _uiState.update { it.copy(pendingDefaultMuezzinId = null) }
        }
    }

    fun retryMuezzinDownload(muezzinId: String) {
        downloadMuezzin(muezzinId)
    }

    fun deleteMuezzinAudio(muezzinId: String) {
        val info = AdhanManifestRepository.findMuezzin(appContext, muezzinId) ?: return
        if (info.isDefault || AdhanManifestRepository.isBuiltInDefaultId(info.id)) return
        val deleted = AdhanAudioRepository.deleteDownloadedAudio(appContext, muezzinId)
        if (deleted && settingsRepository.current.muezzinId == muezzinId) {
            settingsRepository.update { it.copy(muezzinId = AdhanManifestRepository.DEFAULT_MUEZZIN_ID) }
            AlarmScheduler.rescheduleAll(appContext)
        }
        _uiState.update {
            it.copy(
                snackbarMessage = if (deleted) {
                    appContext.getString(R.string.msg_muezzin_deleted, info.nameAr)
                } else {
                    appContext.getString(R.string.msg_muezzin_delete_failed, info.nameAr)
                }
            )
        }
    }

    fun deleteAllMuezzinAudio() {
        val removed = AdhanAudioRepository.deleteAllDownloadedAudio(appContext)
        val current = settingsRepository.current
        if (!AdhanManifestRepository.isBuiltInDefaultId(current.muezzinId)) {
            settingsRepository.update { it.copy(muezzinId = AdhanManifestRepository.DEFAULT_MUEZZIN_ID) }
            AlarmScheduler.rescheduleAll(appContext)
        }
        _uiState.update {
            it.copy(
                snackbarMessage = if (removed > 0) {
                    appContext.getString(R.string.msg_muezzin_deleted_all, removed)
                } else {
                    appContext.getString(R.string.msg_muezzin_none_to_delete)
                }
            )
        }
    }

    fun selectThemePreset(preset: AppThemePreset) {
        settingsRepository.update { it.copy(themePresetId = preset.id) }
    }

    fun selectPatternStyle(style: IslamicPatternStyle) {
        settingsRepository.update { it.copy(patternStyleId = style.id) }
    }

    fun setDarkMode(dark: Boolean) {
        settingsRepository.update { it.copy(isDarkMode = dark) }
    }

    fun refreshPermissionAudit() {
        val audit = PermissionHelper.auditPermissions(appContext)
        AlarmScheduler.rescheduleAll(appContext)
        _uiState.update { it.copy(permissionAudit = audit) }
    }

    fun onFirstLaunchRuntimePermissionsHandled() {
        val audit = PermissionHelper.auditPermissions(appContext)
        val shouldShowModal = !audit.allGranted && !settingsRepository.current.firstLaunchPermissionsAsked
        if (!audit.allGranted) {
            PermissionHelper.sendMissingPermissionGuideNotifications(appContext)
        }
        settingsRepository.update { it.copy(firstLaunchPermissionsAsked = true) }
        _uiState.update {
            it.copy(
                permissionAudit = audit,
                showPermissionsOnboardingDialog = shouldShowModal
            )
        }
    }

    fun shouldRequestInitialRuntimePermissions(): Boolean =
        !settingsRepository.current.firstLaunchPermissionsAsked

    fun openPermissionsDialog() {
        refreshPermissionAudit()
        _uiState.update { it.copy(showPermissionsOnboardingDialog = true) }
    }

    fun dismissPermissionsDialog() {
        _uiState.update { it.copy(showPermissionsOnboardingDialog = false) }
    }

    fun openOemGuideDialog() {
        _uiState.update { it.copy(showOemGuideDialog = true) }
    }

    fun dismissOemGuideDialog() {
        settingsRepository.update { it.copy(oemGuideShown = true) }
        _uiState.update { it.copy(showOemGuideDialog = false) }
    }

    fun maybeShowOemGuideOnce() {
        if (!settingsRepository.current.oemGuideShown) {
            settingsRepository.update { it.copy(oemGuideShown = true) }
            _uiState.update { it.copy(showOemGuideDialog = true) }
        }
    }

    fun sendPermissionGuideNotificationsNow() {
        val audit = PermissionHelper.auditPermissions(appContext)
        _uiState.update { it.copy(permissionAudit = audit) }
        if (!audit.notificationsGranted) {
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_enable_notif_for_guide)) }
            return
        }
        if (audit.allGranted) {
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_all_permissions_granted)) }
        } else {
            PermissionHelper.sendMissingPermissionGuideNotifications(appContext)
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_guide_notifs_sent)) }
        }
    }

    fun clearSnackbar() = _uiState.update { it.copy(snackbarMessage = null) }

    override fun onCleared() {
        adhanPreviewPlayer.stop()
        super.onCleared()
    }
}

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
            muezzinCatalog = AdhanManifestRepository.getAllMuezzins(appContext),
            muezzinDownloadStates = AdhanAudioRepository.downloadStates.value,
            permissionAudit = PermissionHelper.auditPermissions(appContext)
        )
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        AdhanAudioRepository.refreshLocalStates(appContext)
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
    }

    fun toggle24HourFormat() {
        settingsRepository.update { it.copy(use24HourFormat = !it.use24HourFormat) }
        ZadPrayerWidgetProvider.requestUpdate(appContext)
    }

    fun set24HourFormat(use24h: Boolean) {
        settingsRepository.update { it.copy(use24HourFormat = use24h) }
        ZadPrayerWidgetProvider.requestUpdate(appContext)
    }

    fun selectMuezzin(muezzinId: String) {
        val currentPreviewId = _uiState.value.previewingMuezzinId
        if (currentPreviewId != null && currentPreviewId != muezzinId) {
            adhanPreviewPlayer.stop()
        }
        settingsRepository.update { it.copy(muezzinId = muezzinId) }
        AlarmScheduler.rescheduleAll(appContext)
    }

    fun toggleMuezzinPreview(muezzinId: String? = null) {
        val targetId = muezzinId ?: settingsRepository.current.muezzinId
        val muezzin = AdhanManifestRepository.findMuezzin(appContext, targetId)
            ?: AdhanManifestRepository.getDefaultMuezzin(appContext)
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

    fun downloadMuezzin(muezzinId: String) {
        val info = AdhanManifestRepository.findMuezzin(appContext, muezzinId) ?: return
        if (info.isDefault || info.id == "system_alarm") return
        if (!AdhanAudioCache.isHttpsUrl(info.audioUrl)) {
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_muezzin_no_https)) }
            AdhanAudioRepository.refreshLocalStates(appContext)
            return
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
                    appContext.getString(R.string.msg_muezzin_deleted, info.nameAr)
                } else {
                    appContext.getString(R.string.msg_muezzin_delete_failed, info.nameAr)
                }
            )
        }
    }

    fun deleteAllMuezzinAudio() {
        val removed = AdhanAudioRepository.deleteAllDownloadedAudio(appContext)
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

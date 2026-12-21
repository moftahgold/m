package ly.zadalmuslim.app.viewmodel

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.data.AdhanAudioRepository
import ly.zadalmuslim.app.data.AdhanManifestRepository
import ly.zadalmuslim.app.data.NusukSettingsSnapshot
import ly.zadalmuslim.app.model.AppThemePreset
import ly.zadalmuslim.app.model.IslamicPatternStyle
import ly.zadalmuslim.app.nativealarm.AdhanAlarmActivity
import ly.zadalmuslim.app.nativealarm.AdhanWorkScheduler
import ly.zadalmuslim.app.nativealarm.PermissionHelper
import ly.zadalmuslim.app.util.AdhanAudioCache
import ly.zadalmuslim.app.util.AdhanPreviewPlayer
import ly.zadalmuslim.app.widget.ZadPrayerWidgetProvider

/**
 * Feature ViewModel owning appearance, time format, muezzin selection/downloads/previews,
 * Wi-Fi-only preference, and permissions audit/onboarding state.
 */
class SettingsViewModel(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<NusukUiState>,
    private val updateSettings: ((NusukSettingsSnapshot) -> NusukSettingsSnapshot) -> Unit,
    private val onRescheduleAlarms: () -> Unit,
    private val onRefreshDiagnostics: () -> Unit
) : ViewModel() {

    private val adhanPreviewPlayer = AdhanPreviewPlayer(appContext)

    fun initialize() {
        val manifestCatalog = AdhanManifestRepository.getAllMuezzins(appContext)
        AdhanAudioRepository.refreshLocalStates(appContext)
        uiState.update {
            it.copy(
                muezzinCatalog = manifestCatalog,
                muezzinDownloadStates = AdhanAudioRepository.downloadStates.value
            )
        }
        scope.launch {
            AdhanAudioRepository.downloadStates.collect { states ->
                uiState.update { it.copy(muezzinDownloadStates = states) }
            }
        }
        scope.launch {
            adhanPreviewPlayer.state.collect { preview ->
                uiState.update {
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
        updateSettings { it.copy(use24HourFormat = !it.use24HourFormat) }
        ZadPrayerWidgetProvider.requestUpdate(appContext)
    }

    fun set24HourFormat(use24h: Boolean) {
        updateSettings { it.copy(use24HourFormat = use24h) }
        ZadPrayerWidgetProvider.requestUpdate(appContext)
    }

    fun selectMuezzin(muezzinId: String) {
        val currentPreviewId = uiState.value.previewingMuezzinId
        if (currentPreviewId != null && currentPreviewId != muezzinId) {
            adhanPreviewPlayer.stop()
        }
        updateSettings { it.copy(muezzinId = muezzinId) }
        onRescheduleAlarms()
    }

    fun toggleMuezzinPreview(muezzinId: String? = null) {
        val targetId = muezzinId ?: uiState.value.settings.muezzinId
        val muezzin = AdhanManifestRepository.findMuezzin(appContext, targetId)
            ?: AdhanManifestRepository.getDefaultMuezzin(appContext)
        adhanPreviewPlayer.togglePreview(muezzin.id, muezzin.audioUrl)
    }

    fun stopMuezzinPreview() {
        adhanPreviewPlayer.stop()
    }

    fun launchFullScreenAdhanPreview() {
        adhanPreviewPlayer.stop()
        val settings = uiState.value.settings
        val intent = Intent(appContext, AdhanAlarmActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, uiState.value.nextPrayerNameAr)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, settings.muezzinId)
            putExtra(AdhanAlarmActivity.EXTRA_CITY_NAME, settings.cityNameAr)
            putExtra(AdhanAlarmActivity.EXTRA_IS_TEST, true)
        }
        appContext.startActivity(intent)
    }

    fun setDownloadOnWifiOnly(wifiOnly: Boolean) {
        updateSettings { it.copy(downloadOnWifiOnly = wifiOnly) }
    }

    fun downloadMuezzin(muezzinId: String) {
        val info = AdhanManifestRepository.findMuezzin(appContext, muezzinId) ?: return
        if (info.isDefault || info.id == "system_alarm") return
        if (!AdhanAudioCache.isHttpsUrl(info.audioUrl)) {
            uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_muezzin_no_https)) }
            AdhanAudioRepository.refreshLocalStates(appContext)
            return
        }
        val wifiOnly = uiState.value.settings.downloadOnWifiOnly
        val enqueued = AdhanWorkScheduler.enqueueMuezzinDownload(appContext, info.id, wifiOnly)
        if (enqueued) {
            uiState.update {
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
        uiState.update {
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
        uiState.update {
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
        updateSettings { it.copy(themePresetId = preset.id) }
    }

    fun selectPatternStyle(style: IslamicPatternStyle) {
        updateSettings { it.copy(patternStyleId = style.id) }
    }

    fun setDarkMode(dark: Boolean) {
        updateSettings { it.copy(isDarkMode = dark) }
    }

    fun refreshPermissionAudit() {
        val audit = PermissionHelper.auditPermissions(appContext)
        onRescheduleAlarms()
        uiState.update { it.copy(permissionAudit = audit) }
        onRefreshDiagnostics()
    }

    fun onFirstLaunchRuntimePermissionsHandled() {
        val audit = PermissionHelper.auditPermissions(appContext)
        val shouldShowModal = !audit.allGranted && !uiState.value.settings.firstLaunchPermissionsAsked
        if (!audit.allGranted) {
            PermissionHelper.sendMissingPermissionGuideNotifications(appContext)
        }
        updateSettings { it.copy(firstLaunchPermissionsAsked = true) }
        uiState.update {
            it.copy(
                permissionAudit = audit,
                showPermissionsOnboardingDialog = shouldShowModal
            )
        }
    }

    fun shouldRequestInitialRuntimePermissions(): Boolean =
        !uiState.value.settings.firstLaunchPermissionsAsked

    fun openPermissionsDialog() {
        refreshPermissionAudit()
        uiState.update { it.copy(showPermissionsOnboardingDialog = true) }
    }

    fun dismissPermissionsDialog() {
        uiState.update { it.copy(showPermissionsOnboardingDialog = false) }
    }

    fun sendPermissionGuideNotificationsNow() {
        val audit = PermissionHelper.auditPermissions(appContext)
        uiState.update { it.copy(permissionAudit = audit) }
        if (!audit.notificationsGranted) {
            uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_enable_notif_for_guide)) }
            return
        }
        if (audit.allGranted) {
            uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_all_permissions_granted)) }
        } else {
            PermissionHelper.sendMissingPermissionGuideNotifications(appContext)
            uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_guide_notifs_sent)) }
        }
    }

    fun release() {
        adhanPreviewPlayer.stop()
    }
}

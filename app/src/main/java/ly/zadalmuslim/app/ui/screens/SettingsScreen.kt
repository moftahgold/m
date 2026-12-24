package ly.zadalmuslim.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.model.AppThemePreset
import ly.zadalmuslim.app.model.IslamicPatternStyle
import ly.zadalmuslim.app.model.MushafEdition
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.ui.components.AdhanAudioStreamSelectorCard
import ly.zadalmuslim.app.ui.components.AudioAttributionDialog
import ly.zadalmuslim.app.viewmodel.NusukUiState

@Composable
fun SettingsScreen(
    state: NusukUiState,
    onOpenPermissionsDialog: () -> Unit,
    onSendPermissionGuides: () -> Unit,
    onTestOverlayBubble: (String) -> Unit,
    onTestFullScreenAdhan: () -> Unit,
    onTestRealAdhan5s: () -> Unit = {},
    onTestAllAdhans: () -> Unit = {},
    onTestAllAdhansWithRebootRestore: () -> Unit = {},
    onRefreshAdhanLogs: () -> Unit = {},
    onClearAdhanLogs: () -> Unit = {},
    onTestRealBubble5s: () -> Unit = {},
    onSelectThemePreset: (AppThemePreset) -> Unit,
    onSelectPatternStyle: (IslamicPatternStyle) -> Unit,
    onSetDarkMode: (Boolean) -> Unit,
    onSet24Hour: (Boolean) -> Unit,
    onSetAutoAdhan: (Boolean) -> Unit,
    onSetPrayerAdhanEnabled: (PrayerKey, Boolean) -> Unit,
    onSetPreReminderMinutes: (Int) -> Unit,
    onSetFridayKahfReminder: (Boolean) -> Unit,
    onSetAdhkarBubble: (Boolean) -> Unit,
    onSelectMuezzin: (String) -> Unit,
    onTapMuezzinForPreview: (String) -> Unit = onSelectMuezzin,
    onConfirmMuezzin: (String) -> Unit = onSelectMuezzin,
    onConfirmDownloadMuezzin: () -> Unit = {},
    onDismissConfirmDownloadMuezzin: () -> Unit = {},
    onToggleMuezzinPreview: (String) -> Unit,
    onSelectCalculationMethod: (Int) -> Unit,
    onSelectAsrSchool: (Int) -> Unit,
    onSetHijriOffsetDays: (Int) -> Unit,
    onSelectMushafEdition: (MushafEdition) -> Unit,
    onSelectQari: (String) -> Unit,
    onOpenBatteryOptimization: () -> Unit,
    onOpenOemAutoStart: () -> Unit,
    onOpenXiaomiPopupPermissions: () -> Unit = {},
    onAdjustPrayerOffset: (PrayerKey, Int) -> Unit,
    onResetSinglePrayerOffset: (PrayerKey) -> Unit,
    onResetAllPrayerOffsets: () -> Unit,
    onSetDownloadOnWifiOnly: (Boolean) -> Unit = {},
    onDownloadMuezzin: (String) -> Unit = {},
    onPauseMuezzinDownload: (String) -> Unit = {},
    onRetryMuezzinDownload: (String) -> Unit = {},
    onDeleteMuezzinAudio: (String) -> Unit = {},
    onDeleteAllMuezzinAudio: () -> Unit = {},
    onStopAdhanPreview: () -> Unit = {},
    onOpenOemGuide: () -> Unit = {},
    onSetAdhanAudioStream: (String) -> Unit = {}
) {
    val activePreset = AppThemePreset.fromId(state.settings.themePresetId)
    val activePattern = IslamicPatternStyle.fromId(state.settings.patternStyleId)
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val activeEdition = MushafEdition.fromId(state.settings.mushafEditionId)
    var showMuezzinPickerDialog by remember { mutableStateOf(false) }
    var showAudioAttributionDialog by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                )
            }

            item {
                SettingsPermissionsSection(
                    state = state,
                    context = context,
                    onOpenPermissionsDialog = onOpenPermissionsDialog,
                    onSendPermissionGuides = onSendPermissionGuides,
                    onTestOverlayBubble = onTestOverlayBubble,
                    onTestFullScreenAdhan = onTestFullScreenAdhan,
                    onTestRealAdhan5s = onTestRealAdhan5s,
                    onTestAllAdhans = onTestAllAdhans,
                    onTestAllAdhansWithRebootRestore = onTestAllAdhansWithRebootRestore,
                    onRefreshAdhanLogs = onRefreshAdhanLogs,
                    onClearAdhanLogs = onClearAdhanLogs,
                    onTestRealBubble5s = onTestRealBubble5s,
                    onOpenMuezzinPicker = { showMuezzinPickerDialog = true }
                )
            }

            item {
                SettingsPrayerOffsetsSection(
                    state = state,
                    onAdjustPrayerOffset = onAdjustPrayerOffset,
                    onResetSinglePrayerOffset = onResetSinglePrayerOffset,
                    onResetAllPrayerOffsets = onResetAllPrayerOffsets
                )
            }

            item {
                SettingsOemCompatibilitySection(
                    batteryOptimizationExempt = state.permissionAudit.batteryOptimizationExempt,
                    onOpenBatteryOptimization = onOpenBatteryOptimization,
                    onOpenOemAutoStart = onOpenOemAutoStart,
                    onOpenXiaomiPopupPermissions = onOpenXiaomiPopupPermissions,
                    onOpenOemGuide = onOpenOemGuide
                )
            }

            item {
                SettingsAppearanceSection(
                    isDarkMode = state.settings.isDarkMode,
                    activePreset = activePreset,
                    activePattern = activePattern,
                    onSetDarkMode = onSetDarkMode,
                    onSelectThemePreset = onSelectThemePreset,
                    onSelectPatternStyle = onSelectPatternStyle
                )
            }

            item {
                SettingsAdhanTimingSection(
                    state = state,
                    onSet24Hour = onSet24Hour,
                    onSetAutoAdhan = onSetAutoAdhan,
                    onSetAdhkarBubble = onSetAdhkarBubble,
                    onSetFridayKahfReminder = onSetFridayKahfReminder,
                    onSetPreReminderMinutes = onSetPreReminderMinutes,
                    onSetPrayerAdhanEnabled = onSetPrayerAdhanEnabled,
                    onSetDownloadOnWifiOnly = onSetDownloadOnWifiOnly,
                    onSelectMuezzin = onSelectMuezzin,
                    onTapMuezzinForPreview = onTapMuezzinForPreview,
                    onConfirmMuezzin = onConfirmMuezzin,
                    onToggleMuezzinPreview = onToggleMuezzinPreview,
                    onDownloadMuezzin = onDownloadMuezzin,
                    onPauseMuezzinDownload = onPauseMuezzinDownload,
                    onRetryMuezzinDownload = onRetryMuezzinDownload,
                    onDeleteMuezzinAudio = onDeleteMuezzinAudio,
                    onDeleteAllMuezzinAudio = onDeleteAllMuezzinAudio,
                    onOpenLicenseUrl = { url -> runCatching { uriHandler.openUri(url) } },
                    onSelectCalculationMethod = onSelectCalculationMethod,
                    onSelectAsrSchool = onSelectAsrSchool,
                    onSetHijriOffsetDays = onSetHijriOffsetDays
                )
            }

            item {
                SettingsMushafQariSection(
                    activeEdition = activeEdition,
                    qariId = state.settings.qariId,
                    onSelectMushafEdition = onSelectMushafEdition,
                    onSelectQari = onSelectQari
                )
            }

            item {
                SettingsSectionCard(title = "ويدجت الشاشة الرئيسية") {
                    Text(
                        text = "لإضافة أداة الساعة ومواقيت الصلاة على شاشة هاتفك الرئيسية: اضغط مطولاً على مساحة فارغة في الشاشة الرئيسية -> اختر «الأدوات (Widgets)» -> ابحث عن «زاد المسلم» واسحب الأداة إلى الشاشة.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                AdhanAudioStreamSelectorCard(
                    selectedStream = state.settings.adhanAudioStream,
                    onSelectStream = onSetAdhanAudioStream,
                    onOpenAttribution = { showAudioAttributionDialog = true }
                )
            }

            item {
                AdhanLicensesSection(
                    muezzins = state.muezzinCatalog,
                    onOpenUrl = { url -> runCatching { uriHandler.openUri(url) } }
                )
            }
        }
    }

    if (showMuezzinPickerDialog) {
        PrayerMuezzinPickerDialog(
            catalog = state.muezzinCatalog,
            selectedMuezzinId = state.settings.muezzinId,
            downloadStates = state.muezzinDownloadStates,
            previewingMuezzinId = state.previewingMuezzinId,
            selectedPreviewMuezzinId = state.selectedPreviewMuezzinId,
            isPreviewingAdhan = state.isPreviewingAdhan,
            isPreviewLoadingAdhan = state.isPreviewLoadingAdhan,
            previewErrorMessage = state.previewErrorMessage,
            pendingDefaultMuezzinId = state.pendingDefaultMuezzinId,
            onSelectMuezzin = onSelectMuezzin,
            onTapMuezzinForPreview = onTapMuezzinForPreview,
            onConfirmMuezzin = onConfirmMuezzin,
            onToggleMuezzinPreview = onToggleMuezzinPreview,
            onDownloadMuezzin = onDownloadMuezzin,
            onRetryMuezzinDownload = onRetryMuezzinDownload,
            onStopAdhanPreview = onStopAdhanPreview,
            onDismiss = { showMuezzinPickerDialog = false }
        )
    }

    state.pendingConfirmDownloadMuezzin?.let { pendingInfo ->
        MuezzinDownloadConfirmDialog(
            info = pendingInfo,
            onConfirm = {
                onConfirmDownloadMuezzin()
                showMuezzinPickerDialog = false
            },
            onDismiss = onDismissConfirmDownloadMuezzin
        )
    }

    if (showAudioAttributionDialog) {
        AudioAttributionDialog(
            muezzins = state.muezzinCatalog,
            onOpenUrl = { url -> runCatching { uriHandler.openUri(url) } },
            onDismiss = { showAudioAttributionDialog = false }
        )
    }
}

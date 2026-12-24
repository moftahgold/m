package ly.zadalmuslim.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import ly.zadalmuslim.app.data.IslamicEventsCatalog
import ly.zadalmuslim.app.model.CityPreset
import ly.zadalmuslim.app.model.IslamicPatternStyle
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.ui.components.LocationFailureBanner
import ly.zadalmuslim.app.ui.components.LocationPickerDialog
import ly.zadalmuslim.app.viewmodel.NusukUiState

@Composable
fun PrayerScreen(
    state: NusukUiState,
    onSelectCity: (CityPreset) -> Unit,
    onSearchLocationQuery: (String) -> Unit,
    onSelectCustomLocation: (nameAr: String, latitude: Double, longitude: Double) -> Unit,
    onRequestGps: () -> Unit,
    onToggleTimeFormat: () -> Unit,
    onRefresh: () -> Unit,
    onToggleAdhanPreview: () -> Unit,
    onToggleMuezzinPreview: (String) -> Unit,
    onStopAdhanPreview: () -> Unit,
    onSelectMuezzin: (String) -> Unit,
    onTapMuezzinForPreview: (String) -> Unit = onSelectMuezzin,
    onConfirmMuezzin: (String) -> Unit = onSelectMuezzin,
    onConfirmDownloadMuezzin: () -> Unit = {},
    onDismissConfirmDownloadMuezzin: () -> Unit = {},
    onTogglePrayerAdhan: (PrayerKey, Boolean) -> Unit,
    onOpenSurahAlKahf: () -> Unit,
    onOpenMushafPage: (Int) -> Unit,
    onOpenKhatmah: () -> Unit,
    onOpenTasbih: () -> Unit,
    onOpenPermissionsDialog: () -> Unit = {},
    onFixNextMissingPermission: () -> Unit = onOpenPermissionsDialog,
    onOpenAlarmDiagnostics: () -> Unit = {},
    onOpenAppSettings: () -> Unit = {},
    onDownloadMuezzin: (String) -> Unit = {},
    onRetryMuezzinDownload: (String) -> Unit = {}
) {
    var showCityDialog by remember { mutableStateOf(false) }
    var showMuezzinDialog by remember { mutableStateOf(false) }
    var showAllOccasions by remember { mutableStateOf(false) }

    val patternStyle = IslamicPatternStyle.fromId(state.settings.patternStyleId)
    val currentMuezzin = state.muezzinCatalog.firstOrNull { it.id == state.settings.muezzinId }
        ?: state.muezzinCatalog.firstOrNull()
        ?: NusukCatalog.muezzins.first()
    val pendingMuezzinNameAr = state.pendingDefaultMuezzinId?.let { pid ->
        state.muezzinCatalog.firstOrNull { it.id == pid }?.nameAr
    }
    val verseOfToday = remember { IslamicEventsCatalog.verseOfToday() }
    val settingsTz = state.settings.resolvedTimeZone()
    val occasions = remember(state.hijriDate.day, state.hijriDate.monthAr, state.settings.hijriOffsetDays, settingsTz.id) {
        IslamicEventsCatalog.upcomingOccasions(
            hijriOffsetDays = state.settings.hijriOffsetDays,
            timeZone = settingsTz
        )
    }

    val audit = state.permissionAudit
    val missingCritical = !audit.notificationsGranted || !audit.exactAlarmGranted
    val missingBackground = !audit.batteryOptimizationExempt ||
        !audit.fullScreenIntentGranted ||
        (state.settings.adhkarBubbleEnabled && !audit.overlayGranted)

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                PrayerTopBar(
                    cityNameAr = state.settings.cityNameAr,
                    use24HourFormat = state.settings.use24HourFormat,
                    isFetchingGps = state.isFetchingGps,
                    onOpenCityPicker = { showCityDialog = true },
                    onToggleTimeFormat = onToggleTimeFormat,
                    onRequestGps = onRequestGps
                )
            }

            if (state.locationFailure != null) {
                item {
                    LocationFailureBanner(
                        failure = state.locationFailure,
                        permissionPermanentlyDenied = state.permissionPermanentlyDenied,
                        onChooseCityManually = { showCityDialog = true },
                        onOpenAppSettings = onOpenAppSettings,
                        onRetryGps = onRequestGps
                    )
                }
            }

            if (missingCritical || missingBackground) {
                item {
                    PrayerPermissionWarningBanner(
                        audit = audit,
                        adhkarBubbleEnabled = state.settings.adhkarBubbleEnabled,
                        missingCritical = missingCritical,
                        onFixNextMissingPermission = onFixNextMissingPermission,
                        onOpenPermissionsDialog = onOpenPermissionsDialog,
                        onOpenAlarmDiagnostics = onOpenAlarmDiagnostics
                    )
                }
            }

            item {
                PrayerHeroCard(
                    state = state,
                    patternStyle = patternStyle,
                    currentMuezzinNameAr = currentMuezzin.nameAr,
                    pendingDefaultMuezzinNameAr = pendingMuezzinNameAr,
                    onRefresh = onRefresh,
                    onOpenMuezzinDialog = { showMuezzinDialog = true },
                    onToggleAdhanPreview = onToggleAdhanPreview
                )
            }

            if (!state.prayerError.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.prayerError,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)),
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("prayer_stacked_list_card")
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        state.prayerItems.forEachIndexed { index, item ->
                            val isAdhanOn = state.settings.autoAdhanEnabled &&
                                state.settings.isPrayerAdhanEnabled(item.key)
                            CompactStackedPrayerRow(
                                item = item,
                                isAdhanEnabled = isAdhanOn,
                                onToggleAdhan = {
                                    onTogglePrayerAdhan(
                                        item.key,
                                        !state.settings.isPrayerAdhanEnabled(item.key)
                                    )
                                }
                            )
                            if (index < state.prayerItems.lastIndex) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f),
                                    modifier = Modifier.padding(horizontal = 14.dp)
                                )
                            }
                        }
                    }
                }
            }

            item {
                PrayerQuickActionRow(
                    readToday = state.settings.khatmahReadTodayPages,
                    dailyTarget = state.settings.khatmahDailyTargetPages,
                    tasbihTotal = state.settings.tasbihTotalCount,
                    onOpenKhatmah = onOpenKhatmah,
                    onOpenTasbih = onOpenTasbih
                )
            }

            if (state.isFridayToday) {
                item {
                    PrayerFridayKahfBanner(onOpenSurahAlKahf = onOpenSurahAlKahf)
                }
            }

            item {
                DailyVerseCard(
                    verse = verseOfToday,
                    patternStyle = patternStyle,
                    onReadInMushaf = { onOpenMushafPage(verseOfToday.mushafPage) }
                )
            }

            if (occasions.isNotEmpty()) {
                item {
                    ReligiousOccasionsSection(
                        occasions = occasions,
                        expanded = showAllOccasions,
                        onToggleExpanded = { showAllOccasions = !showAllOccasions }
                    )
                }
            }
        }
    }

    if (showCityDialog) {
        LocationPickerDialog(
            state = state,
            onDismiss = { showCityDialog = false },
            onRequestGps = onRequestGps,
            onSelectCity = onSelectCity,
            onSearchQueryChange = onSearchLocationQuery,
            onSelectCustomLocation = onSelectCustomLocation
        )
    }

    if (showMuezzinDialog) {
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
            onDismiss = { showMuezzinDialog = false }
        )
    }

    state.pendingConfirmDownloadMuezzin?.let { pendingInfo ->
        MuezzinDownloadConfirmDialog(
            info = pendingInfo,
            onConfirm = {
                onConfirmDownloadMuezzin()
                showMuezzinDialog = false
            },
            onDismiss = onDismissConfirmDownloadMuezzin
        )
    }
}

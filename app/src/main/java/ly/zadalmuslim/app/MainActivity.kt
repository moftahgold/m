package ly.zadalmuslim.app

import android.app.Activity
import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ly.zadalmuslim.app.model.AppThemePreset
import ly.zadalmuslim.app.model.IslamicPatternStyle
import ly.zadalmuslim.app.model.NusukTab
import ly.zadalmuslim.app.nativealarm.PermissionHelper
import ly.zadalmuslim.app.ui.components.IslamicPatternCanvas
import ly.zadalmuslim.app.ui.components.PermissionsOnboardingDialog
import ly.zadalmuslim.app.ui.screens.AdhkarScreen
import ly.zadalmuslim.app.ui.screens.MushafScreen
import ly.zadalmuslim.app.ui.screens.PrayerScreen
import ly.zadalmuslim.app.ui.screens.QiblaScreen
import ly.zadalmuslim.app.ui.screens.SettingsScreen
import ly.zadalmuslim.app.ui.screens.TasbihScreen
import ly.zadalmuslim.app.ui.theme.NusukTheme
import ly.zadalmuslim.app.viewmodel.NusukViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: NusukViewModel by viewModels {
        (application as ZadApplication).container.nusukViewModelFactory(application)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        viewModel.handleIncomingAdhkarIntent(intent?.getStringExtra(EXTRA_OPEN_ADHKAR))
        viewModel.handleIncomingMushafIntent(intent?.getIntExtra(EXTRA_OPEN_MUSHAF_PAGE, -1) ?: -1)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val preset = AppThemePreset.fromId(state.settings.themePresetId)
            val pattern = IslamicPatternStyle.fromId(state.settings.patternStyleId)
            val context = LocalContext.current
            val lifecycleOwner = LocalLifecycleOwner.current
            val snackbarHostState = remember { SnackbarHostState() }

            val locationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { grants ->
                val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                    grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
                viewModel.onLocationPermissionResult(granted)
            }

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) {
                viewModel.refreshPermissionAudit()
            }

            // Permissions are requested strictly on demand when the user uses Location,
            // enables Adhan/notifications, Adhkar bubble overlay, or full-screen Adhan.

            // Refresh permissions audit & compass state on resume/pause
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> {
                            viewModel.refreshPermissionAudit()
                            viewModel.restorePendingAdhkarBubbleIfNeeded()
                            if (viewModel.uiState.value.currentTab == NusukTab.QIBLA) {
                                viewModel.setCompassActive(true)
                            }
                        }
                        Lifecycle.Event.ON_PAUSE -> {
                            viewModel.setCompassActive(false)
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            LaunchedEffect(state.snackbarMessage) {
                val msg = state.snackbarMessage
                if (!msg.isNullOrBlank()) {
                    snackbarHostState.showSnackbar(msg)
                    viewModel.clearSnackbar()
                }
            }

            val isImmersiveMushaf = state.currentTab == NusukTab.MUSHAF && state.isMushafFullscreen && !state.showTasbihStandalone
            val hideBottomBar = isImmersiveMushaf || state.showTasbihStandalone
            val view = LocalView.current

            DisposableEffect(isImmersiveMushaf, view) {
                val window = (view.context as? Activity)?.window
                if (window != null) {
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    if (isImmersiveMushaf) {
                        controller.hide(WindowInsetsCompat.Type.systemBars())
                    } else {
                        controller.show(WindowInsetsCompat.Type.systemBars())
                    }
                }
                onDispose {
                    if (isImmersiveMushaf && window != null) {
                        WindowCompat.getInsetsController(window, view)
                            .show(WindowInsetsCompat.Type.systemBars())
                    }
                }
            }

            BackHandler(enabled = state.currentTab != NusukTab.PRAYER && !isImmersiveMushaf && !state.showTasbihStandalone) {
                viewModel.selectTab(NusukTab.PRAYER)
            }

            BackHandler(enabled = isImmersiveMushaf) {
                viewModel.setMushafFullscreen(false)
            }

            BackHandler(enabled = state.showTasbihStandalone) {
                viewModel.closeTasbihScreen()
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                NusukTheme(preset = preset, darkTheme = state.settings.isDarkMode) {
                    Scaffold(
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        snackbarHost = {
                            SnackbarHost(
                                hostState = snackbarHostState,
                                modifier = Modifier.padding(bottom = if (hideBottomBar) 16.dp else 86.dp)
                            )
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background)
                                .padding(innerPadding)
                        ) {
                            IslamicPatternCanvas(
                                style = pattern,
                                color = MaterialTheme.colorScheme.primary,
                                alpha = if (state.settings.isDarkMode) 0.06f else 0.045f,
                                modifier = Modifier.fillMaxSize()
                            )

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(if (isImmersiveMushaf) Modifier else Modifier.statusBarsPadding())
                                    .then(if (state.showTasbihStandalone) Modifier.navigationBarsPadding() else Modifier)
                            ) {
                                if (state.showTasbihStandalone) {
                                    TasbihScreen(
                                        state = state,
                                        onBack = viewModel::closeTasbihScreen,
                                        onIncrement = viewModel::incrementTasbih,
                                        onDecrement = viewModel::decrementTasbih,
                                        onResetCurrent = viewModel::resetTasbih,
                                        onResetTotal = viewModel::resetTasbihTotal,
                                        onSelectPhrase = viewModel::selectTasbihPhrase,
                                        onSelectTarget = viewModel::setTasbihTarget,
                                        onToggleVibrateOnTap = viewModel::setTasbihVibrateOnTap,
                                        onToggleVibrateOnTarget = viewModel::setTasbihVibrateOnTarget
                                    )
                                } else {
                                Crossfade(
                                    targetState = state.currentTab,
                                    label = "main_tab_crossfade"
                                ) { tab ->
                                    when (tab) {
                                        NusukTab.PRAYER -> PrayerScreen(
                                            state = state,
                                            onSelectCity = viewModel::selectCity,
                                            onSearchLocationQuery = viewModel::updateLocationSearchQuery,
                                            onSelectCustomLocation = viewModel::selectCustomLocation,
                                            onRequestGps = {
                                                if (!state.permissionAudit.locationGranted) {
                                                    locationPermissionLauncher.launch(
                                                        arrayOf(
                                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                                        )
                                                    )
                                                } else {
                                                    viewModel.requestGpsLocation()
                                                }
                                            },
                                            onToggleTimeFormat = viewModel::toggle24HourFormat,
                                            onRefresh = viewModel::refreshPrayerTimes,
                                            onToggleAdhanPreview = { viewModel.toggleMuezzinPreview() },
                                            onToggleMuezzinPreview = { id -> viewModel.toggleMuezzinPreview(id) },
                                            onStopAdhanPreview = viewModel::stopMuezzinPreview,
                                            onSelectMuezzin = viewModel::selectMuezzin,
                                            onTogglePrayerAdhan = viewModel::setPrayerAdhanEnabled,
                                            onOpenSurahAlKahf = viewModel::openSurahAlKahf,
                                            onOpenMushafPage = viewModel::handleIncomingMushafIntent,
                                            onOpenKhatmah = { viewModel.selectTab(NusukTab.MUSHAF) },
                                            onOpenTasbih = viewModel::openTasbihScreen,
                                            onOpenPermissionsDialog = viewModel::openPermissionsDialog,
                                            onFixNextMissingPermission = {
                                                val audit = state.permissionAudit
                                                when {
                                                    !audit.notificationsGranted -> {
                                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                                        } else {
                                                            PermissionHelper.openAppNotificationSettings(context)
                                                        }
                                                    }
                                                    !audit.exactAlarmGranted -> PermissionHelper.openExactAlarmSettings(context)
                                                    !audit.fullScreenIntentGranted -> PermissionHelper.openFullScreenIntentSettings(context)
                                                    !audit.batteryOptimizationExempt -> PermissionHelper.openBatteryOptimizationSettings(context)
                                                    state.settings.adhkarBubbleEnabled && !audit.overlayGranted -> PermissionHelper.openOverlaySettings(context)
                                                    else -> viewModel.openPermissionsDialog()
                                                }
                                            },
                                            onOpenAlarmDiagnostics = { viewModel.selectTab(NusukTab.SETTINGS) }
                                        )

                                        NusukTab.MUSHAF -> MushafScreen(
                                            state = state,
                                            onGoToPage = viewModel::goToMushafPage,
                                            onSaveBookmark = viewModel::saveBookmarkCurrentPage,
                                            onGoToBookmark = viewModel::goToBookmarkedPage,
                                            onSearchQueryChange = viewModel::updateSurahSearch,
                                            onTogglePageAudio = viewModel::togglePageAudioPlayback,
                                            onMarkPageRead = viewModel::markCurrentMushafPageRead,
                                            onSetKhatmahTargetDays = viewModel::setKhatmahTargetDays,
                                            onResetKhatmah = viewModel::resetKhatmahProgress,
                                            onToggleFullscreen = viewModel::toggleMushafFullscreen,
                                            onOpenSurahInReader = viewModel::openSurahInReader,
                                            onSaveReaderProgress = viewModel::saveReaderProgress,
                                            onToggleAyahBookmark = viewModel::toggleAyahBookmark,
                                            onDeleteAyahBookmark = viewModel::removeBookmarkById,
                                            onSetQuranFontSize = viewModel::setQuranFontSize,
                                            onSetQuranFontFamily = viewModel::setQuranFontFamily,
                                            onToggleSurahRecitation = viewModel::toggleSurahRecitation,
                                            onDownloadSurahRecitation = viewModel::downloadSurahRecitation,
                                            onPauseSurahRecitationDownload = viewModel::pauseSurahRecitationDownload,
                                            onDeleteSurahRecitation = viewModel::deleteSurahRecitation,
                                            onDeleteAllSurahRecitations = viewModel::deleteAllSurahRecitations,
                                            onSetShowMushafStorage = viewModel::setShowMushafStorage
                                        )

                                        NusukTab.QIBLA -> QiblaScreen(
                                            state = state,
                                            onRefreshGps = {
                                                if (!state.permissionAudit.locationGranted) {
                                                    locationPermissionLauncher.launch(
                                                        arrayOf(
                                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                                        )
                                                    )
                                                } else {
                                                    viewModel.requestGpsLocation()
                                                }
                                            },
                                            onSelectCity = viewModel::selectCity,
                                            onSearchLocationQuery = viewModel::updateLocationSearchQuery,
                                            onSelectCustomLocation = viewModel::selectCustomLocation,
                                            onSelectMosqueRadius = viewModel::setMosqueSearchRadius,
                                            onRefreshMosques = viewModel::searchNearbyMosques,
                                            onClearSavedLocation = viewModel::clearSavedLocation,
                                            onUseSavedLocation = viewModel::useSavedLocationForQibla
                                        )

                                        NusukTab.ADHKAR -> AdhkarScreen(
                                            state = state,
                                            onSelectCategory = viewModel::selectAdhkarCategory,
                                            onDecrementDhikr = viewModel::decrementDhikr,
                                            onResetCategory = viewModel::resetAdhkarCategory,
                                            onIncrementTasbih = viewModel::incrementTasbih,
                                            onDecrementTasbih = viewModel::decrementTasbih,
                                            onResetTasbih = viewModel::resetTasbih,
                                            onResetTasbihTotal = viewModel::resetTasbihTotal,
                                            onSelectTasbihPhrase = viewModel::selectTasbihPhrase,
                                            onSelectTasbihTarget = viewModel::setTasbihTarget,
                                            onToggleTasbihVibrateTap = viewModel::setTasbihVibrateOnTap,
                                            onToggleTasbihVibrateTarget = viewModel::setTasbihVibrateOnTarget,
                                            onOpenSurahAlKahf = viewModel::openSurahAlKahf
                                        )

                                        NusukTab.SETTINGS -> SettingsScreen(
                                            state = state,
                                            onOpenPermissionsDialog = viewModel::openPermissionsDialog,
                                            onSendPermissionGuides = viewModel::sendPermissionGuideNotificationsNow,
                                            onTestOverlayBubble = viewModel::triggerFloatingBubbleTest,
                                            onTestFullScreenAdhan = viewModel::launchFullScreenAdhanPreview,
                                            onTestRealAdhan5s = viewModel::scheduleRealSystemAdhanTest5s,
                                            onTestAllAdhans = viewModel::scheduleTestAllAdhans,
                                            onTestAllAdhansWithRebootRestore = viewModel::scheduleTestAllAdhansWithRebootRestore,
                                            onRefreshAdhanLogs = viewModel::refreshAdhanLogs,
                                            onClearAdhanLogs = viewModel::clearAdhanLogs,
                                            onTestRealBubble5s = { viewModel.scheduleRealSystemBubbleTest5s("morning") },
                                            onSelectThemePreset = viewModel::selectThemePreset,
                                            onSelectPatternStyle = viewModel::selectPatternStyle,
                                            onSetDarkMode = viewModel::setDarkMode,
                                            onSet24Hour = viewModel::set24HourFormat,
                                            onSetAutoAdhan = { enabled ->
                                                viewModel.setAutoAdhanEnabled(enabled)
                                                if (enabled && !state.permissionAudit.notificationsGranted &&
                                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                                                ) {
                                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                                }
                                            },
                                            onSetPrayerAdhanEnabled = viewModel::setPrayerAdhanEnabled,
                                            onSetPreReminderMinutes = viewModel::setPrayerPreReminderMinutes,
                                            onSetFridayKahfReminder = viewModel::setFridayKahfReminderEnabled,
                                            onSetAdhkarBubble = { enabled ->
                                                viewModel.setAdhankrBubbleEnabled(enabled)
                                                if (enabled && !state.permissionAudit.overlayGranted) {
                                                    PermissionHelper.openOverlaySettings(context)
                                                }
                                            },
                                            onSelectMuezzin = viewModel::selectMuezzin,
                                            onToggleMuezzinPreview = { id -> viewModel.toggleMuezzinPreview(id) },
                                            onSelectCalculationMethod = viewModel::selectCalculationMethod,
                                            onSelectAsrSchool = viewModel::setAsrSchool,
                                            onSetHijriOffsetDays = viewModel::setHijriOffsetDays,
                                            onSelectMushafEdition = viewModel::selectMushafEdition,
                                            onSelectQari = viewModel::selectQari,
                                            onOpenBatteryOptimization = {
                                                PermissionHelper.openBatteryOptimizationSettings(context)
                                            },
                                            onOpenOemAutoStart = {
                                                PermissionHelper.openOemAutoStartSettings(context)
                                            },
                                            onOpenXiaomiPopupPermissions = {
                                                PermissionHelper.openXiaomiBackgroundPopupPermissions(context)
                                            },
                                            onAdjustPrayerOffset = viewModel::adjustPrayerTimeOffset,
                                            onResetSinglePrayerOffset = { key -> viewModel.setPrayerTimeOffset(key, 0) },
                                            onResetAllPrayerOffsets = viewModel::resetAllPrayerOffsets,
                                            onSetDownloadOnWifiOnly = viewModel::setDownloadOnWifiOnly,
                                            onDownloadMuezzin = viewModel::downloadMuezzin,
                                            onPauseMuezzinDownload = viewModel::pauseMuezzinDownload,
                                            onRetryMuezzinDownload = viewModel::retryMuezzinDownload,
                                            onDeleteMuezzinAudio = viewModel::deleteMuezzinAudio,
                                            onDeleteAllMuezzinAudio = viewModel::deleteAllMuezzinAudio
                                        )
                                    }
                                }
                                }
                            }

                            // Floating Pill Bottom Navigation Bar (hidden in Mushaf fullscreen or standalone Tasbih)
                            AnimatedVisibility(
                                visible = !hideBottomBar,
                                enter = fadeIn() + slideInVertically { it },
                                exit = fadeOut() + slideOutVertically { it },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                NusukFloatingBottomBar(
                                    currentTab = state.currentTab,
                                    onSelectTab = viewModel::selectTab
                                )
                            }
                        }
                    }

                    if (state.showPermissionsOnboardingDialog) {
                        PermissionsOnboardingDialog(
                            audit = state.permissionAudit,
                            onRequestNotifications = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    PermissionHelper.openAppNotificationSettings(context)
                                }
                            },
                            onRequestLocation = {
                                locationPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            },
                            onOpenOverlaySettings = {
                                PermissionHelper.openOverlaySettings(context)
                            },
                            onOpenExactAlarmSettings = {
                                PermissionHelper.openExactAlarmSettings(context)
                            },
                            onOpenFullScreenIntentSettings = {
                                PermissionHelper.openFullScreenIntentSettings(context)
                            },
                            onOpenBatterySettings = {
                                PermissionHelper.openBatteryOptimizationSettings(context)
                            },
                            onOpenOemAutoStart = {
                                PermissionHelper.openOemAutoStartSettings(context)
                            },
                            onOpenXiaomiPopupPermissions = {
                                PermissionHelper.openXiaomiBackgroundPopupPermissions(context)
                            },
                            onSendGuideNotifications = viewModel::sendPermissionGuideNotificationsNow,
                            onDismiss = viewModel::dismissPermissionsDialog
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleIncomingAdhkarIntent(intent.getStringExtra(EXTRA_OPEN_ADHKAR))
        viewModel.handleIncomingMushafIntent(intent.getIntExtra(EXTRA_OPEN_MUSHAF_PAGE, -1))
    }

    companion object {
        const val EXTRA_OPEN_ADHKAR = "extra_open_adhkar"
        const val EXTRA_OPEN_MUSHAF_PAGE = "extra_open_mushaf_page"
    }
}

@Composable
private fun NusukFloatingBottomBar(
    currentTab: NusukTab,
    onSelectTab: (NusukTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            NusukTab.entries.forEach { tab ->
                val selected = currentTab == tab
                val icon: ImageVector = when (tab) {
                    NusukTab.PRAYER -> Icons.Rounded.Mosque
                    NusukTab.MUSHAF -> Icons.Rounded.MenuBook
                    NusukTab.QIBLA -> Icons.Rounded.Explore
                    NusukTab.ADHKAR -> Icons.Rounded.AutoAwesome
                    NusukTab.SETTINGS -> Icons.Rounded.Tune
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                        )
                        .clickable { onSelectTab(tab) }
                        .testTag("nav_tab_${tab.name.lowercase()}")
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = tab.labelAr,
                        tint = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = tab.labelAr,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}

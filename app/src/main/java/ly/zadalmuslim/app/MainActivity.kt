package ly.zadalmuslim.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.app.ActivityCompat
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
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
import ly.zadalmuslim.app.data.mosque.MosqueNavigationHelper
import ly.zadalmuslim.app.model.AppThemePreset
import ly.zadalmuslim.app.model.IslamicPatternStyle
import ly.zadalmuslim.app.model.NusukTab
import ly.zadalmuslim.app.nativealarm.AlarmScheduler
import ly.zadalmuslim.app.nativealarm.PermissionHelper
import ly.zadalmuslim.app.ui.components.IslamicPatternCanvas
import ly.zadalmuslim.app.ui.components.LocationServiceOffDialog
import ly.zadalmuslim.app.ui.components.MissingMuezzinTestDialog
import ly.zadalmuslim.app.ui.components.NusukFloatingBottomBar
import ly.zadalmuslim.app.ui.components.OemBatteryGuideDialog
import ly.zadalmuslim.app.ui.components.PermissionsOnboardingDialog
import ly.zadalmuslim.app.ui.screens.AdhkarScreen
import ly.zadalmuslim.app.ui.screens.MushafScreen
import ly.zadalmuslim.app.ui.screens.PrayerScreen
import ly.zadalmuslim.app.ui.screens.QiblaScreen
import ly.zadalmuslim.app.ui.screens.SettingsScreen
import ly.zadalmuslim.app.ui.screens.TasbihScreen
import ly.zadalmuslim.app.ui.theme.NusukTheme
import ly.zadalmuslim.app.viewmodel.MosquesViewModel
import ly.zadalmuslim.app.viewmodel.NusukUiState
import ly.zadalmuslim.app.viewmodel.NusukViewModel
import ly.zadalmuslim.app.viewmodel.PrayerViewModel
import ly.zadalmuslim.app.viewmodel.QiblaViewModel
import ly.zadalmuslim.app.viewmodel.QuranViewModel
import ly.zadalmuslim.app.viewmodel.SettingsViewModel
import ly.zadalmuslim.app.viewmodel.TasbihViewModel

class MainActivity : ComponentActivity() {

    private val appContainer get() = (application as ZadApplication).container

    private val navViewModel: NusukViewModel by viewModels {
        appContainer.nusukViewModelFactory(application, createDelegates = false)
    }
    private val prayerViewModel: PrayerViewModel by viewModels { appContainer.prayerViewModelFactory() }
    private val quranViewModel: QuranViewModel by viewModels { appContainer.quranViewModelFactory() }
    private val settingsViewModel: SettingsViewModel by viewModels { appContainer.settingsViewModelFactory() }
    private val qiblaViewModel: QiblaViewModel by viewModels { appContainer.qiblaViewModelFactory() }
    private val mosquesViewModel: MosquesViewModel by viewModels { appContainer.mosquesViewModelFactory() }
    private val tasbihViewModel: TasbihViewModel by viewModels { appContainer.tasbihViewModelFactory() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        dispatchIncomingIntent(intent)

        setContent {
            val navState by navViewModel.navState.collectAsStateWithLifecycle()
            val settingsSnapshot by appContainer.settingsRepository.settings.collectAsStateWithLifecycle()
            val prayerState by prayerViewModel.uiState.collectAsStateWithLifecycle()
            val quranState by quranViewModel.uiState.collectAsStateWithLifecycle()
            val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()
            val qiblaState by qiblaViewModel.uiState.collectAsStateWithLifecycle()
            val mosquesState by mosquesViewModel.uiState.collectAsStateWithLifecycle()
            val tasbihState by tasbihViewModel.uiState.collectAsStateWithLifecycle()

            val state = remember(
                navState,
                settingsSnapshot,
                prayerState,
                quranState,
                settingsState,
                qiblaState,
                mosquesState,
                tasbihState
            ) {
                NusukUiState.combine(
                    currentTab = navState.currentTab,
                    isMushafFullscreen = navState.isMushafFullscreen,
                    showTasbihStandalone = navState.showTasbihStandalone,
                    settings = settingsSnapshot,
                    prayer = prayerState,
                    quran = quranState,
                    settingsUi = settingsState,
                    qibla = qiblaState,
                    mosques = mosquesState,
                    tasbih = tasbihState,
                    snackbarMessage = navState.snackbarMessage
                )
            }

            val preset = AppThemePreset.fromId(settingsSnapshot.themePresetId)
            val pattern = IslamicPatternStyle.fromId(settingsSnapshot.patternStyleId)
            val context = LocalContext.current
            val lifecycleOwner = LocalLifecycleOwner.current
            val snackbarHostState = remember { SnackbarHostState() }

            LaunchedEffect(navState.pendingAdhkarCategory) {
                val category = navState.pendingAdhkarCategory ?: return@LaunchedEffect
                tasbihViewModel.selectAdhkarCategory(category)
                navViewModel.consumePendingAdhkarCategory()
            }

            val locationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { grants ->
                val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                    grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
                val shouldShowRationale = if (!granted) {
                    (context as? Activity)?.let { activity ->
                        ActivityCompat.shouldShowRequestPermissionRationale(
                            activity, Manifest.permission.ACCESS_FINE_LOCATION
                        ) || ActivityCompat.shouldShowRequestPermissionRationale(
                            activity, Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    } ?: true
                } else {
                    true
                }
                mosquesViewModel.onLocationPermissionResult(granted, shouldShowRationale)
            }

            val locationSettingsLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartIntentSenderForResult()
            ) { result ->
                mosquesViewModel.onLocationSettingsResolutionResult(
                    approved = result.resultCode == Activity.RESULT_OK
                )
            }

            LaunchedEffect(mosquesState.permissionRequestTrigger) {
                if (mosquesState.permissionRequestTrigger > 0) {
                    locationPermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                }
            }

            LaunchedEffect(mosquesState.locationResolutionRequest?.id) {
                val req = mosquesState.locationResolutionRequest ?: return@LaunchedEffect
                val launched = runCatching {
                    locationSettingsLauncher.launch(
                        IntentSenderRequest.Builder(req.intentSender).build()
                    )
                }.isSuccess
                if (!launched) {
                    mosquesViewModel.consumeLocationResolutionRequest()
                    mosquesViewModel.markOpenedLocationSettings()
                    PermissionHelper.openLocationSourceSettings(context)
                }
            }

            LaunchedEffect(mosquesState.openMapsRequestTrigger) {
                if (mosquesState.openMapsRequestTrigger > 0) {
                    mosquesViewModel.consumeOpenMapsRequest()
                    val saved = mosquesState.locationState.lastValidLocation
                    val lat = if (settingsSnapshot.isGpsActive) settingsSnapshot.latitude else saved?.latitude ?: settingsSnapshot.latitude
                    val lon = if (settingsSnapshot.isGpsActive) settingsSnapshot.longitude else saved?.longitude ?: settingsSnapshot.longitude
                    val opened = MosqueNavigationHelper.openNearbyMosquesInGoogleMaps(context, lat, lon)
                    if (!opened) {
                        mosquesViewModel.setMapsError(context.getString(R.string.mosques_no_maps_app))
                    } else {
                        mosquesViewModel.setMapsError(null)
                    }
                }
            }

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) {
                settingsViewModel.refreshPermissionAudit()
                prayerViewModel.updateAlarmDiagnostics()
            }

            // Permissions are requested strictly on demand when the user uses Location,
            // enables Adhan/notifications, Adhkar bubble overlay, or full-screen Adhan.

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_START -> {
                            runCatching { AlarmScheduler.rescheduleAll(context) }
                        }
                        Lifecycle.Event.ON_RESUME -> {
                            settingsViewModel.refreshPermissionAudit()
                            prayerViewModel.updateAlarmDiagnostics()
                            navViewModel.restorePendingAdhkarBubbleIfNeeded()
                            mosquesViewModel.onAppResumed()
                            if (navViewModel.navState.value.currentTab == NusukTab.QIBLA &&
                                !navViewModel.navState.value.showTasbihStandalone
                            ) {
                                qiblaViewModel.setCompassActive(true)
                            }
                        }
                        Lifecycle.Event.ON_PAUSE -> {
                            qiblaViewModel.setCompassActive(false)
                            settingsViewModel.stopMuezzinPreview()
                        }
                        Lifecycle.Event.ON_STOP -> {
                            settingsViewModel.stopMuezzinPreview()
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            LaunchedEffect(navState.currentTab, navState.showTasbihStandalone) {
                val active = navState.currentTab == NusukTab.QIBLA && !navState.showTasbihStandalone
                qiblaViewModel.setCompassActive(active)
            }

            val clearAllSnackbars: () -> Unit = {
                navViewModel.clearSnackbar()
                prayerViewModel.clearSnackbar()
                quranViewModel.clearSnackbar()
                settingsViewModel.clearSnackbar()
                mosquesViewModel.clearSnackbar()
                tasbihViewModel.clearSnackbar()
            }

            LaunchedEffect(state.snackbarMessage) {
                val msg = state.snackbarMessage
                if (!msg.isNullOrBlank()) {
                    snackbarHostState.showSnackbar(msg)
                    clearAllSnackbars()
                }
            }

            val isImmersiveMushaf = navState.currentTab == NusukTab.MUSHAF &&
                navState.isMushafFullscreen &&
                !navState.showTasbihStandalone
            val hideBottomBar = isImmersiveMushaf || navState.showTasbihStandalone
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

            BackHandler(
                enabled = navState.currentTab != NusukTab.PRAYER &&
                    !isImmersiveMushaf &&
                    !navState.showTasbihStandalone
            ) {
                navViewModel.selectTab(NusukTab.PRAYER)
            }

            BackHandler(enabled = isImmersiveMushaf) {
                navViewModel.setMushafFullscreen(false)
            }

            BackHandler(enabled = navState.showTasbihStandalone) {
                navViewModel.closeTasbihScreen()
            }

            val openMushafPage: (Int) -> Unit = { page ->
                if (page in 1..604) {
                    quranViewModel.goToMushafPage(page)
                    navViewModel.selectTab(NusukTab.MUSHAF)
                }
            }
            val openSurahAlKahf: () -> Unit = { openMushafPage(293) }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                NusukTheme(preset = preset, darkTheme = settingsSnapshot.isDarkMode) {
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
                                alpha = if (settingsSnapshot.isDarkMode) 0.06f else 0.045f,
                                modifier = Modifier.fillMaxSize()
                            )

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(if (isImmersiveMushaf) Modifier else Modifier.statusBarsPadding())
                                    .then(if (navState.showTasbihStandalone) Modifier.navigationBarsPadding() else Modifier)
                            ) {
                                if (navState.showTasbihStandalone) {
                                    TasbihScreen(
                                        state = state,
                                        onBack = navViewModel::closeTasbihScreen,
                                        onIncrement = tasbihViewModel::incrementTasbih,
                                        onDecrement = tasbihViewModel::decrementTasbih,
                                        onResetCurrent = tasbihViewModel::resetTasbih,
                                        onResetTotal = tasbihViewModel::resetTasbihTotal,
                                        onSelectPhrase = tasbihViewModel::selectTasbihPhrase,
                                        onSelectTarget = tasbihViewModel::setTasbihTarget,
                                        onToggleVibrateOnTap = tasbihViewModel::setTasbihVibrateOnTap,
                                        onToggleVibrateOnTarget = tasbihViewModel::setTasbihVibrateOnTarget
                                    )
                                } else {
                                    Crossfade(
                                        targetState = navState.currentTab,
                                        label = "main_tab_crossfade"
                                    ) { tab ->
                                        when (tab) {
                                            NusukTab.PRAYER -> PrayerScreen(
                                                state = state,
                                                onSelectCity = mosquesViewModel::selectCity,
                                                onSearchLocationQuery = mosquesViewModel::updateLocationSearchQuery,
                                                onSelectCustomLocation = mosquesViewModel::selectCustomLocation,
                                                onRequestGps = {
                                                    if (!settingsState.permissionAudit.locationGranted) {
                                                        locationPermissionLauncher.launch(
                                                            arrayOf(
                                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                                            )
                                                        )
                                                    } else {
                                                        mosquesViewModel.requestGpsLocation()
                                                    }
                                                },
                                                onOpenAppSettings = {
                                                    PermissionHelper.openAppDetailsSettings(context)
                                                },
                                                onToggleTimeFormat = settingsViewModel::toggle24HourFormat,
                                                onRefresh = prayerViewModel::refreshPrayerTimes,
                                                onToggleAdhanPreview = { settingsViewModel.toggleMuezzinPreview() },
                                                onToggleMuezzinPreview = { id -> settingsViewModel.toggleMuezzinPreview(id) },
                                                onStopAdhanPreview = settingsViewModel::stopMuezzinPreview,
                                                onSelectMuezzin = settingsViewModel::selectMuezzin,
                                                onTapMuezzinForPreview = settingsViewModel::tapMuezzinForPreview,
                                                onConfirmMuezzin = settingsViewModel::requestConfirmMuezzin,
                                                onConfirmDownloadMuezzin = settingsViewModel::confirmPendingMuezzinDownload,
                                                onDismissConfirmDownloadMuezzin = settingsViewModel::dismissPendingMuezzinDownload,
                                                onTogglePrayerAdhan = prayerViewModel::setPrayerAdhanEnabled,
                                                onOpenSurahAlKahf = openSurahAlKahf,
                                                onOpenMushafPage = openMushafPage,
                                                onOpenKhatmah = { navViewModel.selectTab(NusukTab.MUSHAF) },
                                                onOpenTasbih = navViewModel::openTasbihScreen,
                                                onOpenPermissionsDialog = settingsViewModel::openPermissionsDialog,
                                                onFixNextMissingPermission = {
                                                    val audit = settingsState.permissionAudit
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
                                                        settingsSnapshot.adhkarBubbleEnabled && !audit.overlayGranted ->
                                                            PermissionHelper.openOverlaySettings(context)
                                                        else -> settingsViewModel.openPermissionsDialog()
                                                    }
                                                },
                                                onOpenAlarmDiagnostics = { navViewModel.selectTab(NusukTab.SETTINGS) },
                                                onDownloadMuezzin = { id ->
                                                    settingsViewModel.downloadMuezzin(id, autoSetDefaultWhenDone = true)
                                                },
                                                onRetryMuezzinDownload = { id ->
                                                    settingsViewModel.downloadMuezzin(id, autoSetDefaultWhenDone = true)
                                                }
                                            )

                                            NusukTab.MUSHAF -> MushafScreen(
                                                state = state,
                                                onGoToPage = quranViewModel::goToMushafPage,
                                                onSaveBookmark = quranViewModel::saveBookmarkCurrentPage,
                                                onGoToBookmark = quranViewModel::goToBookmarkedPage,
                                                onSearchQueryChange = quranViewModel::updateSurahSearch,
                                                onTogglePageAudio = quranViewModel::togglePageAudioPlayback,
                                                onMarkPageRead = quranViewModel::markCurrentMushafPageRead,
                                                onSetKhatmahTargetDays = quranViewModel::setKhatmahTargetDays,
                                                onResetKhatmah = quranViewModel::resetKhatmahProgress,
                                                onToggleFullscreen = navViewModel::toggleMushafFullscreen,
                                                onOpenSurahInReader = quranViewModel::openSurahInReader,
                                                onSaveReaderProgress = quranViewModel::saveReaderProgress,
                                                onToggleAyahBookmark = quranViewModel::toggleAyahBookmark,
                                                onDeleteAyahBookmark = quranViewModel::removeBookmarkById,
                                                onSetQuranFontSize = quranViewModel::setQuranFontSize,
                                                onSetQuranFontFamily = quranViewModel::setQuranFontFamily,
                                                onToggleSurahRecitation = quranViewModel::toggleSurahRecitation,
                                                onDownloadSurahRecitation = quranViewModel::downloadSurahRecitation,
                                                onPauseSurahRecitationDownload = quranViewModel::pauseSurahRecitationDownload,
                                                onDeleteSurahRecitation = quranViewModel::deleteSurahRecitation,
                                                onDeleteAllSurahRecitations = quranViewModel::deleteAllSurahRecitations,
                                                onSetShowMushafStorage = quranViewModel::setShowMushafStorage
                                            )

                                            NusukTab.QIBLA -> QiblaScreen(
                                                state = state,
                                                onRefreshGps = {
                                                    if (!settingsState.permissionAudit.locationGranted) {
                                                        locationPermissionLauncher.launch(
                                                            arrayOf(
                                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                                            )
                                                        )
                                                    } else {
                                                        mosquesViewModel.requestGpsLocation()
                                                    }
                                                },
                                                onSelectCity = mosquesViewModel::selectCity,
                                                onSearchLocationQuery = mosquesViewModel::updateLocationSearchQuery,
                                                onSelectCustomLocation = mosquesViewModel::selectCustomLocation,
                                                onOpenNearbyMosquesOnMap = mosquesViewModel::requestOpenNearbyMosquesOnMap,
                                                onClearSavedLocation = mosquesViewModel::clearSavedLocation,
                                                onUseSavedLocation = mosquesViewModel::useSavedLocationForQibla,
                                                onOpenAppSettings = {
                                                    PermissionHelper.openAppDetailsSettings(context)
                                                }
                                            )

                                            NusukTab.ADHKAR -> AdhkarScreen(
                                                state = state,
                                                onSelectCategory = tasbihViewModel::selectAdhkarCategory,
                                                onDecrementDhikr = tasbihViewModel::decrementDhikr,
                                                onResetCategory = tasbihViewModel::resetAdhkarCategory,
                                                onIncrementTasbih = tasbihViewModel::incrementTasbih,
                                                onDecrementTasbih = tasbihViewModel::decrementTasbih,
                                                onResetTasbih = tasbihViewModel::resetTasbih,
                                                onResetTasbihTotal = tasbihViewModel::resetTasbihTotal,
                                                onSelectTasbihPhrase = tasbihViewModel::selectTasbihPhrase,
                                                onSelectTasbihTarget = tasbihViewModel::setTasbihTarget,
                                                onToggleTasbihVibrateTap = tasbihViewModel::setTasbihVibrateOnTap,
                                                onToggleTasbihVibrateTarget = tasbihViewModel::setTasbihVibrateOnTarget,
                                                onOpenSurahAlKahf = openSurahAlKahf
                                            )

                                            NusukTab.SETTINGS -> SettingsScreen(
                                                state = state,
                                                onOpenPermissionsDialog = settingsViewModel::openPermissionsDialog,
                                                onSendPermissionGuides = settingsViewModel::sendPermissionGuideNotificationsNow,
                                                onTestOverlayBubble = prayerViewModel::triggerFloatingBubbleTest,
                                                onTestFullScreenAdhan = {
                                                    settingsViewModel.launchFullScreenAdhanPreview(prayerState.nextPrayerNameAr)
                                                },
                                                onTestRealAdhan5s = prayerViewModel::scheduleRealSystemAdhanTest5s,
                                                onTestAllAdhans = { prayerViewModel.scheduleTestAllAdhans(enableRebootRestore = false) },
                                                onTestAllAdhansWithRebootRestore = {
                                                    prayerViewModel.scheduleTestAllAdhans(enableRebootRestore = true)
                                                },
                                                onRefreshAdhanLogs = prayerViewModel::updateAlarmDiagnostics,
                                                onClearAdhanLogs = prayerViewModel::clearAdhanLogs,
                                                onTestRealBubble5s = { prayerViewModel.scheduleRealSystemBubbleTest5s("morning") },
                                                onSelectThemePreset = settingsViewModel::selectThemePreset,
                                                onSelectPatternStyle = settingsViewModel::selectPatternStyle,
                                                onSetDarkMode = settingsViewModel::setDarkMode,
                                                onSet24Hour = settingsViewModel::set24HourFormat,
                                                onSetAutoAdhan = { enabled ->
                                                    prayerViewModel.setAutoAdhanEnabled(enabled)
                                                    if (enabled) {
                                                        settingsViewModel.maybeShowOemGuideOnce()
                                                    }
                                                    if (enabled && !settingsState.permissionAudit.notificationsGranted &&
                                                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                                                    ) {
                                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                                    }
                                                },
                                                onSetPrayerAdhanEnabled = prayerViewModel::setPrayerAdhanEnabled,
                                                onSetPreReminderMinutes = prayerViewModel::setPrayerPreReminderMinutes,
                                                onSetFridayKahfReminder = prayerViewModel::setFridayKahfReminderEnabled,
                                                onSetAdhkarBubble = { enabled ->
                                                    prayerViewModel.setAdhkarBubbleEnabled(enabled)
                                                    if (enabled && !settingsState.permissionAudit.overlayGranted) {
                                                        PermissionHelper.openOverlaySettings(context)
                                                    }
                                                },
                                                onSelectMuezzin = settingsViewModel::selectMuezzin,
                                                onTapMuezzinForPreview = settingsViewModel::tapMuezzinForPreview,
                                                onConfirmMuezzin = settingsViewModel::requestConfirmMuezzin,
                                                onConfirmDownloadMuezzin = settingsViewModel::confirmPendingMuezzinDownload,
                                                onDismissConfirmDownloadMuezzin = settingsViewModel::dismissPendingMuezzinDownload,
                                                onToggleMuezzinPreview = { id -> settingsViewModel.toggleMuezzinPreview(id) },
                                                onSelectCalculationMethod = prayerViewModel::selectCalculationMethod,
                                                onSelectAsrSchool = prayerViewModel::setAsrSchool,
                                                onSetHijriOffsetDays = prayerViewModel::setHijriOffsetDays,
                                                onSelectMushafEdition = quranViewModel::selectMushafEdition,
                                                onSelectQari = quranViewModel::selectQari,
                                                onOpenBatteryOptimization = {
                                                    PermissionHelper.openBatteryOptimizationSettings(context)
                                                },
                                                onOpenOemAutoStart = {
                                                    PermissionHelper.openOemAutoStartSettings(context)
                                                },
                                                onOpenXiaomiPopupPermissions = {
                                                    PermissionHelper.openXiaomiBackgroundPopupPermissions(context)
                                                },
                                                onAdjustPrayerOffset = prayerViewModel::adjustPrayerTimeOffset,
                                                onResetSinglePrayerOffset = { key -> prayerViewModel.setPrayerTimeOffset(key, 0) },
                                                onResetAllPrayerOffsets = prayerViewModel::resetAllPrayerOffsets,
                                                onSetDownloadOnWifiOnly = settingsViewModel::setDownloadOnWifiOnly,
                                                onDownloadMuezzin = { id ->
                                                    settingsViewModel.downloadMuezzin(id, autoSetDefaultWhenDone = true)
                                                },
                                                onPauseMuezzinDownload = settingsViewModel::pauseMuezzinDownload,
                                                onRetryMuezzinDownload = { id ->
                                                    settingsViewModel.downloadMuezzin(id, autoSetDefaultWhenDone = true)
                                                },
                                                onDeleteMuezzinAudio = settingsViewModel::deleteMuezzinAudio,
                                                onDeleteAllMuezzinAudio = settingsViewModel::deleteAllMuezzinAudio,
                                                onStopAdhanPreview = settingsViewModel::stopMuezzinPreview,
                                                onOpenOemGuide = settingsViewModel::openOemGuideDialog,
                                                onSetAdhanAudioStream = settingsViewModel::setAdhanAudioStream
                                            )
                                        }
                                    }
                                }
                            }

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
                                    currentTab = navState.currentTab,
                                    onSelectTab = navViewModel::selectTab
                                )
                            }
                        }
                    }

                    if (settingsState.showPermissionsOnboardingDialog) {
                        PermissionsOnboardingDialog(
                            audit = settingsState.permissionAudit,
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
                            onSendGuideNotifications = settingsViewModel::sendPermissionGuideNotificationsNow,
                            onDismiss = settingsViewModel::dismissPermissionsDialog
                        )
                    }

                    if (mosquesState.showLocationServiceDialog) {
                        LocationServiceOffDialog(
                            onOpenLocationSettings = {
                                mosquesViewModel.markOpenedLocationSettings()
                                PermissionHelper.openLocationSourceSettings(context)
                            },
                            onDismiss = mosquesViewModel::dismissLocationServiceDialog
                        )
                    }

                    if (settingsState.showOemGuideDialog) {
                        OemBatteryGuideDialog(
                            onOpenBatteryOptimization = {
                                PermissionHelper.openBatteryOptimizationSettings(context)
                            },
                            onOpenOemAutoStart = {
                                PermissionHelper.openOemAutoStartSettings(context)
                            },
                            onOpenXiaomiPopupPermissions = {
                                PermissionHelper.openXiaomiBackgroundPopupPermissions(context)
                            },
                            onDismiss = settingsViewModel::dismissOemGuideDialog
                        )
                    }

                    prayerState.missingMuezzinTestPrompt?.let { prompt ->
                        MissingMuezzinTestDialog(
                            muezzinName = prompt.muezzinNameAr,
                            reasonLabel = prompt.reasonLabel,
                            onDismiss = prayerViewModel::dismissMissingMuezzinTestPrompt,
                            onDownload = {
                                settingsViewModel.downloadMuezzin(
                                    prompt.muezzinId,
                                    autoSetDefaultWhenDone = true
                                )
                                prayerViewModel.dismissMissingMuezzinTestPrompt()
                            },
                            onContinueWithDefault = prayerViewModel::proceedPendingAdhanTestWithDefault
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        dispatchIncomingIntent(intent)
    }

    private fun dispatchIncomingIntent(intent: Intent?) {
        val adhkarCategory = navViewModel.handleIncomingAdhkarIntent(intent?.getStringExtra(EXTRA_OPEN_ADHKAR))
        if (adhkarCategory != null) {
            tasbihViewModel.selectAdhkarCategory(adhkarCategory)
            navViewModel.consumePendingAdhkarCategory()
        }
        val pageExtra = intent?.getIntExtra(EXTRA_OPEN_MUSHAF_PAGE, -1) ?: -1
        if (pageExtra in 1..604) {
            quranViewModel.goToMushafPage(pageExtra)
            navViewModel.selectTab(NusukTab.MUSHAF)
        }
    }

    companion object {
        const val EXTRA_OPEN_ADHKAR = "extra_open_adhkar"
        const val EXTRA_OPEN_MUSHAF_PAGE = "extra_open_mushaf_page"
    }
}


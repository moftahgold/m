package com.example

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
import androidx.compose.animation.Crossfade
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AppThemePreset
import com.example.model.IslamicPatternStyle
import com.example.model.NusukTab
import com.example.nativealarm.PermissionHelper
import com.example.ui.components.IslamicPatternCanvas
import com.example.ui.components.PermissionsOnboardingDialog
import com.example.ui.screens.AdhkarScreen
import com.example.ui.screens.MushafScreen
import com.example.ui.screens.PrayerScreen
import com.example.ui.screens.QiblaScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.NusukTheme
import com.example.viewmodel.NusukViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: NusukViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        viewModel.handleIncomingAdhkarIntent(intent?.getStringExtra(EXTRA_OPEN_ADHKAR))

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val preset = AppThemePreset.fromId(state.settings.themePresetId)
            val pattern = IslamicPatternStyle.fromId(state.settings.patternStyleId)
            val context = LocalContext.current
            val lifecycleOwner = LocalLifecycleOwner.current
            val snackbarHostState = remember { SnackbarHostState() }

            val initialPermissionsLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) {
                viewModel.onFirstLaunchRuntimePermissionsHandled()
            }

            val locationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) {
                viewModel.refreshPermissionAudit()
                if (viewModel.uiState.value.permissionAudit.locationGranted) {
                    viewModel.requestGpsLocation()
                }
            }

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) {
                viewModel.refreshPermissionAudit()
            }

            // First-launch automatic permission request
            LaunchedEffect(Unit) {
                if (viewModel.shouldRequestInitialRuntimePermissions()) {
                    val perms = buildList {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        add(Manifest.permission.ACCESS_FINE_LOCATION)
                        add(Manifest.permission.ACCESS_COARSE_LOCATION)
                    }.toTypedArray()
                    initialPermissionsLauncher.launch(perms)
                }
            }

            // Refresh permissions audit & compass state on resume/pause
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> {
                            viewModel.refreshPermissionAudit()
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

            BackHandler(enabled = state.currentTab != NusukTab.PRAYER) {
                viewModel.selectTab(NusukTab.PRAYER)
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                NusukTheme(preset = preset, darkTheme = state.settings.isDarkMode) {
                    Scaffold(
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        snackbarHost = {
                            SnackbarHost(
                                hostState = snackbarHostState,
                                modifier = Modifier.padding(bottom = 86.dp)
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
                                    .statusBarsPadding()
                            ) {
                                Crossfade(
                                    targetState = state.currentTab,
                                    label = "main_tab_crossfade"
                                ) { tab ->
                                    when (tab) {
                                        NusukTab.PRAYER -> PrayerScreen(
                                            state = state,
                                            onSelectCity = viewModel::selectCity,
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
                                            onToggleAdhanPreview = viewModel::toggleMuezzinPreview,
                                            onLaunchFullScreenAdhan = viewModel::launchFullScreenAdhanPreview,
                                            onSelectMuezzin = viewModel::selectMuezzin
                                        )

                                        NusukTab.MUSHAF -> MushafScreen(
                                            state = state,
                                            onGoToPage = viewModel::goToMushafPage,
                                            onSaveBookmark = viewModel::saveBookmarkCurrentPage,
                                            onGoToBookmark = viewModel::goToBookmarkedPage,
                                            onSearchQueryChange = viewModel::updateSurahSearch,
                                            onTogglePageAudio = viewModel::togglePageAudioPlayback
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
                                            }
                                        )

                                        NusukTab.ADHKAR -> AdhkarScreen(
                                            state = state,
                                            onSelectCategory = viewModel::selectAdhkarCategory,
                                            onDecrementDhikr = viewModel::decrementDhikr,
                                            onResetCategory = viewModel::resetAdhkarCategory,
                                            onIncrementTasbih = viewModel::incrementTasbih,
                                            onResetTasbih = viewModel::resetTasbih,
                                            onSelectTasbihPhrase = viewModel::selectTasbihPhrase
                                        )

                                        NusukTab.SETTINGS -> SettingsScreen(
                                            state = state,
                                            onOpenPermissionsDialog = viewModel::openPermissionsDialog,
                                            onSendPermissionGuides = viewModel::sendPermissionGuideNotificationsNow,
                                            onTestOverlayBubble = viewModel::triggerFloatingBubbleTest,
                                            onTestFullScreenAdhan = viewModel::launchFullScreenAdhanPreview,
                                            onSelectThemePreset = viewModel::selectThemePreset,
                                            onSelectPatternStyle = viewModel::selectPatternStyle,
                                            onSetDarkMode = viewModel::setDarkMode,
                                            onSet24Hour = viewModel::set24HourFormat,
                                            onSetAutoAdhan = viewModel::setAutoAdhanEnabled,
                                            onSetAdhkarBubble = viewModel::setAdhankrBubbleEnabled,
                                            onSelectMuezzin = viewModel::selectMuezzin,
                                            onSelectCalculationMethod = viewModel::selectCalculationMethod,
                                            onSelectMushafEdition = viewModel::selectMushafEdition,
                                            onSelectQari = viewModel::selectQari
                                        )
                                    }
                                }
                            }

                            // Floating Pill Bottom Navigation Bar
                            NusukFloatingBottomBar(
                                currentTab = state.currentTab,
                                onSelectTab = viewModel::selectTab,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                            )
                        }
                    }

                    if (state.showPermissionsOnboardingDialog) {
                        PermissionsOnboardingDialog(
                            audit = state.permissionAudit,
                            onRequestNotifications = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    context.startActivity(PermissionHelper.appNotificationSettingsIntent(context))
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
                                context.startActivity(PermissionHelper.overlaySettingsIntent(context))
                            },
                            onOpenExactAlarmSettings = {
                                context.startActivity(PermissionHelper.exactAlarmSettingsIntent(context))
                            },
                            onOpenFullScreenIntentSettings = {
                                context.startActivity(PermissionHelper.fullScreenIntentSettings(context))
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
    }

    companion object {
        const val EXTRA_OPEN_ADHKAR = "extra_open_adhkar"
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

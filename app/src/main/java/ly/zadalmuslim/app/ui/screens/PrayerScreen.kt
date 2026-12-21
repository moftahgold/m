package ly.zadalmuslim.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.WbShade
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ly.zadalmuslim.app.data.DailyVerseItem
import ly.zadalmuslim.app.data.IslamicEventsCatalog
import ly.zadalmuslim.app.data.ReligiousOccasionItem
import ly.zadalmuslim.app.model.CityPreset
import ly.zadalmuslim.app.model.IslamicPatternStyle
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.model.PrayerUiItem
import ly.zadalmuslim.app.ui.components.IslamicPatternCanvas
import ly.zadalmuslim.app.ui.components.LocationPickerDialog
import ly.zadalmuslim.app.ui.theme.AmiriFontFamily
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
    onTogglePrayerAdhan: (PrayerKey, Boolean) -> Unit,
    onOpenSurahAlKahf: () -> Unit,
    onOpenMushafPage: (Int) -> Unit,
    onOpenKhatmah: () -> Unit,
    onOpenTasbih: () -> Unit,
    onOpenPermissionsDialog: () -> Unit = {},
    onFixNextMissingPermission: () -> Unit = onOpenPermissionsDialog,
    onOpenAlarmDiagnostics: () -> Unit = {}
) {
    var showCityDialog by remember { mutableStateOf(false) }
    var showMuezzinDialog by remember { mutableStateOf(false) }
    var showAllOccasions by remember { mutableStateOf(false) }

    val patternStyle = IslamicPatternStyle.fromId(state.settings.patternStyleId)
    val currentMuezzin = state.muezzinCatalog.firstOrNull { it.id == state.settings.muezzinId }
        ?: state.muezzinCatalog.firstOrNull()
        ?: NusukCatalog.muezzins.first()
    val verseOfToday = remember { IslamicEventsCatalog.verseOfToday() }
    val settingsTz = state.settings.resolvedTimeZone()
    val occasions = remember(state.hijriDate.day, state.hijriDate.monthAr, state.settings.hijriOffsetDays, settingsTz.id) {
        IslamicEventsCatalog.upcomingOccasions(
            hijriOffsetDays = state.settings.hijriOffsetDays,
            timeZone = settingsTz
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Compact Top Location & Format Controls
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = { showCityDialog = true },
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                        tonalElevation = 1.dp,
                        modifier = Modifier
                            .height(44.dp)
                            .testTag("prayer_city_picker_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocationOn,
                                contentDescription = "المدينة الحالية",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = state.settings.cityNameAr,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            onClick = onToggleTimeFormat,
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                            modifier = Modifier
                                .height(44.dp)
                                .testTag("prayer_time_format_toggle")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = "تبديل صيغة الوقت",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (state.settings.use24HourFormat) "24 ساعة" else "12 ساعة",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }

                        Surface(
                            onClick = onRequestGps,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                            tonalElevation = 1.dp,
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("prayer_gps_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (state.isFetchingGps) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.MyLocation,
                                        contentDescription = "تحديد الموقع تلقائياً",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Prominent top real-device alert banner when OS permissions or battery restrictions block Adhan/Bubbles
            val audit = state.permissionAudit
            val missingCritical = !audit.notificationsGranted || !audit.exactAlarmGranted
            val missingBackground = !audit.batteryOptimizationExempt ||
                !audit.fullScreenIntentGranted ||
                (state.settings.adhkarBubbleEnabled && !audit.overlayGranted)
            if (missingCritical || missingBackground) {
                item {
                    val missingItems = buildList {
                        if (!audit.notificationsGranted) add("الإشعارات")
                        if (!audit.exactAlarmGranted) add("المنبهات الدقيقة")
                        if (!audit.fullScreenIntentGranted) add("شاشة القفل")
                        if (state.settings.adhkarBubbleEnabled && !audit.overlayGranted) add("الظهور فوق التطبيقات")
                        if (!audit.batteryOptimizationExempt) add("استثناء البطارية")
                    }.joinToString(" • ")

                    val nextStepLabel = ly.zadalmuslim.app.nativealarm.PermissionHelper
                        .nextCriticalPermissionLabel(audit, state.settings.adhkarBubbleEnabled)
                        ?: "تفعيل الصلاحيات"

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (missingCritical) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        border = BorderStroke(
                            1.dp,
                            if (missingCritical) {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("prayer_permission_warning_banner")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (missingCritical) {
                                        Icons.Rounded.NotificationsOff
                                    } else {
                                        Icons.Rounded.NotificationsActive
                                    },
                                    contentDescription = null,
                                    tint = if (missingCritical) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.secondary
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (missingCritical) {
                                            "تنبيه: الأذان والتنبيهات مقيدة على هذا الهاتف"
                                        } else {
                                            "لضمان الأذان والفقاعات عند إقفال الشاشة"
                                        },
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (missingCritical) {
                                            MaterialTheme.colorScheme.onErrorContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        }
                                    )
                                    Text(
                                        text = "غير مفعل: $missingItems",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (missingCritical) {
                                            MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.9f)
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.9f)
                                        }
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Button(
                                    onClick = onFixNextMissingPermission,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("prayer_fix_permissions_btn"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(
                                        text = nextStepLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    onClick = onOpenPermissionsDialog,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("prayer_all_permissions_btn")
                                ) {
                                    Text("الكل")
                                }
                                TextButton(
                                    onClick = onOpenAlarmDiagnostics,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("prayer_open_alarm_test_btn")
                                ) {
                                    Text("فحص 5 ث")
                                }
                            }
                        }
                    }
                }
            }

            // Sleek Compact Celestial Hero Card so all 6 prayer times fit right below without scrolling
            item {
                val passedCount = state.prayerItems.count { it.isPassed }
                val totalPrayers = state.prayerItems.size.coerceAtLeast(1)
                val dayProgress = (passedCount.toFloat() / totalPrayers.toFloat()).coerceIn(0f, 1f)

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.86f),
                                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.92f)
                                    )
                                )
                            )
                    ) {
                        IslamicPatternCanvas(
                            style = patternStyle,
                            color = Color.White,
                            alpha = 0.09f,
                            modifier = Modifier.matchParentSize()
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        text = state.hijriDate.formatted.ifBlank { "التقويم الهجري" },
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontFamily = AmiriFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = Color.White
                                    )
                                    Text(
                                        text = state.gregorianDate,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.80f)
                                    )
                                }

                                Surface(
                                    onClick = onRefresh,
                                    shape = CircleShape,
                                    color = Color.White.copy(alpha = 0.14f),
                                    modifier = Modifier
                                        .size(38.dp)
                                        .testTag("prayer_refresh_btn")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (state.isLoadingPrayers) {
                                            CircularProgressIndicator(
                                                color = Color.White,
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = "تحديث المواقيت",
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = state.liveClockText,
                                    style = MaterialTheme.typography.headlineLarge.copy(
                                        fontSize = 28.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )

                                Spacer(modifier = Modifier.width(8.dp))

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color.Black.copy(alpha = 0.24f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "القادمة: ${state.nextPrayerNameAr}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = Color.White.copy(alpha = 0.90f)
                                        )
                                        Text(
                                            text = state.nextPrayerRemaining,
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontFeatureSettings = "tnum"
                                            ),
                                            color = Color.White
                                        )
                                    }
                                }
                            }

                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                            ) {
                                val barHeight = size.height
                                drawLine(
                                    color = Color.White.copy(alpha = 0.22f),
                                    start = Offset(0f, barHeight / 2f),
                                    end = Offset(size.width, barHeight / 2f),
                                    strokeWidth = barHeight,
                                    cap = StrokeCap.Round
                                )
                                if (dayProgress > 0f) {
                                    drawLine(
                                        color = Color.White,
                                        start = Offset(size.width, barHeight / 2f),
                                        end = Offset(size.width * (1f - dayProgress), barHeight / 2f),
                                        strokeWidth = barHeight,
                                        cap = StrokeCap.Round
                                    )
                                }
                            }

                            // Compact Muezzin Dock
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    onClick = { showMuezzinDialog = true },
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color.White.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .testTag("prayer_muezzin_chip")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Mosque,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = currentMuezzin.nameAr,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                val isAnyPreviewActive = state.isPreviewingAdhan || state.isPreviewLoadingAdhan
                                Surface(
                                    onClick = onToggleAdhanPreview,
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isAnyPreviewActive) {
                                        Color.White
                                    } else {
                                        Color.White.copy(alpha = 0.16f)
                                    },
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                                    modifier = Modifier
                                        .height(40.dp)
                                        .testTag("prayer_preview_audio_btn")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        val tint = if (isAnyPreviewActive) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            Color.White
                                        }
                                        if (state.isPreviewLoadingAdhan) {
                                            CircularProgressIndicator(
                                                color = tint,
                                                modifier = Modifier.size(15.dp),
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Icon(
                                                imageVector = if (state.isPreviewingAdhan) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                                                contentDescription = "استماع لصوت المؤذن",
                                                tint = tint,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                        Text(
                                            text = when {
                                                state.isPreviewLoadingAdhan -> "إيقاف"
                                                state.isPreviewingAdhan -> "إيقاف"
                                                else -> "سماع"
                                            },
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = tint
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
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

            // Unified Stacked Prayer Times Card (all 6 visible together at a glance without scrolling)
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

            // Compact Quick Action Chips (Daily Wird & Electronic Tasbih)
            item {
                val readToday = state.settings.khatmahReadTodayPages
                val dailyTarget = state.settings.khatmahDailyTargetPages
                val tasbihTotal = state.settings.tasbihTotalCount

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = onOpenKhatmah,
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("prayer_daily_wird_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .background(
                                        MaterialTheme.colorScheme.secondaryContainer,
                                        RoundedCornerShape(10.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoStories,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "ورد القرآن اليوم",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$readToday / $dailyTarget ص",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = onOpenTasbih,
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("prayer_tasbih_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .background(
                                        MaterialTheme.colorScheme.primaryContainer,
                                        RoundedCornerShape(10.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.TouchApp,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "المسبحة الإلكترونية",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "الإجمالي: $tasbihTotal",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                            }
                        }
                    }
                }
            }

            if (state.isFridayToday) {
                item {
                    Surface(
                        onClick = onOpenSurahAlKahf,
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("prayer_friday_kahf_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MenuBook,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                                Column {
                                    Text(
                                        text = "جمعة مباركة • سنن يوم الجمعة",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Text(
                                        text = "اقرأ سورة الكهف وأكثر من الصلاة على النبي ﷺ",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.secondary
                            ) {
                                Text(
                                    text = "الكهف",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Daily Verse Card ("آية اليوم") — replaces bottom Adhan preview card
            item {
                DailyVerseCard(
                    verse = verseOfToday,
                    patternStyle = patternStyle,
                    onReadInMushaf = { onOpenMushafPage(verseOfToday.mushafPage) }
                )
            }

            // Dedicated Religious Occasions Section ("المناسبات الدينية")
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
        AlertDialog(
            onDismissRequest = {
                onStopAdhanPreview()
                showMuezzinDialog = false
            },
            title = { Text("اختيار صوت المؤذن") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.muezzinCatalog.forEach { m ->
                        val selected = m.id == state.settings.muezzinId
                        val isThisPlaying = state.previewingMuezzinId == m.id && state.isPreviewingAdhan
                        val isThisLoading = state.previewingMuezzinId == m.id && state.isPreviewLoadingAdhan
                        val isThisActive = isThisPlaying || isThisLoading
                        val isOfflineReady = state.muezzinDownloadStates[m.id]?.isOfflineReady ?: m.isDefault

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            },
                            border = if (selected) {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                            } else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onSelectMuezzin(m.id)
                                    onStopAdhanPreview()
                                    showMuezzinDialog = false
                                }
                                .testTag("muezzin_option_${m.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = m.nameAr,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "مختار",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = when {
                                            isThisLoading -> "جارٍ التحضير..."
                                            isThisPlaying -> "جارٍ التشغيل الآن..."
                                            isOfflineReady -> "${m.originAr} • يعمل دون إنترنت"
                                            else -> "${m.originAr} • غير محمّل (يعمل الافتراضي)"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isThisActive || isOfflineReady) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }

                                Surface(
                                    onClick = { onToggleMuezzinPreview(m.id) },
                                    shape = CircleShape,
                                    color = if (isThisActive) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (isThisActive) {
                                            MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                                        } else {
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                        }
                                    ),
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("muezzin_play_stop_${m.id}")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        when {
                                            isThisLoading -> CircularProgressIndicator(
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp
                                            )
                                            isThisPlaying -> Icon(
                                                imageVector = Icons.Rounded.Stop,
                                                contentDescription = "إيقاف صوت ${m.nameAr}",
                                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            else -> Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = "تشغيل صوت ${m.nameAr}",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onStopAdhanPreview()
                        showMuezzinDialog = false
                    }
                ) {
                    Text("إغلاق")
                }
            }
        )
    }
}


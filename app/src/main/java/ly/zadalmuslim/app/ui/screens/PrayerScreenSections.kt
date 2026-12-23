package ly.zadalmuslim.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.data.AdhanDownloadStatus
import ly.zadalmuslim.app.data.MuezzinDownloadState
import ly.zadalmuslim.app.model.IslamicPatternStyle
import ly.zadalmuslim.app.model.MuezzinDownloadInfo
import ly.zadalmuslim.app.model.PermissionAuditState
import ly.zadalmuslim.app.nativealarm.PermissionHelper
import ly.zadalmuslim.app.ui.components.IslamicPatternCanvas
import ly.zadalmuslim.app.ui.theme.AmiriFontFamily
import ly.zadalmuslim.app.viewmodel.NusukUiState

@Composable
internal fun PrayerTopBar(
    cityNameAr: String,
    use24HourFormat: Boolean,
    isFetchingGps: Boolean,
    onOpenCityPicker: () -> Unit,
    onToggleTimeFormat: () -> Unit,
    onRequestGps: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            onClick = onOpenCityPicker,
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
                    text = cityNameAr,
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
                        text = if (use24HourFormat) "24 ساعة" else "12 ساعة",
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
                    if (isFetchingGps) {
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

@Composable
internal fun PrayerPermissionWarningBanner(
    audit: PermissionAuditState,
    adhkarBubbleEnabled: Boolean,
    missingCritical: Boolean,
    onFixNextMissingPermission: () -> Unit,
    onOpenPermissionsDialog: () -> Unit,
    onOpenAlarmDiagnostics: () -> Unit
) {
    val missingItems = buildList {
        if (!audit.notificationsGranted) add(stringResource(R.string.prayer_missing_notif))
        if (!audit.exactAlarmGranted) add(stringResource(R.string.prayer_missing_exact))
        if (!audit.fullScreenIntentGranted) add(stringResource(R.string.prayer_missing_fullscreen))
        if (adhkarBubbleEnabled && !audit.overlayGranted) add(stringResource(R.string.prayer_missing_overlay))
        if (!audit.batteryOptimizationExempt) add(stringResource(R.string.prayer_missing_battery))
    }.joinToString(" • ")

    val nextStepRes = PermissionHelper.nextCriticalPermissionLabelRes(audit, adhkarBubbleEnabled)
    val nextStepLabel = stringResource(nextStepRes ?: R.string.prayer_enable_permissions)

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

@Composable
internal fun PrayerHeroCard(
    state: NusukUiState,
    patternStyle: IslamicPatternStyle,
    currentMuezzinNameAr: String,
    pendingDefaultMuezzinNameAr: String? = null,
    onRefresh: () -> Unit,
    onOpenMuezzinDialog: () -> Unit,
    onToggleAdhanPreview: () -> Unit
) {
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
                PrayerHeroHeaderRow(
                    hijriFormatted = state.hijriDate.formatted,
                    gregorianDate = state.gregorianDate,
                    isLoadingPrayers = state.isLoadingPrayers,
                    onRefresh = onRefresh
                )
                PrayerHeroClockRow(
                    liveClockText = state.liveClockText,
                    nextPrayerNameAr = state.nextPrayerNameAr,
                    nextPrayerRemaining = state.nextPrayerRemaining
                )
                PrayerHeroProgressLine(dayProgress = dayProgress)
                PrayerHeroMuezzinDock(
                    currentMuezzinNameAr = currentMuezzinNameAr,
                    pendingDefaultMuezzinNameAr = pendingDefaultMuezzinNameAr,
                    isPreviewingAdhan = state.isPreviewingAdhan,
                    isPreviewLoadingAdhan = state.isPreviewLoadingAdhan,
                    onOpenMuezzinDialog = onOpenMuezzinDialog,
                    onToggleAdhanPreview = onToggleAdhanPreview
                )
            }
        }
    }
}

@Composable
private fun PrayerHeroHeaderRow(
    hijriFormatted: String,
    gregorianDate: String,
    isLoadingPrayers: Boolean,
    onRefresh: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = hijriFormatted.ifBlank { "التقويم الهجري" },
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = AmiriFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = Color.White
            )
            Text(
                text = gregorianDate,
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
                if (isLoadingPrayers) {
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
}

@Composable
private fun PrayerHeroClockRow(
    liveClockText: String,
    nextPrayerNameAr: String,
    nextPrayerRemaining: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = liveClockText,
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
                    text = "القادمة: $nextPrayerNameAr",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White.copy(alpha = 0.90f)
                )
                Text(
                    text = nextPrayerRemaining,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun PrayerHeroProgressLine(dayProgress: Float) {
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
}

@Composable
private fun PrayerHeroMuezzinDock(
    currentMuezzinNameAr: String,
    pendingDefaultMuezzinNameAr: String? = null,
    isPreviewingAdhan: Boolean,
    isPreviewLoadingAdhan: Boolean,
    onOpenMuezzinDialog: () -> Unit,
    onToggleAdhanPreview: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            onClick = onOpenMuezzinDialog,
            shape = RoundedCornerShape(12.dp),
            color = Color.White.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.muezzin_picker_button, currentMuezzinNameAr),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!pendingDefaultMuezzinNameAr.isNullOrBlank()) {
                        Text(
                            text = "${stringResource(R.string.muezzin_pending_default_badge)}: $pendingDefaultMuezzinNameAr",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        val isAnyPreviewActive = isPreviewingAdhan || isPreviewLoadingAdhan
        Surface(
            onClick = onToggleAdhanPreview,
            shape = RoundedCornerShape(12.dp),
            color = if (isAnyPreviewActive) Color.White else Color.White.copy(alpha = 0.16f),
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
                val tint = if (isAnyPreviewActive) MaterialTheme.colorScheme.primary else Color.White
                if (isPreviewLoadingAdhan) {
                    CircularProgressIndicator(
                        color = tint,
                        modifier = Modifier.size(15.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = if (isPreviewingAdhan) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = "استماع لصوت المؤذن",
                        tint = tint,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Text(
                    text = when {
                        isPreviewLoadingAdhan -> "إيقاف"
                        isPreviewingAdhan -> "إيقاف"
                        else -> "سماع"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = tint
                )
            }
        }
    }
}

@Composable
internal fun PrayerQuickActionRow(
    readToday: Int,
    dailyTarget: Int,
    tasbihTotal: Long,
    onOpenKhatmah: () -> Unit,
    onOpenTasbih: () -> Unit
) {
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
                        .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(10.dp)),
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
                        .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(10.dp)),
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

@Composable
internal fun PrayerFridayKahfBanner(onOpenSurahAlKahf: () -> Unit) {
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
                    imageVector = Icons.AutoMirrored.Rounded.MenuBook,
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

@Composable
internal fun PrayerMuezzinPickerDialog(
    catalog: List<MuezzinDownloadInfo>,
    selectedMuezzinId: String,
    downloadStates: Map<String, MuezzinDownloadState>,
    previewingMuezzinId: String?,
    isPreviewingAdhan: Boolean,
    isPreviewLoadingAdhan: Boolean,
    pendingDefaultMuezzinId: String? = null,
    onSelectMuezzin: (String) -> Unit,
    onToggleMuezzinPreview: (String) -> Unit,
    onDownloadMuezzin: (String) -> Unit = {},
    onRetryMuezzinDownload: (String) -> Unit = {},
    onStopAdhanPreview: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = {
            onStopAdhanPreview()
            onDismiss()
        },
        title = { Text(stringResource(R.string.muezzin_picker_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                catalog.forEach { m ->
                    val selected = m.id == selectedMuezzinId
                    val isPending = m.id == pendingDefaultMuezzinId
                    val isThisPlaying = previewingMuezzinId == m.id && isPreviewingAdhan
                    val isThisLoading = previewingMuezzinId == m.id && isPreviewLoadingAdhan
                    val dlState = downloadStates[m.id]
                        ?: MuezzinDownloadState(
                            muezzinId = m.id,
                            status = when {
                                m.isDefault -> AdhanDownloadStatus.DOWNLOADED
                                m.audioUrl.isNullOrBlank() -> AdhanDownloadStatus.UNAVAILABLE
                                else -> AdhanDownloadStatus.NOT_DOWNLOADED
                            },
                            progressPercent = if (m.isDefault) 100 else 0,
                            isOfflineReady = m.isDefault
                        )
                    PrayerMuezzinDialogRow(
                        muezzin = m,
                        downloadState = dlState,
                        selected = selected,
                        isPendingDefault = isPending,
                        isPlaying = isThisPlaying,
                        isLoading = isThisLoading,
                        onSelect = {
                            onSelectMuezzin(m.id)
                            if (dlState.isOfflineReady || m.isDefault) {
                                onStopAdhanPreview()
                                onDismiss()
                            }
                        },
                        onDownload = {
                            if (dlState.status == AdhanDownloadStatus.FAILED || dlState.status == AdhanDownloadStatus.PAUSED) {
                                onRetryMuezzinDownload(m.id)
                            } else {
                                onDownloadMuezzin(m.id)
                            }
                        },
                        onTogglePreview = { onToggleMuezzinPreview(m.id) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onStopAdhanPreview()
                    onDismiss()
                }
            ) {
                Text(stringResource(R.string.muezzin_action_close))
            }
        }
    )
}

@Composable
private fun PrayerMuezzinDialogRow(
    muezzin: MuezzinDownloadInfo,
    downloadState: MuezzinDownloadState,
    selected: Boolean,
    isPendingDefault: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onTogglePreview: () -> Unit
) {
    val isActive = isPlaying || isLoading
    val statusLabel = when {
        isLoading -> stringResource(R.string.muezzin_status_downloading_pct, 0)
        isPlaying -> "${muezzin.originAr} • ${stringResource(R.string.muezzin_status_ready)}"
        downloadState.isOfflineReady || muezzin.isDefault -> stringResource(R.string.muezzin_status_ready)
        downloadState.status == AdhanDownloadStatus.DOWNLOADING ||
            downloadState.status == AdhanDownloadStatus.QUEUED ||
            downloadState.status == AdhanDownloadStatus.VERIFYING ->
            stringResource(R.string.muezzin_status_downloading_pct, downloadState.progressPercent)
        downloadState.status == AdhanDownloadStatus.FAILED ->
            stringResource(R.string.muezzin_status_verify_failed)
        downloadState.status == AdhanDownloadStatus.UNAVAILABLE ->
            stringResource(R.string.muezzin_status_unavailable)
        else -> stringResource(R.string.muezzin_status_not_downloaded)
    }

    val isDownloading = downloadState.status == AdhanDownloadStatus.DOWNLOADING ||
        downloadState.status == AdhanDownloadStatus.QUEUED ||
        downloadState.status == AdhanDownloadStatus.VERIFYING
    val isUnavailable = downloadState.status == AdhanDownloadStatus.UNAVAILABLE
    val showDownloadAction = !muezzin.isDefault && !downloadState.isOfflineReady && !isUnavailable && !isDownloading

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
            .clickable(onClick = onSelect)
            .testTag("muezzin_option_${muezzin.id}")
    ) {
        Column(
            modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = muezzin.nameAr,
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
                    if (isPendingDefault) {
                        Text(
                            text = stringResource(R.string.muezzin_pending_default_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = if (muezzin.originAr.isNotBlank() && !isPlaying) {
                            "${muezzin.originAr} • $statusLabel"
                        } else {
                            statusLabel
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            isActive || downloadState.isOfflineReady || muezzin.isDefault -> MaterialTheme.colorScheme.primary
                            downloadState.status == AdhanDownloadStatus.FAILED -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }

                if (showDownloadAction) {
                    val isRetry = downloadState.status == AdhanDownloadStatus.FAILED ||
                        downloadState.status == AdhanDownloadStatus.PAUSED
                    Surface(
                        onClick = onDownload,
                        shape = CircleShape,
                        color = if (isRetry) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("muezzin_download_${muezzin.id}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isRetry) Icons.Rounded.Refresh else Icons.Rounded.Download,
                                contentDescription = stringResource(
                                    if (isRetry) R.string.muezzin_action_retry else R.string.muezzin_action_download
                                ),
                                tint = if (isRetry) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Surface(
                    onClick = onTogglePreview,
                    enabled = !isUnavailable,
                    shape = CircleShape,
                    color = if (isActive) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (isActive) {
                            MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                        }
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("muezzin_play_stop_${muezzin.id}")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        when {
                            isLoading -> CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            isPlaying -> Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = "إيقاف صوت ${muezzin.nameAr}",
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(22.dp)
                            )
                            else -> Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(R.string.muezzin_action_preview) + " ${muezzin.nameAr}",
                                tint = if (isUnavailable) {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            if (isDownloading) {
                LinearProgressIndicator(
                    progress = { (downloadState.progressPercent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            }
        }
    }
}

package ly.zadalmuslim.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import ly.zadalmuslim.app.nativealarm.PermissionHelper
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ly.zadalmuslim.app.model.AppThemePreset
import ly.zadalmuslim.app.model.IslamicPatternStyle
import ly.zadalmuslim.app.model.MushafEdition
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.ui.components.IslamicPatternCanvas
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
    onResetAllPrayerOffsets: () -> Unit
) {
    val activePreset = AppThemePreset.fromId(state.settings.themePresetId)
    val activePattern = IslamicPatternStyle.fromId(state.settings.patternStyleId)
    val activeEdition = MushafEdition.fromId(state.settings.mushafEditionId)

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
                    text = "الإعدادات والتخصيص",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                )
            }

            // Permissions & Bubble Tests Section
            item {
                SettingsSectionCard(title = "صلاحيات الهاتف والفقاعة العائمة") {
                    val grantedCount = listOf(
                        state.permissionAudit.notificationsGranted,
                        state.permissionAudit.locationGranted,
                        state.permissionAudit.overlayGranted,
                        state.permissionAudit.exactAlarmGranted,
                        state.permissionAudit.fullScreenIntentGranted
                    ).count { it }

                    Text(
                        text = "الصلاحيات المفعلة: $grantedCount من 5",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (state.permissionAudit.criticalAlarmsReady) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        }
                    )

                    val diagLines = listOf(
                        "الإشعارات" to state.permissionAudit.notificationsGranted,
                        "المنبهات الدقيقة" to state.permissionAudit.exactAlarmGranted,
                        "شاشة القفل" to state.permissionAudit.fullScreenIntentGranted,
                        "الفقاعات فوق الشاشة" to state.permissionAudit.overlayGranted,
                        "استثناء البطارية" to state.permissionAudit.batteryOptimizationExempt
                    ).joinToString(" • ") { (name, ok) -> if (ok) "✓ $name" else "✕ $name" }

                    Text(
                        text = diagLines,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (state.diagnosticSummaryText.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = state.diagnosticSummaryText,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onOpenPermissionsDialog,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_open_permissions_btn"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("فحص وتفعيل")
                        }
                        FilledTonalButton(
                            onClick = onSendPermissionGuides,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_send_guides_btn"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("إشعارات الدليل")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { onTestOverlayBubble("morning") },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_test_bubble_btn"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("تجربة الفقاعة")
                        }

                        FilledTonalButton(
                            onClick = onTestFullScreenAdhan,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_test_adhan_btn"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("معاينة الأذان")
                        }
                    }

                    Text(
                        text = "اختبار فعلي عبر منبه النظام (للتأكد من العمل عند قفل الشاشة):",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onTestRealAdhan5s,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_real_adhan_5s_btn"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("أذان حقيقي (5 ث)")
                        }
                        FilledTonalButton(
                            onClick = onTestRealBubble5s,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_real_bubble_5s_btn"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("فقاعة حقيقية (5 ث)")
                        }
                    }

                    Button(
                        onClick = onTestAllAdhans,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_test_all_adhans_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("اختبار جميع الأذانات (كل دقيقتين)")
                    }

                    // Live Adhan execution log: scheduled time, fired time, audio started or error
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_adhan_log_list")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "سجل تنفيذ الأذان (${state.adhanLogs.size})",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(
                                        onClick = onRefreshAdhanLogs,
                                        modifier = Modifier.testTag("settings_refresh_adhan_log_btn")
                                    ) {
                                        Text("تحديث")
                                    }
                                    if (state.adhanLogs.isNotEmpty()) {
                                        TextButton(
                                            onClick = onClearAdhanLogs,
                                            modifier = Modifier.testTag("settings_clear_adhan_log_btn")
                                        ) {
                                            Text("مسح")
                                        }
                                    }
                                }
                            }

                            if (state.adhanLogs.isEmpty()) {
                                Text(
                                    text = "لا توجد سجلات بعد — اضغط «اختبار جميع الأذانات (كل دقيقتين)» أو «أذان حقيقي (5 ث)» لعرض وقت الجدولة والتنفيذ وحالة الصوت.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                val fmt = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).apply {
                                    timeZone = state.settings.resolvedTimeZone()
                                }
                                state.adhanLogs.take(12).forEach { entry ->
                                    val schedStr = if (entry.scheduledAtMillis > 0L) {
                                        fmt.format(java.util.Date(entry.scheduledAtMillis))
                                    } else {
                                        "—"
                                    }
                                    val firedStr = entry.firedAtMillis?.let {
                                        fmt.format(java.util.Date(it))
                                    } ?: "في الانتظار"
                                    val kindTag = if (entry.isTest) "تجربة" else "حقيقي"
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            1.dp,
                                            if (entry.error != null) {
                                                MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                                            } else {
                                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                            }
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = "${entry.prayerNameAr} ($kindTag)",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                            )
                                            Text(
                                                text = "المجدول: $schedStr • التنفيذ: $firedStr",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (!entry.audioStatus.isNullOrBlank()) {
                                                Text(
                                                    text = "الصوت: ${entry.audioStatus}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            if (!entry.error.isNullOrBlank()) {
                                                Text(
                                                    text = "خطأ: ${entry.error}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Per-Prayer Minute Offset Adjustments
            item {
                val hasAnyOffset = PrayerKey.entries.any { state.settings.prayerOffsetMinutes(it) != 0 }
                SettingsSectionCard(title = "تعديل وقت كل صلاة بالدقائق") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "تقديم أو تأخير مواقيت الصلاة (±60 دقيقة)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (hasAnyOffset) {
                            TextButton(
                                onClick = onResetAllPrayerOffsets,
                                modifier = Modifier.testTag("settings_reset_all_offsets_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RestartAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.size(4.dp))
                                Text("تصفير الكل")
                            }
                        }
                    }

                    PrayerKey.entries.forEach { key ->
                        val offset = state.settings.prayerOffsetMinutes(key)
                        val displayTime = state.prayerItems.firstOrNull { it.key == key }?.displayTime
                        PrayerMinuteOffsetRow(
                            prayerKey = key,
                            offsetMinutes = offset,
                            adjustedDisplayTime = displayTime,
                            onDecrease = { onAdjustPrayerOffset(key, -1) },
                            onIncrease = { onAdjustPrayerOffset(key, 1) },
                            onReset = { onResetSinglePrayerOffset(key) }
                        )
                    }
                }
            }

            // Device & OEM Compatibility (Xiaomi, Huawei, Oppo, Vivo, Samsung, Old & New Android)
            item {
                SettingsSectionCard(
                    title = "توافق الجهاز والبطارية (${PermissionHelper.manufacturerDisplayName()})"
                ) {
                    if (state.permissionAudit.batteryOptimizationExempt) {
                        Text(
                            text = "استثناء البطارية مفعّل — ملاحظة: السحب من قائمة التطبيقات الأخيرة آمن، لكن لا تضغط «إيقاف إجباري / Force Stop» من إعدادات الهاتف لأن النظام يوقف منبهات أي تطبيق بعده.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = PermissionHelper.oemCompatibilityHint(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onOpenBatteryOptimization,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_battery_opt_btn"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.BatterySaver, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("استثناء البطارية")
                        }

                        FilledTonalButton(
                            onClick = onOpenOemAutoStart,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_oem_autostart_btn"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("التشغيل التلقائي")
                        }
                    }

                    if (PermissionHelper.isXiaomiFamily()) {
                        FilledTonalButton(
                            onClick = onOpenXiaomiPopupPermissions,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_xiaomi_popup_perm_btn"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("أذونات شاومي: النوافذ المنبثقة بالخلفية وشاشة القفل")
                        }
                    }
                }
            }

            // Appearance & Patterns Section
            item {
                SettingsSectionCard(title = "الألوان والزخرفة الإسلامية") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("الوضع الليلي الداكن", style = MaterialTheme.typography.titleSmall)
                        }
                        Switch(
                            checked = state.settings.isDarkMode,
                            onCheckedChange = onSetDarkMode,
                            modifier = Modifier.testTag("settings_dark_mode_switch")
                        )
                    }

                    Text(
                        text = "لون المظهر",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        AppThemePreset.entries.forEach { preset ->
                            val selected = preset == activePreset
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectThemePreset(preset) }
                                    .padding(4.dp)
                                    .testTag("theme_preset_${preset.id}")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .background(Color(preset.primaryHex), CircleShape)
                                        .then(
                                            if (selected) {
                                                Modifier.border(3.dp, Color(preset.secondaryHex), CircleShape)
                                            } else Modifier
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = preset.labelAr,
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = preset.labelAr.substringBefore(" "),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }

                    Text(
                        text = "الزخرفة الهندسية للخلفية",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IslamicPatternStyle.entries.forEach { style ->
                            val selected = style == activePattern
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(72.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectPatternStyle(style) }
                                    .testTag("pattern_style_${style.id}")
                            ) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    IslamicPatternCanvas(
                                        style = style,
                                        color = MaterialTheme.colorScheme.primary,
                                        alpha = 0.22f,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(6.dp),
                                        contentAlignment = Alignment.BottomCenter
                                    ) {
                                        Text(
                                            text = style.labelAr.substringBefore(" "),
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Prayer & Adhan Settings
            item {
                SettingsSectionCard(title = "الأذان والتوقيت") {
                    SettingsSwitchRow(
                        label = "صيغة 24 ساعة",
                        checked = state.settings.use24HourFormat,
                        testTag = "settings_24h_switch",
                        onCheckedChange = onSet24Hour
                    )
                    SettingsSwitchRow(
                        label = "تشغيل الأذان التلقائي للصلوات الخمس",
                        checked = state.settings.autoAdhanEnabled,
                        testTag = "settings_auto_adhan_switch",
                        onCheckedChange = onSetAutoAdhan
                    )
                    SettingsSwitchRow(
                        label = "فقاعة أذكار الصباح والمساء على الشاشة",
                        checked = state.settings.adhkarBubbleEnabled,
                        testTag = "settings_adhkar_bubble_switch",
                        onCheckedChange = onSetAdhkarBubble
                    )
                    SettingsSwitchRow(
                        label = "تذكير قراءة سورة الكهف يوم الجمعة",
                        checked = state.settings.fridayKahfReminderEnabled,
                        testTag = "settings_friday_kahf_switch",
                        onCheckedChange = onSetFridayKahfReminder
                    )

                    Text(
                        text = "تنبيه ما قبل الأذان",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(0 to "إيقاف", 5 to "5 د", 10 to "10 د", 15 to "15 د").forEach { (mins, label) ->
                            FilterChip(
                                selected = state.settings.prayerPreReminderMinutes == mins,
                                onClick = { onSetPreReminderMinutes(mins) },
                                label = { Text(label) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_pre_reminder_$mins")
                            )
                        }
                    }

                    Text(
                        text = "تخصيص الأذان لكل صلاة",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    PrayerKey.entries.filter { it.hasAdhan }.forEach { key ->
                        SettingsSwitchRow(
                            label = "أذان وتنبيه صلاة ${key.nameAr}",
                            checked = state.settings.isPrayerAdhanEnabled(key),
                            testTag = "settings_prayer_adhan_${key.name.lowercase()}",
                            onCheckedChange = { enabled -> onSetPrayerAdhanEnabled(key, enabled) }
                        )
                    }

                    Text(
                        text = "المؤذن المفضل",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    NusukCatalog.muezzins.forEach { m ->
                        val isThisPlaying = state.previewingMuezzinId == m.id && state.isPreviewingAdhan
                        val isThisLoading = state.previewingMuezzinId == m.id && state.isPreviewLoadingAdhan
                        MuezzinOptionRow(
                            title = m.nameAr,
                            subtitle = m.originAr,
                            selected = state.settings.muezzinId == m.id,
                            isPlaying = isThisPlaying,
                            isLoading = isThisLoading,
                            rowTestTag = "settings_muezzin_${m.id}",
                            playTestTag = "settings_muezzin_play_stop_${m.id}",
                            onSelect = { onSelectMuezzin(m.id) },
                            onTogglePreview = { onToggleMuezzinPreview(m.id) }
                        )
                    }

                    Text(
                        text = "طريقة الحساب الفلكية",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    NusukCatalog.calculationMethods.take(6).forEach { method ->
                        SelectableOptionRow(
                            title = method.nameAr,
                            subtitle = null,
                            selected = state.settings.methodId == method.id,
                            testTag = "settings_method_${method.id}",
                            onClick = { onSelectCalculationMethod(method.id) }
                        )
                    }

                    Text(
                        text = "مذهب العصر",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SelectableOptionRow(
                        title = "الجمهور (شافعي/مالكي/حنبلي)",
                        subtitle = null,
                        selected = state.settings.asrSchool == 0,
                        testTag = "settings_asr_school_0",
                        onClick = { onSelectAsrSchool(0) }
                    )
                    SelectableOptionRow(
                        title = "حنفي",
                        subtitle = null,
                        selected = state.settings.asrSchool == 1,
                        testTag = "settings_asr_school_1",
                        onClick = { onSelectAsrSchool(1) }
                    )

                    Text(
                        text = "تعديل التاريخ الهجري",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            -2 to "\u2066-2\u2069",
                            -1 to "\u2066-1\u2069",
                            0 to "0",
                            1 to "\u2066+1\u2069",
                            2 to "\u2066+2\u2069"
                        ).forEach { (offset, label) ->
                            FilterChip(
                                selected = state.settings.hijriOffsetDays == offset,
                                onClick = { onSetHijriOffsetDays(offset) },
                                label = {
                                    Text(
                                        text = label,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_hijri_offset_$offset")
                            )
                        }
                    }
                }
            }

            // Mushaf & Qari Settings
            item {
                SettingsSectionCard(title = "المصحف الشريف والقارئ") {
                    Text(
                        text = "طبعة المصحف المصور (حفص)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    MushafEdition.entries.forEach { ed ->
                        SelectableOptionRow(
                            title = ed.labelAr,
                            subtitle = null,
                            selected = ed == activeEdition,
                            testTag = "settings_edition_${ed.id}",
                            onClick = { onSelectMushafEdition(ed) }
                        )
                    }

                    Text(
                        text = "القارئ لتلاوة صفحات المصحف",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    NusukCatalog.qaris.forEach { qari ->
                        SelectableOptionRow(
                            title = qari.nameAr,
                            subtitle = qari.styleAr,
                            selected = state.settings.qariId == qari.id,
                            testTag = "settings_qari_${qari.id}",
                            onClick = { onSelectQari(qari.id) }
                        )
                    }
                }
            }

            // Home Widget Guide
            item {
                SettingsSectionCard(title = "ويدجت الشاشة الرئيسية") {
                    Text(
                        text = "لإضافة أداة الساعة ومواقيت الصلاة على شاشة هاتفك الرئيسية: اضغط مطولاً على مساحة فارغة في الشاشة الرئيسية -> اختر «الأدوات (Widgets)» -> ابحث عن «زاد المسلم» واسحب الأداة إلى الشاشة.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SelectableOptionRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "مختار",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun MuezzinOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    rowTestTag: String,
    playTestTag: String,
    onSelect: () -> Unit,
    onTogglePreview: () -> Unit
) {
    val isActive = isPlaying || isLoading
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        border = if (selected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
        } else null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onSelect)
            .testTag(rowTestTag)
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
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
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
                        isLoading -> "جارٍ التحميل..."
                        isPlaying -> "جارٍ التشغيل الآن..."
                        else -> subtitle
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            Surface(
                onClick = onTogglePreview,
                shape = CircleShape,
                color = if (isActive) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.surface
                },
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
                    .testTag(playTestTag)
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
                            contentDescription = "إيقاف صوت $title",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(22.dp)
                        )
                        else -> Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "تشغيل صوت $title",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrayerMinuteOffsetRow(
    prayerKey: PrayerKey,
    offsetMinutes: Int,
    adjustedDisplayTime: String?,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    onReset: () -> Unit
) {
    val isModified = offsetMinutes != 0
    val offsetLabel = when {
        offsetMinutes > 0 -> "\u2066+$offsetMinutes\u2069 د"
        offsetMinutes < 0 -> "\u2066$offsetMinutes\u2069 د"
        else -> "0 د"
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isModified) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        },
        border = if (isModified) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
        } else null,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_offset_row_${prayerKey.name.lowercase()}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = prayerKey.nameAr,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
                if (!adjustedDisplayTime.isNullOrBlank()) {
                    Text(
                        text = adjustedDisplayTime,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = if (isModified) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    onClick = onDecrease,
                    enabled = offsetMinutes > -60,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("settings_offset_minus_${prayerKey.name.lowercase()}")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = "إنقاص دقيقة لوقت ${prayerKey.nameAr}",
                            tint = if (offsetMinutes > -60) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Surface(
                    onClick = onReset,
                    enabled = isModified,
                    shape = RoundedCornerShape(12.dp),
                    color = if (isModified) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                    },
                    modifier = Modifier
                        .widthIn(min = 58.dp)
                        .height(48.dp)
                        .testTag("settings_offset_value_${prayerKey.name.lowercase()}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        Text(
                            text = offsetLabel,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = if (isModified) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Surface(
                    onClick = onIncrease,
                    enabled = offsetMinutes < 60,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("settings_offset_plus_${prayerKey.name.lowercase()}")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "زيادة دقيقة لوقت ${prayerKey.nameAr}",
                            tint = if (offsetMinutes < 60) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}


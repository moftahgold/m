package ly.zadalmuslim.app.ui.screens

import android.content.Context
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.data.AdhanDownloadStatus
import ly.zadalmuslim.app.data.AdhanManifestRepository
import ly.zadalmuslim.app.data.MuezzinDownloadState
import ly.zadalmuslim.app.data.diagnostics.AdhanDiagnosticStatus
import ly.zadalmuslim.app.model.AdhanLogEntry
import ly.zadalmuslim.app.model.AppThemePreset
import ly.zadalmuslim.app.model.IslamicPatternStyle
import ly.zadalmuslim.app.model.MushafEdition
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.nativealarm.PermissionHelper
import ly.zadalmuslim.app.ui.components.IslamicPatternCanvas
import ly.zadalmuslim.app.viewmodel.NusukUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
internal fun SettingsPermissionsSection(
    state: NusukUiState,
    context: Context,
    onOpenPermissionsDialog: () -> Unit,
    onSendPermissionGuides: () -> Unit,
    onTestOverlayBubble: (String) -> Unit,
    onTestFullScreenAdhan: () -> Unit,
    onTestRealAdhan5s: () -> Unit,
    onTestAllAdhans: () -> Unit,
    onTestAllAdhansWithRebootRestore: () -> Unit,
    onRefreshAdhanLogs: () -> Unit,
    onClearAdhanLogs: () -> Unit,
    onTestRealBubble5s: () -> Unit,
    onOpenMuezzinPicker: () -> Unit = {}
) {
    SettingsSectionCard(title = "صلاحيات الهاتف والفقاعة العائمة") {
        val audit = state.permissionAudit
        val grantedCount = listOf(
            audit.notificationsGranted,
            audit.locationGranted,
            audit.overlayGranted,
            audit.exactAlarmGranted,
            audit.fullScreenIntentGranted
        ).count { it }

        Text(
            text = "الصلاحيات المفعلة: $grantedCount من 5",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (audit.criticalAlarmsReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        )

        val diagLines = listOf(
            "الإشعارات" to audit.notificationsGranted,
            "المنبهات الدقيقة" to audit.exactAlarmGranted,
            "شاشة القفل" to audit.fullScreenIntentGranted,
            "الفقاعات فوق الشاشة" to audit.overlayGranted,
            "استثناء البطارية" to audit.batteryOptimizationExempt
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
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = state.diagnosticSummaryText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (state.lastBootReceiptSummary.isNotBlank()) {
                        Text(
                            text = state.lastBootReceiptSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("settings_boot_receipt_text")
                        )
                    }
                }
            }
        }

        val currentMuezzinNameAr = state.muezzinCatalog
            .firstOrNull { it.id == state.settings.muezzinId }?.nameAr
            ?: stringResource(R.string.muezzin_adhan_default)
        val pendingMuezzinNameAr = state.pendingDefaultMuezzinId?.let { pid ->
            state.muezzinCatalog.firstOrNull { it.id == pid }?.nameAr
        }

        SettingsAdhanTestsBlock(
            currentMuezzinNameAr = currentMuezzinNameAr,
            pendingDefaultMuezzinNameAr = pendingMuezzinNameAr,
            onOpenMuezzinPicker = onOpenMuezzinPicker,
            onOpenPermissionsDialog = onOpenPermissionsDialog,
            onSendPermissionGuides = onSendPermissionGuides,
            onTestOverlayBubble = onTestOverlayBubble,
            onTestFullScreenAdhan = onTestFullScreenAdhan,
            onTestRealAdhan5s = onTestRealAdhan5s,
            onTestAllAdhans = onTestAllAdhans,
            onTestAllAdhansWithRebootRestore = onTestAllAdhansWithRebootRestore,
            onTestRealBubble5s = onTestRealBubble5s
        )

        SettingsAdhanLogCard(
            context = context,
            logs = state.adhanLogs,
            timeZone = state.settings.resolvedTimeZone(),
            onRefreshAdhanLogs = onRefreshAdhanLogs,
            onClearAdhanLogs = onClearAdhanLogs
        )
    }
}

@Composable
private fun SettingsAdhanTestsBlock(
    currentMuezzinNameAr: String,
    pendingDefaultMuezzinNameAr: String?,
    onOpenMuezzinPicker: () -> Unit,
    onOpenPermissionsDialog: () -> Unit,
    onSendPermissionGuides: () -> Unit,
    onTestOverlayBubble: (String) -> Unit,
    onTestFullScreenAdhan: () -> Unit,
    onTestRealAdhan5s: () -> Unit,
    onTestAllAdhans: () -> Unit,
    onTestAllAdhansWithRebootRestore: () -> Unit,
    onTestRealBubble5s: () -> Unit
) {
    OutlinedButton(
        onClick = onOpenMuezzinPicker,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("settings_muezzin_picker_btn"),
        shape = RoundedCornerShape(14.dp)
    ) {
        Icon(Icons.Rounded.Mosque, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.size(6.dp))
        Text(
            text = stringResource(R.string.muezzin_picker_button, currentMuezzinNameAr),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(18.dp))
    }

    if (!pendingDefaultMuezzinNameAr.isNullOrBlank()) {
        Text(
            text = "${stringResource(R.string.muezzin_pending_default_badge)}: $pendingDefaultMuezzinNameAr",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = onOpenPermissionsDialog,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("settings_open_permissions_btn"),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.size(6.dp))
            Text("فحص وتفعيل", textAlign = TextAlign.Center, maxLines = 2)
        }
        FilledTonalButton(
            onClick = onSendPermissionGuides,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("settings_send_guides_btn"),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("إشعارات الدليل", textAlign = TextAlign.Center, maxLines = 2)
        }
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(
            onClick = { onTestOverlayBubble("morning") },
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("settings_test_bubble_btn"),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.size(6.dp))
            Text("تجربة الفقاعة", textAlign = TextAlign.Center, maxLines = 2)
        }
        FilledTonalButton(
            onClick = onTestFullScreenAdhan,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("settings_test_adhan_btn"),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.size(6.dp))
            Text("معاينة الأذان", textAlign = TextAlign.Center, maxLines = 2)
        }
    }

    Text(
        text = "اختبار فعلي عبر منبه النظام (للتأكد من العمل عند قفل الشاشة):",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = onTestRealAdhan5s,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("settings_real_adhan_5s_btn"),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("أذان حقيقي (5 ث)", textAlign = TextAlign.Center, maxLines = 2)
        }
        FilledTonalButton(
            onClick = onTestRealBubble5s,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("settings_real_bubble_5s_btn"),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("فقاعة حقيقية (5 ث)", textAlign = TextAlign.Center, maxLines = 2)
        }
    }

    Button(
        onClick = onTestAllAdhans,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("settings_test_all_adhans_btn"),
        shape = RoundedCornerShape(14.dp)
    ) {
        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.size(6.dp))
        Text("اختبار جميع الأذانات (كل دقيقتين)", textAlign = TextAlign.Center, maxLines = 2)
    }

    OutlinedButton(
        onClick = onTestAllAdhansWithRebootRestore,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("settings_test_all_adhans_reboot_btn"),
        shape = RoundedCornerShape(14.dp)
    ) {
        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.size(6.dp))
        Text("اختبار كل دقيقتين (مع استكمال بعد إعادة التشغيل)", textAlign = TextAlign.Center, maxLines = 2)
    }

    Text(
        text = "الاختبار العادي مؤقت ويتوقف عند إعادة تشغيل الهاتف، بينما أذانات الصلوات الحقيقية تُستعاد تلقائيًا بعد الإقلاع وفتح قفل الشاشة. لاختبار الاستعادة نفسه استخدم زر الاستكمال أعلاه.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun SettingsAdhanLogCard(
    context: Context,
    logs: List<AdhanLogEntry>,
    timeZone: TimeZone,
    onRefreshAdhanLogs: () -> Unit,
    onClearAdhanLogs: () -> Unit
) {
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
                    text = stringResource(R.string.settings_log_title, logs.size),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = onRefreshAdhanLogs,
                        modifier = Modifier.testTag("settings_refresh_adhan_log_btn")
                    ) {
                        Text(stringResource(R.string.settings_log_refresh))
                    }
                    if (logs.isNotEmpty()) {
                        TextButton(
                            onClick = onClearAdhanLogs,
                            modifier = Modifier.testTag("settings_clear_adhan_log_btn")
                        ) {
                            Text(stringResource(R.string.settings_log_clear))
                        }
                    }
                }
            }

            if (logs.isEmpty()) {
                Text(
                    text = stringResource(R.string.settings_log_empty_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val fmt = SimpleDateFormat("HH:mm:ss", Locale.US).apply {
                    this.timeZone = timeZone
                }
                logs.take(12).forEach { entry ->
                    val schedStr = if (entry.scheduledAtMillis > 0L) fmt.format(Date(entry.scheduledAtMillis)) else "—"
                    val firedStr = entry.firedAtMillis?.let { fmt.format(Date(it)) }
                        ?: stringResource(R.string.settings_log_waiting)
                    val kindTag = stringResource(
                        if (entry.isTest) R.string.settings_log_kind_test else R.string.settings_log_kind_real
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (entry.error != null) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            val prayerLabel = PrayerKey.entries
                                .firstOrNull { it.name == entry.prayerKey || it.apiKey == entry.prayerKey }
                                ?.let { stringResource(it.labelResId) }
                                ?: entry.prayerNameAr
                            Text(
                                text = "$prayerLabel ($kindTag)",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = stringResource(R.string.settings_log_times, schedStr, firedStr),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val formattedAudioStatus = AdhanDiagnosticStatus.formatForDisplay(context, entry)
                            if (formattedAudioStatus.isNotBlank()) {
                                Text(
                                    text = stringResource(R.string.settings_log_audio_prefix, formattedAudioStatus),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (!entry.error.isNullOrBlank()) {
                                Text(
                                    text = stringResource(R.string.settings_log_error_prefix, entry.error),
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

@Composable
internal fun SettingsPrayerOffsetsSection(
    state: NusukUiState,
    onAdjustPrayerOffset: (PrayerKey, Int) -> Unit,
    onResetSinglePrayerOffset: (PrayerKey) -> Unit,
    onResetAllPrayerOffsets: () -> Unit
) {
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
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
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

@Composable
internal fun SettingsOemCompatibilitySection(
    batteryOptimizationExempt: Boolean,
    onOpenBatteryOptimization: () -> Unit,
    onOpenOemAutoStart: () -> Unit,
    onOpenXiaomiPopupPermissions: () -> Unit,
    onOpenOemGuide: () -> Unit = {}
) {
    SettingsSectionCard(
        title = "توافق الجهاز والبطارية (${PermissionHelper.manufacturerDisplayName()})"
    ) {
        if (batteryOptimizationExempt) {
            Text(
                text = "استثناء البطارية مفعّل — ملاحظة: السحب من قائمة التطبيقات الأخيرة آمن، لكن لا تضغط «إيقاف إجباري / Force Stop» من إعدادات الهاتف لأن النظام يوقف منبهات أي تطبيق بعده.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Text(
            text = stringResource(PermissionHelper.oemCompatibilityHintRes()),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedButton(
            onClick = onOpenOemGuide,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("settings_open_oem_guide_btn"),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(stringResource(R.string.oem_guide_open_btn))
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

@Composable
internal fun SettingsAppearanceSection(
    isDarkMode: Boolean,
    activePreset: AppThemePreset,
    activePattern: IslamicPatternStyle,
    onSetDarkMode: (Boolean) -> Unit,
    onSelectThemePreset: (AppThemePreset) -> Unit,
    onSelectPatternStyle: (IslamicPatternStyle) -> Unit
) {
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
                checked = isDarkMode,
                onCheckedChange = onSetDarkMode,
                modifier = Modifier.testTag("settings_dark_mode_switch")
            )
        }

        Text(
            text = "لون المظهر",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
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
                                if (selected) Modifier.border(3.dp, Color(preset.secondaryHex), CircleShape)
                                else Modifier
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
                    Text(text = preset.labelAr.substringBefore(" "), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Text(
            text = "الزخرفة الهندسية للخلفية",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IslamicPatternStyle.entries.forEach { style ->
                val selected = style == activePattern
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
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

@Composable
internal fun SettingsAdhanTimingSection(
    state: NusukUiState,
    onSet24Hour: (Boolean) -> Unit,
    onSetAutoAdhan: (Boolean) -> Unit,
    onSetAdhkarBubble: (Boolean) -> Unit,
    onSetFridayKahfReminder: (Boolean) -> Unit,
    onSetPreReminderMinutes: (Int) -> Unit,
    onSetPrayerAdhanEnabled: (PrayerKey, Boolean) -> Unit,
    onSetDownloadOnWifiOnly: (Boolean) -> Unit,
    onSelectMuezzin: (String) -> Unit,
    onTapMuezzinForPreview: (String) -> Unit = onSelectMuezzin,
    onConfirmMuezzin: (String) -> Unit = onSelectMuezzin,
    onToggleMuezzinPreview: (String) -> Unit,
    onDownloadMuezzin: (String) -> Unit,
    onPauseMuezzinDownload: (String) -> Unit,
    onRetryMuezzinDownload: (String) -> Unit,
    onDeleteMuezzinAudio: (String) -> Unit,
    onDeleteAllMuezzinAudio: () -> Unit,
    onOpenLicenseUrl: (String) -> Unit,
    onSelectCalculationMethod: (Int) -> Unit,
    onSelectAsrSchool: (Int) -> Unit,
    onSetHijriOffsetDays: (Int) -> Unit
) {
    SettingsSectionCard(title = "الأذان والتوقيت") {
        SettingsSwitchRow("صيغة 24 ساعة", state.settings.use24HourFormat, "settings_24h_switch", onSet24Hour)
        SettingsSwitchRow(
            "تشغيل الأذان التلقائي للصلوات الخمس",
            state.settings.autoAdhanEnabled,
            "settings_auto_adhan_switch",
            onSetAutoAdhan
        )
        SettingsSwitchRow(
            "فقاعة أذكار الصباح والمساء على الشاشة",
            state.settings.adhkarBubbleEnabled,
            "settings_adhkar_bubble_switch",
            onSetAdhkarBubble
        )
        SettingsSwitchRow(
            "تذكير قراءة سورة الكهف يوم الجمعة",
            state.settings.fridayKahfReminderEnabled,
            "settings_friday_kahf_switch",
            onSetFridayKahfReminder
        )

        Text(
            text = "تنبيه ما قبل الأذان",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

        SettingsMuezzinListBlock(
            state = state,
            onSetDownloadOnWifiOnly = onSetDownloadOnWifiOnly,
            onTapMuezzinForPreview = onTapMuezzinForPreview,
            onConfirmMuezzin = onConfirmMuezzin,
            onToggleMuezzinPreview = onToggleMuezzinPreview,
            onDownloadMuezzin = onDownloadMuezzin,
            onPauseMuezzinDownload = onPauseMuezzinDownload,
            onRetryMuezzinDownload = onRetryMuezzinDownload,
            onDeleteMuezzinAudio = onDeleteMuezzinAudio,
            onDeleteAllMuezzinAudio = onDeleteAllMuezzinAudio,
            onOpenLicenseUrl = onOpenLicenseUrl
        )

        SettingsCalculationBlock(
            methodId = state.settings.methodId,
            asrSchool = state.settings.asrSchool,
            hijriOffsetDays = state.settings.hijriOffsetDays,
            onSelectCalculationMethod = onSelectCalculationMethod,
            onSelectAsrSchool = onSelectAsrSchool,
            onSetHijriOffsetDays = onSetHijriOffsetDays
        )
    }
}

@Composable
private fun SettingsMuezzinListBlock(
    state: NusukUiState,
    onSetDownloadOnWifiOnly: (Boolean) -> Unit,
    onTapMuezzinForPreview: (String) -> Unit,
    onConfirmMuezzin: (String) -> Unit,
    onToggleMuezzinPreview: (String) -> Unit,
    onDownloadMuezzin: (String) -> Unit,
    onPauseMuezzinDownload: (String) -> Unit,
    onRetryMuezzinDownload: (String) -> Unit,
    onDeleteMuezzinAudio: (String) -> Unit,
    onDeleteAllMuezzinAudio: () -> Unit,
    onOpenLicenseUrl: (String) -> Unit
) {
    Text(
        text = "المؤذن المفضل والأصوات دون إنترنت",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    SettingsSwitchRow(
        label = "تحميل أصوات الأذان عبر Wi-Fi فقط",
        checked = state.settings.downloadOnWifiOnly,
        testTag = "settings_adhan_wifi_only",
        onCheckedChange = onSetDownloadOnWifiOnly
    )
    Text(
        text = "لا يتم تحميل أي صوت تلقائيًا ولا يُستخدم الإنترنت وقت الأذان. عند غياب الملف المحلي يعمل الصوت الافتراضي فورًا.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    val bundledGroup = state.muezzinCatalog.filter { it.isBundled || it.isDefault }
    val optionalGroup = state.muezzinCatalog.filterNot { it.isBundled || it.isDefault }

    val renderMuezzin: @Composable (ly.zadalmuslim.app.model.MuezzinDownloadInfo) -> Unit = { m ->
        val isBuiltIn = m.isBundled || m.isDefault
        val isThisPlaying = state.previewingMuezzinId == m.id && state.isPreviewingAdhan
        val isThisLoading = state.previewingMuezzinId == m.id && state.isPreviewLoadingAdhan
        val isPreviewSelected = state.selectedPreviewMuezzinId == m.id || isThisPlaying || isThisLoading
        val dlState = state.muezzinDownloadStates[m.id]
            ?: MuezzinDownloadState(
                muezzinId = m.id,
                status = if (isBuiltIn) AdhanDownloadStatus.DOWNLOADED
                else if (m.audioUrl.isNullOrBlank()) AdhanDownloadStatus.UNAVAILABLE
                else AdhanDownloadStatus.NOT_DOWNLOADED,
                progressPercent = if (isBuiltIn) 100 else 0,
                isOfflineReady = isBuiltIn
            )
        MuezzinOptionRow(
            info = m,
            downloadState = dlState,
            selected = state.settings.muezzinId == m.id,
            isPreviewSelected = isPreviewSelected,
            isPendingDefault = state.pendingDefaultMuezzinId == m.id,
            isPlaying = isThisPlaying,
            isLoading = isThisLoading,
            previewErrorMessage = if (state.previewingMuezzinId == m.id || state.selectedPreviewMuezzinId == m.id) {
                state.previewErrorMessage
            } else null,
            rowTestTag = "settings_muezzin_${m.id}",
            playTestTag = "settings_muezzin_play_${m.id}",
            confirmTestTag = "settings_muezzin_confirm_${m.id}",
            onSelect = { onTapMuezzinForPreview(m.id) },
            onConfirm = { onConfirmMuezzin(m.id) },
            onTogglePreview = { onToggleMuezzinPreview(m.id) },
            onDownload = { onDownloadMuezzin(m.id) },
            onPause = { onPauseMuezzinDownload(m.id) },
            onRetry = { onRetryMuezzinDownload(m.id) },
            onDelete = { onDeleteMuezzinAudio(m.id) },
            onOpenLicense = onOpenLicenseUrl
        )
    }

    if (bundledGroup.isNotEmpty()) {
        Text(
            text = stringResource(R.string.muezzin_group_bundled),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        bundledGroup.forEach { renderMuezzin(it) }
    }
    if (optionalGroup.isNotEmpty()) {
        Text(
            text = stringResource(R.string.muezzin_group_optional),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        optionalGroup.forEach { renderMuezzin(it) }
    }
    val hasRemovableAdhanAudio = optionalGroup.any { info ->
        !AdhanManifestRepository.isBuiltInDefaultId(info.id) && run {
            val st = state.muezzinDownloadStates[info.id]
            st != null && (st.isOfflineReady || st.downloadedBytes > 0L)
        }
    }
    if (hasRemovableAdhanAudio) {
        TextButton(
            onClick = onDeleteAllMuezzinAudio,
            modifier = Modifier.testTag("settings_delete_all_adhan_audio_btn")
        ) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = "حذف جميع أصوات الأذان المحمّلة", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun SettingsCalculationBlock(
    methodId: Int,
    asrSchool: Int,
    hijriOffsetDays: Int,
    onSelectCalculationMethod: (Int) -> Unit,
    onSelectAsrSchool: (Int) -> Unit,
    onSetHijriOffsetDays: (Int) -> Unit
) {
    Text(
        text = "طريقة الحساب الفلكية",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    NusukCatalog.calculationMethods.take(6).forEach { method ->
        SelectableOptionRow(
            title = method.nameAr,
            subtitle = null,
            selected = methodId == method.id,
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
        selected = asrSchool == 0,
        testTag = "settings_asr_school_0",
        onClick = { onSelectAsrSchool(0) }
    )
    SelectableOptionRow(
        title = "حنفي",
        subtitle = null,
        selected = asrSchool == 1,
        testTag = "settings_asr_school_1",
        onClick = { onSelectAsrSchool(1) }
    )

    Text(
        text = "تعديل التاريخ الهجري",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(
            -2 to "\u2066-2\u2069",
            -1 to "\u2066-1\u2069",
            0 to "0",
            1 to "\u2066+1\u2069",
            2 to "\u2066+2\u2069"
        ).forEach { (offset, label) ->
            FilterChip(
                selected = hijriOffsetDays == offset,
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

@Composable
internal fun SettingsMushafQariSection(
    activeEdition: MushafEdition,
    qariId: String,
    onSelectMushafEdition: (MushafEdition) -> Unit,
    onSelectQari: (String) -> Unit
) {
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
                selected = qariId == qari.id,
                testTag = "settings_qari_${qari.id}",
                onClick = { onSelectQari(qari.id) }
            )
        }
    }
}

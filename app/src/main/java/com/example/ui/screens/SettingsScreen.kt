package com.example.ui.screens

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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AppThemePreset
import com.example.model.IslamicPatternStyle
import com.example.model.MushafEdition
import com.example.model.NusukCatalog
import com.example.ui.components.IslamicPatternCanvas
import com.example.viewmodel.NusukUiState

@Composable
fun SettingsScreen(
    state: NusukUiState,
    onOpenPermissionsDialog: () -> Unit,
    onSendPermissionGuides: () -> Unit,
    onTestOverlayBubble: (String) -> Unit,
    onTestFullScreenAdhan: () -> Unit,
    onSelectThemePreset: (AppThemePreset) -> Unit,
    onSelectPatternStyle: (IslamicPatternStyle) -> Unit,
    onSetDarkMode: (Boolean) -> Unit,
    onSet24Hour: (Boolean) -> Unit,
    onSetAutoAdhan: (Boolean) -> Unit,
    onSetAdhkarBubble: (Boolean) -> Unit,
    onSelectMuezzin: (String) -> Unit,
    onSelectCalculationMethod: (Int) -> Unit,
    onSelectMushafEdition: (MushafEdition) -> Unit,
    onSelectQari: (String) -> Unit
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
                        color = MaterialTheme.colorScheme.primary
                    )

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
                            Text("تجربة فقاعة الشاشة")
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
                            Text("تجربة الأذان")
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

                    Text(
                        text = "المؤذن المفضل",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    NusukCatalog.muezzins.forEach { m ->
                        SelectableOptionRow(
                            title = m.nameAr,
                            subtitle = m.originAr,
                            selected = state.settings.muezzinId == m.id,
                            testTag = "settings_muezzin_${m.id}",
                            onClick = { onSelectMuezzin(m.id) }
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

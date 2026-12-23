package ly.zadalmuslim.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import ly.zadalmuslim.app.nativealarm.PermissionHelper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ly.zadalmuslim.app.model.PermissionAuditState

@Composable
fun PermissionsOnboardingDialog(
    audit: PermissionAuditState,
    onRequestNotifications: () -> Unit,
    onRequestLocation: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onOpenFullScreenIntentSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenOemAutoStart: () -> Unit = {},
    onOpenXiaomiPopupPermissions: () -> Unit = {},
    onSendGuideNotifications: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "تفعيل صلاحيات زاد المسلم الأساسية",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "لضمان عمل الأذان في وقته وظهور فقاعة الأذكار العائمة وتحديد القبلة بدقة، فعّل الصلاحيات الأساسية التالية:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                PermissionRowItem(
                    icon = Icons.Rounded.Notifications,
                    title = "الإشعارات والتنبيهات",
                    subtitle = "لتنبيهات قبل الصلاة والأذكار وصوت الأذان",
                    granted = audit.notificationsGranted,
                    testTag = "perm_dialog_notifications_btn",
                    onClick = onRequestNotifications
                )

                PermissionRowItem(
                    icon = Icons.Rounded.Alarm,
                    title = "المنبهات والتذكيرات الدقيقة",
                    subtitle = "أساسي في أندرويد 14+ لتشغيل الأذان في الثانية الدقيقة",
                    granted = audit.exactAlarmGranted,
                    testTag = "perm_dialog_exact_alarm_btn",
                    onClick = onOpenExactAlarmSettings
                )

                PermissionRowItem(
                    icon = Icons.Rounded.Fullscreen,
                    title = "نافذة الأذان بملء الشاشة",
                    subtitle = "لفتح شاشة الأذان على شاشة القفل تلقائياً",
                    granted = audit.fullScreenIntentGranted,
                    testTag = "perm_dialog_fullscreen_btn",
                    onClick = onOpenFullScreenIntentSettings
                )

                PermissionRowItem(
                    icon = Icons.Rounded.Layers,
                    title = "الظهور فوق التطبيقات",
                    subtitle = "لإظهار فقاعة أذكار الصباح والمساء على الشاشة",
                    granted = audit.overlayGranted,
                    testTag = "perm_dialog_overlay_btn",
                    onClick = onOpenOverlaySettings
                )

                PermissionRowItem(
                    icon = Icons.Rounded.LocationOn,
                    title = "الموقع الجغرافي (GPS)",
                    subtitle = "لحساب مواقيت الصلاة واتجاه القبلة لمدينتك",
                    granted = audit.locationGranted,
                    testTag = "perm_dialog_location_btn",
                    onClick = onRequestLocation
                )

                PermissionRowItem(
                    icon = Icons.Rounded.BatterySaver,
                    title = "استثناء البطارية (${PermissionHelper.manufacturerDisplayName()})",
                    subtitle = "اختر «لا توجد قيود / غير مقيد» لمنع إغلاق الأذان في الخلفية",
                    granted = audit.batteryOptimizationExempt,
                    testTag = "perm_dialog_battery_btn",
                    onClick = onOpenBatterySettings
                )

                PermissionRowItem(
                    icon = Icons.Rounded.PhoneAndroid,
                    title = "التشغيل التلقائي (${PermissionHelper.manufacturerDisplayName()})",
                    subtitle = androidx.compose.ui.res.stringResource(PermissionHelper.oemCompatibilityHintRes()),
                    granted = false,
                    buttonLabel = "فتح",
                    testTag = "perm_dialog_autostart_btn",
                    onClick = onOpenOemAutoStart
                )

                if (PermissionHelper.isXiaomiFamily()) {
                    PermissionRowItem(
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        title = "أذونات شاومي الإضافية (مهم)",
                        subtitle = "فعّل «العرض على شاشة القفل» و«عرض النوافذ المنبثقة أثناء التشغيل بالخلفية»",
                        granted = false,
                        buttonLabel = "فتح",
                        testTag = "perm_dialog_xiaomi_popup_btn",
                        onClick = onOpenXiaomiPopupPermissions
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                FilledTonalButton(
                    onClick = onSendGuideNotifications,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("perm_dialog_send_guides_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("إرسال إشعارات الدليل لشرح الخطوات")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.testTag("perm_dialog_done_btn")
            ) {
                Text("تم")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("perm_dialog_later_btn")
            ) {
                Text("لاحقاً")
            }
        }
    )
}

@Composable
private fun PermissionRowItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    testTag: String,
    buttonLabel: String = "تفعيل",
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (granted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (granted) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "مفعل",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            } else {
                FilledTonalButton(
                    onClick = onClick,
                    modifier = Modifier
                        .height(40.dp)
                        .testTag(testTag)
                ) {
                    Text(buttonLabel, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

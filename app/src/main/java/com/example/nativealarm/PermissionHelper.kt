package com.example.nativealarm

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.model.PermissionAuditState

object PermissionHelper {
    const val CHANNEL_PERMISSIONS_GUIDE = "nusuk_permissions_guide"
    const val CHANNEL_ADHAN_ALARM = "nusuk_adhan_alarm_v2"
    const val CHANNEL_BUBBLE_FGS = "nusuk_bubble_fgs"

    fun ensureNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val adhanChannel = NotificationChannel(
            CHANNEL_ADHAN_ALARM,
            context.getString(R.string.adhan_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "تنبيهات الأذان الكاملة عند دخول وقت الصلاة"
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            enableVibration(true)
            setBypassDnd(true)
            setSound(null, null) // AdhanAlarmActivity manages alarm stream audio directly
        }

        val bubbleChannel = NotificationChannel(
            CHANNEL_BUBBLE_FGS,
            context.getString(R.string.bubble_fgs_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "إبقاء فقاعة تذكير الأذكار العائمة نشطة حتى يفتحها المستخدم"
            setShowBadge(false)
        }

        val guideChannel = NotificationChannel(
            CHANNEL_PERMISSIONS_GUIDE,
            context.getString(R.string.permissions_guide_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "خطوات تفعيل صلاحيات الأذان والفقاعة العائمة والموقع"
            enableVibration(true)
        }

        nm.createNotificationChannels(listOf(adhanChannel, bubbleChannel, guideChannel))
    }

    fun auditPermissions(context: Context): PermissionAuditState {
        val notificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

        val fineGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val locationGranted = fineGranted || coarseGranted

        val overlayGranted = Settings.canDrawOverlays(context)

        val exactAlarmGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.canScheduleExactAlarms()
        } else {
            true
        }

        val fullScreenIntentGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.canUseFullScreenIntent()
        } else {
            true
        }

        return PermissionAuditState(
            notificationsGranted = notificationsGranted,
            locationGranted = locationGranted,
            overlayGranted = overlayGranted,
            exactAlarmGranted = exactAlarmGranted,
            fullScreenIntentGranted = fullScreenIntentGranted
        )
    }

    fun overlaySettingsIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun exactAlarmSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            appDetailsSettingsIntent(context)
        }
    }

    fun fullScreenIntentSettings(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Intent(
                Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            appNotificationSettingsIntent(context)
        }
    }

    fun appNotificationSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            appDetailsSettingsIntent(context)
        }
    }

    fun appDetailsSettingsIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun sendMissingPermissionGuideNotifications(context: Context) {
        ensureNotificationChannels(context)
        val audit = auditPermissions(context)
        if (!audit.notificationsGranted) return

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (!audit.overlayGranted) {
            val pi = PendingIntent.getActivity(
                context,
                9001,
                overlaySettingsIntent(context),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val n = NotificationCompat.Builder(context, CHANNEL_PERMISSIONS_GUIDE)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("تفعيل فقاعة الأذكار العائمة")
                .setContentText("اضغط هنا للسماح بالظهور فوق التطبيقات الأخرى")
                .setStyle(
                    NotificationCompat.BigTextStyle().bigText(
                        "لإظهار فقاعة أذكار الصباح والمساء فوق شاشة الهاتف: اضغط على هذا الإشعار، ثم ابحث عن «نُسك» وفعّل خيار «السماح بالعرض فوق التطبيقات الأخرى»."
                    )
                )
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            nm.notify(9001, n)
        }

        if (!audit.exactAlarmGranted) {
            val pi = PendingIntent.getActivity(
                context,
                9002,
                exactAlarmSettingsIntent(context),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val n = NotificationCompat.Builder(context, CHANNEL_PERMISSIONS_GUIDE)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("تفعيل منبه الأذان الدقيق")
                .setContentText("اضغط هنا للسماح بضبط المنبهات في وقت الصلاة تماماً")
                .setStyle(
                    NotificationCompat.BigTextStyle().bigText(
                        "لضمان رفع الأذان في الثانية الدقيقة لدخول وقت الصلاة: اضغط على هذا الإشعار وفعّل «السماح بضبط المنبهات والتذكيرات»."
                    )
                )
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            nm.notify(9002, n)
        }

        if (!audit.fullScreenIntentGranted) {
            val pi = PendingIntent.getActivity(
                context,
                9003,
                fullScreenIntentSettings(context),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val n = NotificationCompat.Builder(context, CHANNEL_PERMISSIONS_GUIDE)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("تفعيل نافذة الأذان بملء الشاشة")
                .setContentText("اضغط هنا للسماح بفتح شاشة الأذان على شاشة القفل")
                .setStyle(
                    NotificationCompat.BigTextStyle().bigText(
                        "لتظهر نافذة الأذان كاملة عند دخول وقت الصلاة حتى لو كان الهاتف مقفلاً: اضغط على هذا الإشعار وفعّل «إشعارات ملء الشاشة»."
                    )
                )
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            nm.notify(9003, n)
        }

        if (!audit.locationGranted) {
            val pi = PendingIntent.getActivity(
                context,
                9004,
                appDetailsSettingsIntent(context),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val n = NotificationCompat.Builder(context, CHANNEL_PERMISSIONS_GUIDE)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("تفعيل صلاحية الموقع للقبلة والمواقيت")
                .setContentText("اضغط هنا لتفعيل الموقع من إعدادات التطبيق")
                .setStyle(
                    NotificationCompat.BigTextStyle().bigText(
                        "لحساب زاوية القبلة بدقة ومواقيت الصلاة لمدينتك تلقائياً: اضغط على هذا الإشعار -> الأذونات -> الموقع -> السماح أثناء استخدام التطبيق."
                    )
                )
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            nm.notify(9004, n)
        }
    }
}

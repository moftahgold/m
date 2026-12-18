package ly.zadalmuslim.app.nativealarm

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.model.PermissionAuditState

object PermissionHelper {
    const val CHANNEL_PERMISSIONS_GUIDE = "nusuk_permissions_guide"
    const val CHANNEL_ADHAN_ALARM = "nusuk_adhan_alarm_v2"
    const val CHANNEL_ADHAN_FALLBACK = "nusuk_adhan_fallback_v1"
    const val CHANNEL_ADHKAR_REMINDERS = "nusuk_adhkar_reminders_v1"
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
            setSound(null, null) // AdhanAlarmService / AdhanAlarmActivity manages alarm stream audio directly
        }

        val alarmSoundUri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
            ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
        val alarmAudioAttrs = android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_ALARM)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val adhanFallbackChannel = NotificationChannel(
            CHANNEL_ADHAN_FALLBACK,
            context.getString(R.string.adhan_fallback_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "صوت تنبيه احتياطي للأذان عند تقييد التشغيل في الخلفية"
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            enableVibration(true)
            setBypassDnd(true)
            if (alarmSoundUri != null) {
                setSound(alarmSoundUri, alarmAudioAttrs)
            }
        }

        val adhkarRemindersChannel = NotificationChannel(
            CHANNEL_ADHKAR_REMINDERS,
            context.getString(R.string.adhkar_reminders_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "تذكيرات أذكار الصباح والمساء وسورة الكهف"
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            enableVibration(true)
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

        nm.createNotificationChannels(
            listOf(
                adhanChannel,
                adhanFallbackChannel,
                adhkarRemindersChannel,
                bubbleChannel,
                guideChannel
            )
        )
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

        val batteryOptimizationExempt = runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.isIgnoringBatteryOptimizations(context.packageName)
        }.onFailure { err ->
            Log.w("ZadAlarm", "PermissionHelper.auditPermissions battery exemption check failed", err)
        }.getOrDefault(false)

        return PermissionAuditState(
            notificationsGranted = notificationsGranted,
            locationGranted = locationGranted,
            overlayGranted = overlayGranted,
            exactAlarmGranted = exactAlarmGranted,
            fullScreenIntentGranted = fullScreenIntentGranted,
            batteryOptimizationExempt = batteryOptimizationExempt
        )
    }

    fun isXiaomiFamily(): Boolean {
        val m = Build.MANUFACTURER.orEmpty().lowercase()
        val brand = Build.BRAND.orEmpty().lowercase()
        return m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") ||
            brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco")
    }

    fun manufacturerDisplayName(): String {
        val m = Build.MANUFACTURER.orEmpty().trim()
        return if (m.isBlank()) "Android" else m.replaceFirstChar { it.uppercase() }
    }

    fun oemCompatibilityHint(): String {
        val m = Build.MANUFACTURER.orEmpty().lowercase()
        return when {
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") ->
                "أجهزة شاومي (MIUI / HyperOS): لضمان الأذان والفقاعات، فعّل 1) التشغيل التلقائي 2) البطارية: لا توجد قيود 3) أذونات أخرى: العرض على شاشة القفل + النوافذ المنبثقة أثناء التشغيل بالخلفية."
            m.contains("huawei") || m.contains("honor") ->
                "أجهزة هواوي وهونر: أوقف «إدارة التطبيقات تلقائياً» في إعدادات البطارية، وفعّل التشغيل في الخلفية والتشغيل التلقائي."
            m.contains("oppo") || m.contains("realme") || m.contains("oneplus") ->
                "أجهزة أوبو وريلمي وون بلس: فعّل «السماح بالنشاط في الخلفية» و«التشغيل التلقائي» من إدارة البطارية."
            m.contains("vivo") || m.contains("iqoo") ->
                "أجهزة فيفو: فعّل «استهلاك الطاقة العالي في الخلفية» والتشغيل التلقائي لضمان ظهور الأذان."
            m.contains("samsung") ->
                "أجهزة سامسونج (One UI): أضف التطبيق إلى «التطبيقات غير الموضوعة في وضع السكون» واختر «غير مقيد» للبطارية."
            m.contains("tecno") || m.contains("infinix") || m.contains("itel") ->
                "أجهزة تكنو وإنفنكس: فعّل «التشغيل التلقائي» واستثنِ التطبيق من توفير البطارية."
            else ->
                "لضمان عمل الأذان والفقاعات بدقة على جميع الإصدارات، فعّل الإشعارات والمنبهات الدقيقة واستثنِ التطبيق من تحسينات البطارية."
        }
    }

    fun nextCriticalPermissionLabel(audit: PermissionAuditState, adhkarBubbleEnabled: Boolean): String? = when {
        !audit.notificationsGranted -> "تفعيل الإشعارات الآن"
        !audit.exactAlarmGranted -> "تفعيل المنبهات الدقيقة الآن"
        !audit.fullScreenIntentGranted -> "تفعيل شاشة القفل الآن"
        !audit.batteryOptimizationExempt -> "استثناء البطارية (لا توجد قيود)"
        adhkarBubbleEnabled && !audit.overlayGranted -> "تفعيل الظهور فوق التطبيقات"
        else -> null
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

    fun batteryOptimizationListIntent(): Intent {
        return Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun safeLaunchIntent(context: Context, vararg candidates: Intent) {
        for (intent in candidates) {
            val launched = runCatching {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }.onFailure { err ->
                Log.w("ZadAlarm", "PermissionHelper.safeLaunchIntent candidate failed: ${intent.action ?: intent.component}", err)
            }.isSuccess
            if (launched) return
        }
        runCatching { context.startActivity(appDetailsSettingsIntent(context)) }
            .onFailure { detailsErr ->
                Log.w("ZadAlarm", "PermissionHelper.safeLaunchIntent appDetails fallback failed", detailsErr)
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }.onFailure { settingsErr ->
                    Log.e("ZadAlarm", "PermissionHelper.safeLaunchIntent ACTION_SETTINGS fallback failed", settingsErr)
                }
            }
    }

    fun openOverlaySettings(context: Context) {
        safeLaunchIntent(
            context,
            overlaySettingsIntent(context),
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        )
    }

    fun openExactAlarmSettings(context: Context) {
        safeLaunchIntent(
            context,
            exactAlarmSettingsIntent(context),
            appDetailsSettingsIntent(context)
        )
    }

    fun openFullScreenIntentSettings(context: Context) {
        safeLaunchIntent(
            context,
            fullScreenIntentSettings(context),
            appNotificationSettingsIntent(context)
        )
    }

    fun openAppNotificationSettings(context: Context) {
        safeLaunchIntent(
            context,
            appNotificationSettingsIntent(context),
            appDetailsSettingsIntent(context)
        )
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val candidates = buildList {
            if (isXiaomiFamily()) {
                add(
                    Intent().apply {
                        component = ComponentName(
                            "com.miui.powerkeeper",
                            "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"
                        )
                        putExtra("package_name", context.packageName)
                        putExtra("package_label", context.getString(R.string.app_name))
                    }
                )
            }
            add(batteryOptimizationListIntent())
            add(appDetailsSettingsIntent(context))
        }
        safeLaunchIntent(context, *candidates.toTypedArray())
    }

    fun openXiaomiBackgroundPopupPermissions(context: Context) {
        val candidates = arrayOf(
            Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                setClassName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.permissions.PermissionsEditorActivity"
                )
                putExtra("extra_pkgname", context.packageName)
            },
            Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                setClassName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.permissions.AppPermissionsEditorActivity"
                )
                putExtra("extra_pkgname", context.packageName)
            },
            Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                putExtra("extra_pkgname", context.packageName)
            },
            appDetailsSettingsIntent(context)
        )
        safeLaunchIntent(context, *candidates)
    }

    fun openOemAutoStartSettings(context: Context) {
        val m = Build.MANUFACTURER.orEmpty().lowercase()
        val brand = Build.BRAND.orEmpty().lowercase()
        val oemCandidates = buildList {
            when {
                m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") ||
                    brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco") -> {
                    add(
                        Intent().setComponent(
                            ComponentName(
                                "com.miui.securitycenter",
                                "com.miui.permcenter.autostart.AutoStartManagementActivity"
                            )
                        )
                    )
                }
                m.contains("huawei") || m.contains("honor") ||
                    brand.contains("huawei") || brand.contains("honor") -> {
                    add(
                        Intent().setComponent(
                            ComponentName(
                                "com.huawei.systemmanager",
                                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
                            )
                        )
                    )
                    add(
                        Intent().setComponent(
                            ComponentName(
                                "com.hihonor.systemmanager",
                                "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
                            )
                        )
                    )
                    add(
                        Intent().setComponent(
                            ComponentName(
                                "com.huawei.systemmanager",
                                "com.huawei.systemmanager.optimize.process.ProtectActivity"
                            )
                        )
                    )
                }
                m.contains("oppo") || m.contains("realme") || m.contains("oneplus") ||
                    brand.contains("oppo") || brand.contains("realme") || brand.contains("oneplus") -> {
                    add(
                        Intent().setComponent(
                            ComponentName(
                                "com.oplus.safecenter",
                                "com.oplus.safecenter.permission.startup.StartupAppListActivity"
                            )
                        )
                    )
                    add(
                        Intent().setComponent(
                            ComponentName(
                                "com.coloros.safecenter",
                                "com.coloros.safecenter.permission.startup.StartupAppListActivity"
                            )
                        )
                    )
                    add(
                        Intent().setComponent(
                            ComponentName(
                                "com.coloros.safecenter",
                                "com.coloros.safecenter.startupapp.StartupAppListActivity"
                            )
                        )
                    )
                }
                m.contains("vivo") || m.contains("iqoo") ||
                    brand.contains("vivo") || brand.contains("iqoo") -> {
                    add(
                        Intent().setComponent(
                            ComponentName(
                                "com.vivo.permissionmanager",
                                "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
                            )
                        )
                    )
                    add(
                        Intent().setComponent(
                            ComponentName(
                                "com.iqoo.secure",
                                "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"
                            )
                        )
                    )
                }
                m.contains("samsung") || brand.contains("samsung") -> {
                    add(
                        Intent().setComponent(
                            ComponentName(
                                "com.samsung.android.lool",
                                "com.samsung.android.sm.battery.ui.BatteryActivity"
                            )
                        )
                    )
                    add(
                        Intent().setComponent(
                            ComponentName(
                                "com.samsung.android.lool",
                                "com.samsung.android.sm.ui.battery.BatteryActivity"
                            )
                        )
                    )
                }
                m.contains("tecno") || m.contains("infinix") || m.contains("itel") -> {
                    add(
                        Intent().setComponent(
                            ComponentName(
                                "com.transsion.phonemaster",
                                "com.cyin.himgr.autostart.AutoStartActivity"
                            )
                        )
                    )
                }
            }
            add(batteryOptimizationListIntent())
            add(appDetailsSettingsIntent(context))
        }.toTypedArray()
        safeLaunchIntent(context, *oemCandidates)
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
                .setSmallIcon(R.drawable.ic_stat_mosque)
                .setContentTitle("تفعيل فقاعة الأذكار العائمة")
                .setContentText("اضغط هنا للسماح بالظهور فوق التطبيقات الأخرى")
                .setStyle(
                    NotificationCompat.BigTextStyle().bigText(
                        "لإظهار فقاعة أذكار الصباح والمساء فوق شاشة الهاتف: اضغط على هذا الإشعار، ثم ابحث عن «زاد المسلم» وفعّل خيار «السماح بالعرض فوق التطبيقات الأخرى»."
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
                .setSmallIcon(R.drawable.ic_stat_mosque)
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
                .setSmallIcon(R.drawable.ic_stat_mosque)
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
                .setSmallIcon(R.drawable.ic_stat_mosque)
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

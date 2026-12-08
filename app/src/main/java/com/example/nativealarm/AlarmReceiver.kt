package com.example.nativealarm

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.NusukPreferences
import com.example.model.NusukCatalog
import com.example.model.PrayerKey

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        PermissionHelper.ensureNotificationChannels(context)
        when (intent.action) {
            AlarmScheduler.ACTION_PRAYER_ADHAN -> {
                val keyName = intent.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY)
                val prayerKey = PrayerKey.entries.firstOrNull { it.name == keyName } ?: PrayerKey.FAJR
                triggerAdhanAlarm(context, prayerKey)
                AlarmScheduler.rescheduleAll(context)
            }
            AlarmScheduler.ACTION_PRE_PRAYER_REMINDER -> {
                val keyName = intent.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY)
                val prayerKey = PrayerKey.entries.firstOrNull { it.name == keyName } ?: PrayerKey.FAJR
                val minutes = intent.getIntExtra(AlarmScheduler.EXTRA_PRE_REMINDER_MINUTES, 10)
                triggerPrePrayerReminder(context, prayerKey, minutes)
                AlarmScheduler.rescheduleAll(context)
            }
            AlarmScheduler.ACTION_ADHKAR_BUBBLE -> {
                val category = intent.getStringExtra(AlarmScheduler.EXTRA_ADHKAR_CATEGORY) ?: "morning"
                triggerAdhkarBubble(context, category)
                AlarmScheduler.rescheduleAll(context)
            }
            AlarmScheduler.ACTION_FRIDAY_KAHF -> {
                triggerFridayKahfReminder(context)
                AlarmScheduler.rescheduleAll(context)
            }
        }
    }

    private fun triggerAdhanAlarm(context: Context, prayerKey: PrayerKey) {
        val settings = NusukPreferences(context).load()
        val muezzin = NusukCatalog.muezzins.firstOrNull { it.id == settings.muezzinId }
            ?: NusukCatalog.muezzins.first()

        val alarmIntent = Intent(context, AdhanAlarmActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, prayerKey.nameAr)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, muezzin.id)
            putExtra(AdhanAlarmActivity.EXTRA_CITY_NAME, settings.cityNameAr)
            putExtra(AdhanAlarmActivity.EXTRA_IS_TEST, false)
        }

        val fullScreenPending = PendingIntent.getActivity(
            context,
            3000 + prayerKey.ordinal,
            alarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = NotificationCompat.Builder(context, PermissionHelper.CHANNEL_ADHAN_ALARM)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("حان الآن موعد أذان ${prayerKey.nameAr}")
            .setContentText("${muezzin.nameAr} • ${settings.cityNameAr}")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setFullScreenIntent(fullScreenPending, true)
            .setContentIntent(fullScreenPending)
            .build()

        nm.notify(AdhanAlarmActivity.ADHAN_NOTIFICATION_ID, notification)

        // Also start directly when possible (e.g. if overlay permission is granted or foreground)
        if (Settings.canDrawOverlays(context) || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            runCatching { context.startActivity(alarmIntent) }
        }
    }

    private fun triggerPrePrayerReminder(context: Context, prayerKey: PrayerKey, minutes: Int) {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pi = PendingIntent.getActivity(
            context,
            3500 + prayerKey.ordinal,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = NotificationCompat.Builder(context, PermissionHelper.CHANNEL_PERMISSIONS_GUIDE)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("اقترب موعد صلاة ${prayerKey.nameAr}")
            .setContentText("متبقي $minutes دقائق على دخول وقت الصلاة — تهيأ للوضوء")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        nm.notify(3500 + prayerKey.ordinal, notification)
    }

    private fun triggerFridayKahfReminder(context: Context) {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(MainActivity.EXTRA_OPEN_MUSHAF_PAGE, 293)
        }
        val pi = PendingIntent.getActivity(
            context,
            4050,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = NotificationCompat.Builder(context, PermissionHelper.CHANNEL_PERMISSIONS_GUIDE)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("جمعة مباركة • تذكير سورة الكهف")
            .setContentText("اضغط لفتح سورة الكهف مباشرة في المصحف، وأكثر من الصلاة على النبي ﷺ")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        nm.notify(4050, notification)
    }

    private fun triggerAdhkarBubble(context: Context, category: String) {
        val startedOverlayService = if (Settings.canDrawOverlays(context)) {
            runCatching {
                val serviceIntent = Intent(context, FloatingBubbleService::class.java).apply {
                    putExtra(FloatingBubbleService.EXTRA_CATEGORY, category)
                }
                ContextCompat.startForegroundService(context, serviceIntent)
            }.isSuccess
        } else {
            false
        }

        if (!startedOverlayService) {
            val label = if (category == "evening") "أذكار المساء" else "أذكار الصباح"
            val openIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(MainActivity.EXTRA_OPEN_ADHKAR, category)
            }
            val pi = PendingIntent.getActivity(
                context,
                4001,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val n = NotificationCompat.Builder(context, PermissionHelper.CHANNEL_ADHAN_ALARM)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("تذكير $label")
                .setContentText("اضغط لقراءة $label وتحصين يومك")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setOngoing(true)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            nm.notify(4001, n)
        }
    }
}

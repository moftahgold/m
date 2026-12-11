package com.example.nativealarm

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.widget.NusukPrayerWidgetProvider

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON",
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_USER_UNLOCKED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                runCatching {
                    PermissionHelper.ensureNotificationChannels(context)
                    AlarmScheduler.rescheduleAll(context)
                    NusukPrayerWidgetProvider.requestUpdate(context)
                    val pendingCat = com.example.data.NusukPreferences(context).getPendingAdhkarBubbleCategory()
                    if (pendingCat != null && android.provider.Settings.canDrawOverlays(context)) {
                        val bubbleIntent = Intent(context, FloatingBubbleService::class.java).apply {
                            putExtra(FloatingBubbleService.EXTRA_CATEGORY, pendingCat)
                        }
                        runCatching {
                            androidx.core.content.ContextCompat.startForegroundService(context, bubbleIntent)
                        }
                    }
                }
            }
        }
    }
}

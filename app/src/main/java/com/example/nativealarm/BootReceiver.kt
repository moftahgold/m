package com.example.nativealarm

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
            Intent.ACTION_TIMEZONE_CHANGED -> {
                runCatching {
                    PermissionHelper.ensureNotificationChannels(context)
                    AlarmScheduler.rescheduleAll(context)
                    NusukPrayerWidgetProvider.requestUpdate(context)
                }
            }
        }
    }
}

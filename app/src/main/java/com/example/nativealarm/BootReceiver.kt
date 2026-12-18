package com.example.nativealarm

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.widget.NusukPrayerWidgetProvider

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        Log.i("ZadAlarm", "BootReceiver.onReceive: action=$action")
        when (action) {
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON",
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_USER_UNLOCKED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                runCatching {
                    if (action == Intent.ACTION_TIME_CHANGED ||
                        action == Intent.ACTION_TIMEZONE_CHANGED
                    ) {
                        Log.i("ZadAlarm", "BootReceiver: clearing cached timings due to $action")
                        com.example.data.NusukPreferences(context).clearCachedTimings()
                    }
                    PermissionHelper.ensureNotificationChannels(context)
                    AlarmScheduler.rescheduleAll(context)
                    AdhanWorkScheduler.ensurePeriodicSyncAndAudio(context)
                    val settings = com.example.data.NusukPreferences(context).load()
                    val muezzin = com.example.model.NusukCatalog.muezzins.firstOrNull { it.id == settings.muezzinId }
                    if (muezzin?.audioUrl != null &&
                        com.example.util.AdhanAudioCache.getCachedFile(context, muezzin.id) == null
                    ) {
                        AdhanWorkScheduler.enqueueAudioPrefetch(context, muezzin.id)
                    }
                    NusukPrayerWidgetProvider.requestUpdate(context)
                    val pendingCat = com.example.data.NusukPreferences(context).getPendingAdhkarBubbleCategory()
                    if (pendingCat != null && android.provider.Settings.canDrawOverlays(context)) {
                        val bubbleIntent = Intent(context, FloatingBubbleService::class.java).apply {
                            putExtra(FloatingBubbleService.EXTRA_CATEGORY, pendingCat)
                        }
                        runCatching {
                            androidx.core.content.ContextCompat.startForegroundService(context, bubbleIntent)
                            Log.i("ZadAlarm", "BootReceiver: restored pending Adhkar bubble ($pendingCat)")
                        }.onFailure { err ->
                            Log.w("ZadAlarm", "BootReceiver: failed restoring FloatingBubbleService ($pendingCat)", err)
                        }
                    }
                }.onFailure { err ->
                    Log.e("ZadAlarm", "BootReceiver.onReceive failed handling action=$action", err)
                }
            }
            else -> {
                Log.w("ZadAlarm", "BootReceiver.onReceive ignored unexpected action=$action")
            }
        }
    }
}

package ly.zadalmuslim.app.nativealarm

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import ly.zadalmuslim.app.widget.ZadPrayerWidgetProvider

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
                    val prefs = ly.zadalmuslim.app.data.NusukPreferences(context)
                    if (action == Intent.ACTION_TIME_CHANGED ||
                        action == Intent.ACTION_TIMEZONE_CHANGED
                    ) {
                        Log.i("ZadAlarm", "BootReceiver: clearing cached timings due to $action")
                        prefs.clearCachedTimings()
                        if (action == Intent.ACTION_TIMEZONE_CHANGED) {
                            val currentSettings = prefs.load()
                            if (currentSettings.isGpsActive) {
                                val deviceTz = java.util.TimeZone.getDefault().id
                                prefs.update { it.copy(timeZoneId = deviceTz) }
                                Log.i("ZadAlarm", "BootReceiver: updated GPS timeZoneId to $deviceTz")
                            }
                        }
                    }
                    PermissionHelper.ensureNotificationChannels(context)
                    AlarmScheduler.rescheduleAll(context)
                    AdhanWorkScheduler.ensurePeriodicSyncAndAudio(context)
                    val settings = ly.zadalmuslim.app.data.NusukPreferences(context).load()
                    val muezzin = ly.zadalmuslim.app.model.NusukCatalog.muezzins.firstOrNull { it.id == settings.muezzinId }
                    if (muezzin?.audioUrl != null &&
                        ly.zadalmuslim.app.util.AdhanAudioCache.getCachedFile(context, muezzin.id) == null
                    ) {
                        AdhanWorkScheduler.enqueueAudioPrefetch(context, muezzin.id)
                    }
                    ZadPrayerWidgetProvider.requestUpdate(context)
                    val pendingCat = ly.zadalmuslim.app.data.NusukPreferences(context).getPendingAdhkarBubbleCategory()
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

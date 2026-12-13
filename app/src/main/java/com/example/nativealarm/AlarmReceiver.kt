package com.example.nativealarm

import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.NusukPreferences
import com.example.model.NusukCatalog
import com.example.model.PrayerKey
import com.example.network.IslamicRepository
import com.example.util.AdhanAudioCache
import com.example.widget.NusukPrayerWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == AlarmScheduler.ACTION_DAILY_REFRESH) {
            handleDailyRefreshAsync(context)
            return
        }

        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = runCatching {
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ZadAlMuslim:AlarmReceiverLock").apply {
                setReferenceCounted(false)
                acquire(12_000L)
            }
        }.getOrNull()

        try {
            PermissionHelper.ensureNotificationChannels(context)
            when (intent.action) {
                AlarmScheduler.ACTION_PRAYER_ADHAN -> {
                    val keyName = intent.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY)
                    val prayerKey = PrayerKey.entries.firstOrNull { it.name == keyName } ?: PrayerKey.FAJR
                    runCatching { triggerAdhanAlarm(context, prayerKey, isTest = false) }
                    runCatching {
                        AlarmScheduler.rescheduleAll(
                            context = context,
                            justFiredPrayerKey = prayerKey
                        )
                    }
                    runCatching { NusukPrayerWidgetProvider.requestUpdate(context) }
                }

                AlarmScheduler.ACTION_TEST_ADHAN_ALARM -> {
                    val keyName = intent.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY)
                    val prayerKey = PrayerKey.entries.firstOrNull { it.name == keyName } ?: PrayerKey.ASR
                    runCatching { triggerAdhanAlarm(context, prayerKey, isTest = true) }
                }

                AlarmScheduler.ACTION_PRE_PRAYER_REMINDER -> {
                    val keyName = intent.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY)
                    val prayerKey = PrayerKey.entries.firstOrNull { it.name == keyName } ?: PrayerKey.FAJR
                    val minutes = intent.getIntExtra(AlarmScheduler.EXTRA_PRE_REMINDER_MINUTES, 10)
                    runCatching { triggerPrePrayerReminder(context, prayerKey, minutes) }
                    runCatching {
                        AlarmScheduler.rescheduleAll(
                            context = context,
                            justFiredPrePrayerKey = prayerKey
                        )
                    }
                }

                AlarmScheduler.ACTION_ADHKAR_BUBBLE -> {
                    val category = intent.getStringExtra(AlarmScheduler.EXTRA_ADHKAR_CATEGORY) ?: "morning"
                    runCatching { triggerAdhkarBubble(context, category) }
                    runCatching {
                        AlarmScheduler.rescheduleAll(
                            context = context,
                            justFiredAdhkarCategory = category
                        )
                    }
                }

                AlarmScheduler.ACTION_TEST_ADHKAR_BUBBLE -> {
                    val category = intent.getStringExtra(AlarmScheduler.EXTRA_ADHKAR_CATEGORY) ?: "morning"
                    runCatching { triggerAdhkarBubble(context, category) }
                }

                AlarmScheduler.ACTION_FRIDAY_KAHF -> {
                    runCatching { triggerFridayKahfReminder(context) }
                    runCatching {
                        AlarmScheduler.rescheduleAll(
                            context = context,
                            justFiredKahf = true
                        )
                    }
                }
            }
        } finally {
            runCatching {
                if (wakeLock?.isHeld == true) wakeLock.release()
            }
        }
    }

    private fun handleDailyRefreshAsync(context: Context) {
        val pendingResult: PendingResult? = goAsync()
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = runCatching {
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ZadAlMuslim:DailyRefreshLock").apply {
                setReferenceCounted(false)
                acquire(12_000L)
            }
        }.getOrNull()

        val appCtx = context.applicationContext
        PermissionHelper.ensureNotificationChannels(appCtx)
        // Always reschedule immediately using offline astronomical timings first so alarms
        // are never missed even if goAsync() or network is constrained in Doze.
        AlarmScheduler.rescheduleAll(
            context = appCtx,
            justFiredDailyRefresh = true
        )

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val prefs = NusukPreferences(appCtx)
                val settings = prefs.load()
                var freshTimings: Map<PrayerKey, String>? = null

                if (AdhanAudioCache.isNetworkConnected(appCtx)) {
                    withTimeoutOrNull(6500L) {
                        runCatching {
                            val res = IslamicRepository.fetchPrayerTimes(
                                latitude = settings.latitude,
                                longitude = settings.longitude,
                                methodId = settings.methodId,
                                asrSchool = settings.asrSchool,
                                hijriOffsetDays = settings.hijriOffsetDays
                            )
                            freshTimings = res.timings
                            prefs.saveCachedTimings(
                                timings = res.timings,
                                hijriDay = res.rawHijriDate.day,
                                hijriMonth = res.rawHijriDate.monthAr,
                                hijriYear = res.rawHijriDate.year,
                                weekdayAr = res.rawHijriDate.weekdayAr,
                                gregorianDate = res.gregorianDate,
                                hijriMonthNumber = res.rawHijriDate.monthNumber,
                                methodId = settings.methodId,
                                asrSchool = settings.asrSchool,
                                latitude = settings.latitude,
                                longitude = settings.longitude
                            )
                        }

                        val muezzin = NusukCatalog.muezzins.firstOrNull { it.id == settings.muezzinId }
                        if (muezzin?.audioUrl != null) {
                            runCatching {
                                AdhanAudioCache.prefetchMuezzin(appCtx, muezzin.id, muezzin.audioUrl)
                            }
                        }
                    }
                }

                if (!freshTimings.isNullOrEmpty()) {
                    AlarmScheduler.rescheduleAll(
                        context = appCtx,
                        explicitTimings = freshTimings,
                        justFiredDailyRefresh = true
                    )
                }
                NusukPrayerWidgetProvider.requestUpdate(appCtx)
            } finally {
                runCatching {
                    if (wakeLock?.isHeld == true) wakeLock.release()
                }
                runCatching { pendingResult?.finish() }
            }
        }
    }

    private fun triggerAdhanAlarm(context: Context, prayerKey: PrayerKey, isTest: Boolean = false) {
        val settings = NusukPreferences(context).load()
        if (!isTest && (!settings.autoAdhanEnabled || !settings.isPrayerAdhanEnabled(prayerKey))) {
            return
        }
        val muezzin = NusukCatalog.muezzins.firstOrNull { it.id == settings.muezzinId }
            ?: NusukCatalog.muezzins.first()

        val serviceIntent = Intent(context, AdhanAlarmService::class.java).apply {
            action = AdhanAlarmService.ACTION_START_ADHAN
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, prayerKey.nameAr)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, muezzin.id)
            putExtra(AdhanAlarmActivity.EXTRA_CITY_NAME, settings.cityNameAr)
            putExtra(AdhanAlarmActivity.EXTRA_IS_TEST, isTest)
        }

        val serviceStarted = runCatching {
            ContextCompat.startForegroundService(context, serviceIntent)
        }.isSuccess

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val canFullScreen = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { nm.canUseFullScreenIntent() }.getOrDefault(true)
        } else {
            true
        }
        val canExact = AlarmScheduler.canUseExactAlarms(context)
        val batteryExempt = runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.isIgnoringBatteryOptimizations(context.packageName)
        }.getOrDefault(false)

        if (!serviceStarted || !canFullScreen || (!canExact && !batteryExempt)) {
            val alarmIntent = Intent(context, AdhanAlarmActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, prayerKey.nameAr)
                putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, muezzin.id)
                putExtra(AdhanAlarmActivity.EXTRA_CITY_NAME, settings.cityNameAr)
                putExtra(AdhanAlarmActivity.EXTRA_IS_TEST, isTest)
                putExtra(AdhanAlarmActivity.EXTRA_MANAGED_BY_SERVICE, serviceStarted)
            }

            val fullScreenPending = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val creatorOpts = ActivityOptions.makeBasic()
                    .setPendingIntentCreatorBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                PendingIntent.getActivity(
                    context,
                    3000 + prayerKey.ordinal,
                    alarmIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    creatorOpts.toBundle()
                )
            } else {
                PendingIntent.getActivity(
                    context,
                    3000 + prayerKey.ordinal,
                    alarmIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

            val fallbackId = if (serviceStarted) {
                AdhanAlarmActivity.ADHAN_NOTIFICATION_ID + 10
            } else {
                AdhanAlarmActivity.ADHAN_NOTIFICATION_ID
            }

            val fallbackChannel = if (serviceStarted) {
                PermissionHelper.CHANNEL_ADHAN_ALARM
            } else {
                PermissionHelper.CHANNEL_ADHAN_FALLBACK
            }

            val notification = NotificationCompat.Builder(context, fallbackChannel)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(
                    if (isTest) "اختبار منبه الأذان (${prayerKey.nameAr})" else "حان الآن موعد أذان ${prayerKey.nameAr}"
                )
                .setContentText("${muezzin.nameAr} • ${settings.cityNameAr}")
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setFullScreenIntent(fullScreenPending, true)
                .setContentIntent(fullScreenPending)
                .build()

            runCatching { nm.notify(fallbackId, notification) }

            if (!serviceStarted) {
                val sent = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        val senderOpts = ActivityOptions.makeBasic()
                            .setPendingIntentBackgroundActivityStartMode(
                                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                            )
                        fullScreenPending.send(context, 0, null, null, null, null, senderOpts.toBundle())
                    } else {
                        fullScreenPending.send()
                    }
                }.isSuccess
                if (!sent) {
                    runCatching { context.startActivity(alarmIntent) }
                }
            }
        }
    }

    private fun triggerPrePrayerReminder(context: Context, prayerKey: PrayerKey, minutes: Int) {
        val settings = NusukPreferences(context).load()
        if (settings.prayerPreReminderMinutes <= 0 || !settings.isPrayerAdhanEnabled(prayerKey)) {
            return
        }
        val effectiveMinutes = settings.prayerPreReminderMinutes.takeIf { it > 0 } ?: minutes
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
        val notification = NotificationCompat.Builder(context, PermissionHelper.CHANNEL_ADHKAR_REMINDERS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("اقترب موعد صلاة ${prayerKey.nameAr}")
            .setContentText("متبقي $effectiveMinutes دقائق على دخول وقت الصلاة — تهيأ للوضوء")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify(3500 + prayerKey.ordinal, notification) }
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
        val notification = NotificationCompat.Builder(context, PermissionHelper.CHANNEL_ADHKAR_REMINDERS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("جمعة مباركة • تذكير سورة الكهف")
            .setContentText("اضغط لفتح سورة الكهف مباشرة في المصحف، وأكثر من الصلاة على النبي ﷺ")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify(4050, notification) }
    }

    private fun triggerAdhkarBubble(context: Context, category: String) {
        // Persist pending bubble so even if device is locked/asleep at dawn,
        // unlocking the phone or reopening the app will immediately present it.
        NusukPreferences(context).setPendingAdhkarBubble(category, System.currentTimeMillis())

        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isLockedOrScreenOff = (km?.isKeyguardLocked == true) || (pm?.isInteractive == false)
        val batteryExempt = runCatching {
            pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
        }.getOrDefault(false)
        val canExact = AlarmScheduler.canUseExactAlarms(context)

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

        if (!startedOverlayService || isLockedOrScreenOff || (!canExact && !batteryExempt)) {
            postAdhkarFallbackNotification(context, category)
        }
    }

    companion object {
        fun postAdhkarFallbackNotification(context: Context, category: String) {
            PermissionHelper.ensureNotificationChannels(context)
            val isEvening = category == "evening"
            val label = if (isEvening) "أذكار المساء" else "أذكار الصباح"
            val notifId = if (isEvening) 4002 else 4001
            val openIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(MainActivity.EXTRA_OPEN_ADHKAR, category)
            }
            val pi = PendingIntent.getActivity(
                context,
                notifId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val n = NotificationCompat.Builder(context, PermissionHelper.CHANNEL_ADHKAR_REMINDERS)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("تذكير $label")
                .setContentText("اضغط لقراءة $label وتحصين يومك")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(false)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .addAction(0, "فتح الأذكار", pi)
                .build()
            runCatching { nm.notify(notifId, n) }
        }
    }
}

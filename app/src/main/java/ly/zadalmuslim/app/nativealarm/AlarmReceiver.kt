package ly.zadalmuslim.app.nativealarm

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
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import ly.zadalmuslim.app.MainActivity
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.widget.ZadPrayerWidgetProvider

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        Log.i(TAG, "AlarmReceiver.onReceive: action=$action")
        if (action == AlarmScheduler.ACTION_DAILY_REFRESH) {
            handleDailyRefreshFast(context)
            return
        }

        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = runCatching {
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ZadAlMuslim:AlarmReceiverLock").apply {
                setReferenceCounted(false)
                acquire(12_000L)
            }
        }.onFailure { err ->
            Log.w(TAG, "AlarmReceiver failed acquiring WakeLock", err)
        }.getOrNull()

        try {
            PermissionHelper.ensureNotificationChannels(context)
            when (action) {
                AlarmScheduler.ACTION_PRAYER_ADHAN -> {
                    val keyName = intent.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY)
                    val prayerKey = PrayerKey.entries.firstOrNull { it.name == keyName } ?: PrayerKey.FAJR
                    val isTest = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_TEST, false)
                    val scheduledAt = intent.getLongExtra(AlarmScheduler.EXTRA_SCHEDULED_AT_MILLIS, 0L)
                    val logId = intent.getStringExtra(AlarmScheduler.EXTRA_LOG_ID)
                    val prefs = NusukPreferences(context)
                    val dedupKey = logId?.takeIf { it.isNotBlank() }
                        ?: "adhan_${prayerKey.name}_${if (isTest) "test" else "real"}_${scheduledAt / 60_000L}"
                    if (!prefs.tryClaimAlarmDelivery(dedupKey)) {
                        Log.w(TAG, "AlarmReceiver: skipped duplicate delivery for $dedupKey")
                        return
                    }
                    if (!isTest) {
                        runCatching {
                            AlarmScheduler.rescheduleAll(
                                context = context,
                                justFiredPrayerKey = prayerKey
                            )
                        }.onFailure { err ->
                            Log.e(TAG, "AlarmReceiver: rescheduleAll failed before ${prayerKey.name}", err)
                        }
                        runCatching { ZadPrayerWidgetProvider.requestUpdate(context) }
                            .onFailure { err ->
                                Log.w(TAG, "AlarmReceiver: widget update failed for ${prayerKey.name}", err)
                            }
                    }
                    if (isTest && logId?.startsWith("batch_") == true) {
                        val diagState = prefs.loadDiagnosticAdhanTestState()
                        if (diagState.testEnabled && diagState.diagnosticModeEnabled) {
                            val prayers = PrayerKey.entries.filter { it.hasAdhan }
                            val firedIndex = prayers.indexOf(prayerKey)
                            if (firedIndex >= 0) {
                                val nextIndex = maxOf(diagState.nextPrayerIndex, firedIndex + 1)
                                val remaining = (prayers.size - nextIndex).coerceAtLeast(0)
                                if (remaining <= 0) {
                                    prefs.clearDiagnosticAdhanTestState()
                                    Log.i(TAG, "AlarmReceiver: diagnostic test batch completed and cleared")
                                } else {
                                    prefs.saveDiagnosticAdhanTestState(
                                        diagState.copy(
                                            nextPrayerIndex = nextIndex,
                                            remainingTestPrayers = remaining
                                        )
                                    )
                                }
                            }
                        }
                    }
                    val requestedMuezzinId = intent.getStringExtra(AlarmScheduler.EXTRA_MUEZZIN_ID)
                    runCatching {
                        triggerAdhanAlarm(
                            context = context,
                            prayerKey = prayerKey,
                            isTest = isTest,
                            scheduledAtMillis = scheduledAt,
                            logId = logId,
                            requestedMuezzinId = requestedMuezzinId
                        )
                    }.onFailure { err ->
                        Log.e(TAG, "AlarmReceiver: triggerAdhanAlarm failed for ${prayerKey.name}", err)
                    }
                }

                AlarmScheduler.ACTION_TEST_ADHAN_ALARM -> {
                    val keyName = intent.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY)
                    val prayerKey = PrayerKey.entries.firstOrNull { it.name == keyName } ?: PrayerKey.ASR
                    val scheduledAt = intent.getLongExtra(AlarmScheduler.EXTRA_SCHEDULED_AT_MILLIS, 0L)
                    val logId = intent.getStringExtra(AlarmScheduler.EXTRA_LOG_ID)
                    if (!logId.isNullOrBlank() && !NusukPreferences(context).tryClaimAlarmDelivery("test_$logId")) {
                        Log.w(TAG, "AlarmReceiver: skipped duplicate test delivery for $logId")
                        return
                    }
                    val requestedMuezzinId = intent.getStringExtra(AlarmScheduler.EXTRA_MUEZZIN_ID)
                    runCatching {
                        triggerAdhanAlarm(
                            context = context,
                            prayerKey = prayerKey,
                            isTest = true,
                            scheduledAtMillis = scheduledAt,
                            logId = logId,
                            requestedMuezzinId = requestedMuezzinId
                        )
                    }.onFailure { err ->
                        Log.e(TAG, "AlarmReceiver: test triggerAdhanAlarm failed for ${prayerKey.name}", err)
                    }
                }

                AlarmScheduler.ACTION_PRE_PRAYER_REMINDER -> {
                    val keyName = intent.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY)
                    val prayerKey = PrayerKey.entries.firstOrNull { it.name == keyName } ?: PrayerKey.FAJR
                    val minutes = intent.getIntExtra(AlarmScheduler.EXTRA_PRE_REMINDER_MINUTES, 10)
                    val preDedupKey = "pre_${prayerKey.name}_${System.currentTimeMillis() / 60_000L}"
                    if (!NusukPreferences(context).tryClaimAlarmDelivery(preDedupKey, windowMs = 60_000L)) {
                        Log.w(TAG, "AlarmReceiver: skipped duplicate pre-reminder for $preDedupKey")
                        return
                    }
                    runCatching {
                        AlarmScheduler.rescheduleAll(
                            context = context,
                            justFiredPrePrayerKey = prayerKey
                        )
                    }.onFailure { err ->
                        Log.e(TAG, "AlarmReceiver: rescheduleAll failed before pre-reminder ${prayerKey.name}", err)
                    }
                    runCatching { ZadPrayerWidgetProvider.requestUpdate(context) }
                        .onFailure { err ->
                            Log.w(TAG, "AlarmReceiver: widget update failed for pre-reminder ${prayerKey.name}", err)
                        }
                    runCatching { triggerPrePrayerReminder(context, prayerKey, minutes) }
                        .onFailure { err ->
                            Log.e(TAG, "AlarmReceiver: triggerPrePrayerReminder failed for ${prayerKey.name}", err)
                        }
                }

                AlarmScheduler.ACTION_ADHKAR_BUBBLE -> {
                    val category = intent.getStringExtra(AlarmScheduler.EXTRA_ADHKAR_CATEGORY) ?: "morning"
                    val adhkarDedupKey = "adhkar_${category}_${System.currentTimeMillis() / 60_000L}"
                    if (!NusukPreferences(context).tryClaimAlarmDelivery(adhkarDedupKey, windowMs = 60_000L)) {
                        Log.w(TAG, "AlarmReceiver: skipped duplicate adhkar bubble for $adhkarDedupKey")
                        return
                    }
                    runCatching {
                        AlarmScheduler.rescheduleAll(
                            context = context,
                            justFiredAdhkarCategory = category
                        )
                    }.onFailure { err ->
                        Log.e(TAG, "AlarmReceiver: rescheduleAll failed before adhkar ($category)", err)
                    }
                    runCatching { triggerAdhkarBubble(context, category) }
                        .onFailure { err ->
                            Log.e(TAG, "AlarmReceiver: triggerAdhkarBubble failed ($category)", err)
                        }
                }

                AlarmScheduler.ACTION_TEST_ADHKAR_BUBBLE -> {
                    val category = intent.getStringExtra(AlarmScheduler.EXTRA_ADHKAR_CATEGORY) ?: "morning"
                    runCatching { triggerAdhkarBubble(context, category) }
                        .onFailure { err ->
                            Log.e(TAG, "AlarmReceiver: test triggerAdhkarBubble failed ($category)", err)
                        }
                }

                AlarmScheduler.ACTION_FRIDAY_KAHF -> {
                    val kahfDedupKey = "kahf_${System.currentTimeMillis() / 60_000L}"
                    if (!NusukPreferences(context).tryClaimAlarmDelivery(kahfDedupKey, windowMs = 60_000L)) {
                        Log.w(TAG, "AlarmReceiver: skipped duplicate Kahf reminder")
                        return
                    }
                    runCatching {
                        AlarmScheduler.rescheduleAll(
                            context = context,
                            justFiredKahf = true
                        )
                    }.onFailure { err ->
                        Log.e(TAG, "AlarmReceiver: rescheduleAll failed before Kahf reminder", err)
                    }
                    runCatching { triggerFridayKahfReminder(context) }
                        .onFailure { err ->
                            Log.e(TAG, "AlarmReceiver: triggerFridayKahfReminder failed", err)
                        }
                }

                else -> {
                    Log.w(TAG, "AlarmReceiver.onReceive: unhandled action=$action")
                }
            }
        } finally {
            runCatching {
                if (wakeLock?.isHeld == true) wakeLock.release()
            }.onFailure { err ->
                Log.w(TAG, "AlarmReceiver failed releasing WakeLock", err)
            }
        }
    }

    private fun handleDailyRefreshFast(context: Context) {
        val appCtx = context.applicationContext
        Log.i(TAG, "AlarmReceiver.handleDailyRefreshFast: rescheduling offline timings and enqueuing DailySyncWorker")
        runCatching {
            PermissionHelper.ensureNotificationChannels(appCtx)
            AlarmScheduler.rescheduleAll(
                context = appCtx,
                justFiredDailyRefresh = true
            )
            ZadPrayerWidgetProvider.requestUpdate(appCtx)
        }.onFailure { err ->
            Log.e(TAG, "AlarmReceiver.handleDailyRefreshFast: local reschedule failed", err)
        }
        AdhanWorkScheduler.enqueueImmediateSync(appCtx, syncTimings = true)
    }

    private fun triggerAdhanAlarm(
        context: Context,
        prayerKey: PrayerKey,
        isTest: Boolean = false,
        scheduledAtMillis: Long = 0L,
        logId: String? = null,
        requestedMuezzinId: String? = null
    ) {
        val prefs = NusukPreferences(context)
        val settings = prefs.load()
        if (!isTest && (!settings.autoAdhanEnabled || !settings.isPrayerAdhanEnabled(prayerKey))) {
            return
        }
        val firedAtMillis = System.currentTimeMillis()
        val effectiveScheduledAt = if (scheduledAtMillis > 0L) scheduledAtMillis else firedAtMillis
        val effectiveLogId = logId?.takeIf { it.isNotBlank() }
            ?: "fired_${prayerKey.name}_${firedAtMillis}"

        val effectiveMuezzinId = requestedMuezzinId?.takeIf { it.isNotBlank() } ?: settings.muezzinId
        val muezzin = ly.zadalmuslim.app.data.AdhanManifestRepository.findMuezzin(context, effectiveMuezzinId)
            ?: ly.zadalmuslim.app.data.AdhanManifestRepository.getDefaultMuezzin(context)

        val serviceIntent = Intent(context, AdhanAlarmService::class.java).apply {
            action = AdhanAlarmService.ACTION_START_ADHAN
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, prayerKey.nameAr)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, muezzin.id)
            putExtra(AdhanAlarmActivity.EXTRA_CITY_NAME, settings.cityNameAr)
            putExtra(AdhanAlarmActivity.EXTRA_IS_TEST, isTest)
            putExtra(AlarmScheduler.EXTRA_PRAYER_KEY, prayerKey.name)
            putExtra(AlarmScheduler.EXTRA_SCHEDULED_AT_MILLIS, effectiveScheduledAt)
            putExtra(AlarmScheduler.EXTRA_LOG_ID, effectiveLogId)
        }

        val serviceResult = runCatching {
            ContextCompat.startForegroundService(context, serviceIntent)
        }.onSuccess {
            Log.i(TAG, "AlarmReceiver: startForegroundService succeeded for ${prayerKey.name} isTest=$isTest muezzin=${muezzin.id}")
        }.onFailure { err ->
            Log.e(TAG, "AlarmReceiver: startForegroundService failed for ${prayerKey.name} isTest=$isTest", err)
        }
        val serviceStarted = serviceResult.isSuccess
        val serviceError = serviceResult.exceptionOrNull()?.let { err ->
            context.getString(
                R.string.alarm_service_blocked,
                err.javaClass.simpleName,
                err.message ?: context.getString(R.string.error_no_details)
            )
        }

        runCatching {
            prefs.recordAdhanFired(
                id = effectiveLogId,
                prayerKey = prayerKey.name,
                prayerNameAr = prayerKey.nameAr,
                isTest = isTest,
                scheduledAtMillis = effectiveScheduledAt,
                firedAtMillis = firedAtMillis,
                error = serviceError
            )
        }.onFailure { err ->
            Log.w(TAG, "AlarmReceiver: recordAdhanFired failed for ${prayerKey.name}", err)
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val canFullScreen = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { nm.canUseFullScreenIntent() }
                .onFailure { err -> Log.w(TAG, "AlarmReceiver: canUseFullScreenIntent check failed", err) }
                .getOrDefault(true)
        } else {
            true
        }
        val canExact = AlarmScheduler.canUseExactAlarms(context)
        val batteryExempt = runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.isIgnoringBatteryOptimizations(context.packageName)
        }.onFailure { err ->
            Log.w(TAG, "AlarmReceiver: battery exemption check failed", err)
        }.getOrDefault(false)

        val timeFmt = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).apply {
            timeZone = settings.resolvedTimeZone()
        }.format(java.util.Date(firedAtMillis))
        val tagLabel = context.getString(
            if (isTest) R.string.alarm_tag_test else R.string.alarm_tag_adhan,
            prayerKey.nameAr
        )
        val statusMsg = context.getString(
            R.string.alarm_last_fired_status,
            timeFmt,
            tagLabel,
            context.getString(if (serviceStarted) R.string.value_yes else R.string.value_restricted),
            context.getString(if (canExact) R.string.value_yes else R.string.value_no)
        )
        runCatching { prefs.saveLastAlarmFiredInfo(statusMsg) }
            .onFailure { err -> Log.w(TAG, "AlarmReceiver: saveLastAlarmFiredInfo failed", err) }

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
                .setSmallIcon(R.drawable.ic_stat_mosque)
                .setContentTitle(
                    context.getString(
                        if (isTest) R.string.alarm_test_title else R.string.alarm_adhan_title,
                        prayerKey.nameAr
                    )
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
                .onFailure { err -> Log.e(TAG, "AlarmReceiver: nm.notify fallback failed id=$fallbackId", err) }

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
                }.onFailure { err ->
                    Log.w(TAG, "AlarmReceiver: fullScreenPending.send failed", err)
                }.isSuccess
                if (!sent) {
                    runCatching { context.startActivity(alarmIntent) }
                        .onFailure { err -> Log.e(TAG, "AlarmReceiver: direct startActivity(AdhanAlarmActivity) failed", err) }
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
            .setSmallIcon(R.drawable.ic_stat_mosque)
            .setContentTitle(context.getString(R.string.alarm_pre_reminder_title, prayerKey.nameAr))
            .setContentText(context.getString(R.string.alarm_pre_reminder_body, effectiveMinutes))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify(3500 + prayerKey.ordinal, notification) }
            .onFailure { err -> Log.e(TAG, "AlarmReceiver: pre-reminder nm.notify failed", err) }
        val prefs = NusukPreferences(context)
        val timeFmt = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).apply {
            timeZone = prefs.load().resolvedTimeZone()
        }.format(java.util.Date())
        runCatching {
            NusukPreferences(context).saveLastAlarmFiredInfo(
                context.getString(R.string.alarm_pre_reminder_status, timeFmt, prayerKey.nameAr, effectiveMinutes)
            )
        }.onFailure { err ->
            Log.w(TAG, "AlarmReceiver: saveLastAlarmFiredInfo pre-reminder failed", err)
        }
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
            .setSmallIcon(R.drawable.ic_stat_mosque)
            .setContentTitle(context.getString(R.string.alarm_kahf_title))
            .setContentText(context.getString(R.string.alarm_kahf_body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify(4050, notification) }
            .onFailure { err -> Log.e(TAG, "AlarmReceiver: Friday Kahf nm.notify failed", err) }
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
        }.onFailure { err ->
            Log.w(TAG, "AlarmReceiver: bubble battery check failed", err)
        }.getOrDefault(false)
        val canExact = AlarmScheduler.canUseExactAlarms(context)

        val startedOverlayService = if (Settings.canDrawOverlays(context)) {
            runCatching {
                val serviceIntent = Intent(context, FloatingBubbleService::class.java).apply {
                    putExtra(FloatingBubbleService.EXTRA_CATEGORY, category)
                }
                ContextCompat.startForegroundService(context, serviceIntent)
                Log.i(TAG, "AlarmReceiver: started FloatingBubbleService ($category)")
            }.onFailure { err ->
                Log.e(TAG, "AlarmReceiver: startForegroundService(FloatingBubbleService) failed ($category)", err)
            }.isSuccess
        } else {
            false
        }

        val prefs = NusukPreferences(context)
        val timeFmt = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).apply {
            timeZone = prefs.load().resolvedTimeZone()
        }.format(java.util.Date())
        val catLabel = context.getString(
            if (category == "evening") R.string.alarm_adhkar_evening else R.string.alarm_adhkar_morning
        )
        runCatching {
            NusukPreferences(context).saveLastAlarmFiredInfo(
                context.getString(
                    R.string.alarm_bubble_status,
                    timeFmt,
                    catLabel,
                    context.getString(if (startedOverlayService) R.string.value_yes else R.string.value_fallback_notif)
                )
            )
        }.onFailure { err ->
            Log.w(TAG, "AlarmReceiver: saveLastAlarmFiredInfo bubble failed", err)
        }

        if (!startedOverlayService || isLockedOrScreenOff || (!canExact && !batteryExempt)) {
            postAdhkarFallbackNotification(context, category)
        }
    }

    companion object {
        private const val TAG = "ZadAlarm"

        fun postAdhkarFallbackNotification(context: Context, category: String) {
            PermissionHelper.ensureNotificationChannels(context)
            val isEvening = category == "evening"
            val label = context.getString(
                if (isEvening) R.string.alarm_adhkar_evening else R.string.alarm_adhkar_morning
            )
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
                .setSmallIcon(R.drawable.ic_stat_mosque)
                .setContentTitle(context.getString(R.string.alarm_adhkar_reminder_title, label))
                .setContentText(context.getString(R.string.alarm_adhkar_reminder_body, label))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(false)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .addAction(0, context.getString(R.string.alarm_open_adhkar), pi)
                .build()
            runCatching { nm.notify(notifId, n) }
                .onFailure { err -> Log.e(TAG, "AlarmReceiver: postAdhkarFallbackNotification failed id=$notifId", err) }
        }
    }
}

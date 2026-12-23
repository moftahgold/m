package ly.zadalmuslim.app.nativealarm

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.os.UserManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.runBlocking
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.util.AdhanAudioCache
import ly.zadalmuslim.app.widget.ZadPrayerWidgetProvider
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        Log.i(TAG, "BootReceiver.onReceive: action=$action")
        if (action == null || action !in HANDLED_ACTIONS) {
            Log.w(TAG, "BootReceiver.onReceive ignored unexpected action=$action")
            return
        }

        val appContext = context.applicationContext
        val pendingResult = goAsync()
        val latch = CountDownLatch(1)
        activeTaskCount.incrementAndGet()
        synchronized(latchLock) { lastLatch = latch }

        val task = Runnable {
            var wakeLock: PowerManager.WakeLock? = null
            try {
                wakeLock = runCatching {
                    val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ZadAlMuslim:BootReceiver")
                        ?.apply {
                            setReferenceCounted(false)
                            acquire(WAKE_LOCK_TIMEOUT_MS)
                        }
                }.onFailure { err ->
                    Log.w(TAG, "BootReceiver: failed acquiring WakeLock for action=$action", err)
                }.getOrNull()

                handleBroadcast(appContext, action)
            } catch (err: Throwable) {
                Log.e(TAG, "BootReceiver.onReceive failed handling action=$action", err)
            } finally {
                runCatching {
                    if (wakeLock?.isHeld == true) wakeLock.release()
                }.onFailure { err ->
                    Log.w(TAG, "BootReceiver: failed releasing WakeLock", err)
                }
                runCatching {
                    pendingResult?.finish()
                }.onFailure { err ->
                    Log.w(TAG, "BootReceiver: failed finishing PendingResult", err)
                }
                activeTaskCount.decrementAndGet()
                latch.countDown()
            }
        }

        runCatching {
            asyncExecutor.execute(task)
        }.onFailure { err ->
            Log.e(TAG, "BootReceiver: failed dispatching background task, running inline fallback", err)
            task.run()
        }
    }

    private fun handleBroadcast(context: Context, action: String?) {
        val userManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            context.getSystemService(Context.USER_SERVICE) as? UserManager
        } else {
            null
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && userManager?.isUserUnlocked == false) {
            Log.w(TAG, "BootReceiver: user locked (Direct Boot) on action=$action; deferring until ACTION_USER_UNLOCKED")
            return
        }

        val prefs = NusukPreferences(context)
        if (action == Intent.ACTION_TIME_CHANGED || action == Intent.ACTION_TIMEZONE_CHANGED) {
            Log.i(TAG, "BootReceiver: clearing cached timings due to $action")
            prefs.clearCachedTimings()
            if (action == Intent.ACTION_TIMEZONE_CHANGED) {
                val currentSettings = prefs.load()
                if (currentSettings.isGpsActive) {
                    val deviceTz = TimeZone.getDefault().id
                    prefs.update { it.copy(timeZoneId = deviceTz) }
                    Log.i(TAG, "BootReceiver: updated GPS timeZoneId to $deviceTz")
                }
            }
        }

        val nowMillis = nowMillisProvider()
        val previousBootTimestampMillis = runCatching {
            runBlocking { prefs.diagnosticsRepository.getBootReceiptFromDb() }?.lastBootTimestampMillis ?: 0L
        }.getOrDefault(0L)

        PermissionHelper.ensureNotificationChannels(context)
        Log.i(TAG, "BootReceiver: calling AlarmScheduler.rescheduleAll (action=$action)")
        val rescheduleResult = runCatching {
            rescheduleAllAction(context)
        }
        val rescheduleSucceeded = rescheduleResult.isSuccess
        val scheduledCount = rescheduleResult.getOrDefault(0)
        if (rescheduleSucceeded) {
            Log.i(TAG, "BootReceiver: rescheduleAll succeeded (action=$action scheduledAdhans=$scheduledCount)")
        } else {
            val err = rescheduleResult.exceptionOrNull()
            val errMsg = "${err?.javaClass?.simpleName ?: "Exception"}: ${err?.message ?: context.getString(ly.zadalmuslim.app.R.string.error_no_details)}"
            Log.e(TAG, "BootReceiver: AlarmScheduler.rescheduleAll FAILED for action=$action — boot recovery NOT successful", err)
            runCatching {
                prefs.saveLastAlarmScheduleInfo(
                    context.getString(ly.zadalmuslim.app.R.string.boot_reschedule_failed_summary, action.orEmpty(), errMsg)
                )
                prefs.recordAdhanAudioOutcome(
                    id = "boot_reschedule_error_${nowMillis / 60_000L}",
                    prayerKey = "BOOT",
                    prayerNameAr = context.getString(ly.zadalmuslim.app.R.string.boot_recovery_label),
                    isTest = false,
                    scheduledAtMillis = nowMillis,
                    audioStatus = context.getString(ly.zadalmuslim.app.R.string.boot_reschedule_failed_status),
                    error = errMsg
                )
            }.onFailure { logErr ->
                Log.e(TAG, "BootReceiver: failed persisting reschedule failure into app log", logErr)
            }
        }

        // Persist boot receipt in Room so diagnostics can verify last boot recovery honestly
        runCatching {
            prefs.diagnosticsRepository.recordBootReceipt(
                lastBootTimestampMillis = nowMillis,
                rescheduleSucceeded = rescheduleSucceeded,
                scheduledAlarmCount = scheduledCount,
                lastBootAction = action.orEmpty()
            )
            runBlocking { prefs.diagnosticsRepository.awaitPendingWrites() }
        }.onFailure { receiptErr ->
            Log.w(TAG, "BootReceiver: failed persisting boot receipt into Room", receiptErr)
        }

        if (action in BOOT_MISSED_PRAYER_ACTIONS) {
            runCatching {
                notifyMissedPrayersIfNeeded(
                    context = context,
                    prefs = prefs,
                    previousBootTimestampMillis = previousBootTimestampMillis,
                    nowMillis = nowMillis
                )
            }.onFailure { err ->
                Log.w(TAG, "BootReceiver: missed-prayer notification check failed for action=$action", err)
            }
        }

        if (action in DIAGNOSTIC_RESTORE_ACTIONS) {
            runCatching {
                AlarmScheduler.restoreDiagnosticAdhanTestIfValid(context)
            }.onFailure { err ->
                Log.w(TAG, "BootReceiver: restoreDiagnosticAdhanTestIfValid failed for action=$action", err)
            }
        }

        runCatching {
            ensurePeriodicWork(context)
        }.onFailure { err ->
            Log.w(TAG, "BootReceiver: ensurePeriodicSyncAndAudio failed for action=$action", err)
        }
        runCatching {
            ensureSafetyCheckWork(context)
        }.onFailure { err ->
            Log.w(TAG, "BootReceiver: ensureAlarmSafetyCheck failed for action=$action", err)
        }

        runCatching {
            // Audio downloads are strictly user-initiated and decoupled from boot recovery.
            // Keep hook isolated so secondary failures never affect real prayer alarms.
            Log.d(TAG, "BootReceiver: skipping automatic audio download on boot (user-initiated only)")
        }.onFailure { err ->
            Log.w(TAG, "BootReceiver: audio prefetch check failed for action=$action", err)
        }

        runCatching {
            requestWidgetUpdate(context)
        }.onFailure { err ->
            Log.w(TAG, "BootReceiver: widget update failed for action=$action", err)
        }

        runCatching {
            val pendingCat = prefs.getPendingAdhkarBubbleCategory()
            if (pendingCat != null && Settings.canDrawOverlays(context)) {
                val bubbleIntent = Intent(context, FloatingBubbleService::class.java).apply {
                    putExtra(FloatingBubbleService.EXTRA_CATEGORY, pendingCat)
                }
                ContextCompat.startForegroundService(context, bubbleIntent)
                Log.i(TAG, "BootReceiver: restored pending Adhkar bubble ($pendingCat)")
            }
        }.onFailure { err ->
            Log.w(TAG, "BootReceiver: failed restoring FloatingBubbleService", err)
        }

        if (!rescheduleSucceeded) {
            Log.e(TAG, "BootReceiver: handleBroadcast completed WITH FAILURE for action=$action")
        }
    }

    private fun notifyMissedPrayersIfNeeded(
        context: Context,
        prefs: NusukPreferences,
        previousBootTimestampMillis: Long,
        nowMillis: Long
    ) {
        val settings = prefs.load()
        if (!settings.autoAdhanEnabled) return

        val tz = settings.resolvedTimeZone()
        val cached = prefs.loadCachedTimings(nowMillis = nowMillis, timeZone = tz)
        val logs = prefs.loadAdhanLogs()
        val lastFiredNonTestMillis = logs
            .filter { !it.isTest && it.firedAtMillis != null && it.firedAtMillis in 1..nowMillis }
            .maxOfOrNull { it.firedAtMillis ?: 0L } ?: 0L
        val lastKnownAliveMillis = maxOf(
            previousBootTimestampMillis.takeIf { it in 1..nowMillis } ?: 0L,
            lastFiredNonTestMillis,
            cached?.lastUpdatedMillis?.takeIf { it in 1..nowMillis } ?: 0L
        )
        if (lastKnownAliveMillis <= 0L) return

        val dayFmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply { timeZone = tz }
        val todayKey = dayFmt.format(java.util.Date(nowMillis))
        val todayCal = java.util.Calendar.getInstance(tz).apply { timeInMillis = nowMillis }
        val timings = if (cached != null && cached.isToday) {
            cached.timings
        } else {
            ly.zadalmuslim.app.util.OfflinePrayerCalculator.calculateToday(
                latitude = settings.latitude,
                longitude = settings.longitude,
                methodId = settings.methodId,
                calendar = todayCal,
                asrSchool = settings.asrSchool,
                hijriOffsetDays = settings.hijriOffsetDays
            )
        }

        data class MissedPrayer(
            val key: ly.zadalmuslim.app.model.PrayerKey,
            val scheduledMillis: Long,
            val displayTime: String
        )

        val timeFmt = java.text.SimpleDateFormat(
            if (settings.use24HourFormat) "HH:mm" else "hh:mm a",
            java.util.Locale.US
        ).apply { timeZone = tz }

        val missedCandidates = ly.zadalmuslim.app.model.PrayerKey.entries
            .filter { it.hasAdhan && settings.isPrayerAdhanEnabled(it) }
            .mapNotNull { key ->
                val rawTime = timings[key]?.substringBefore(" ")?.trim().orEmpty()
                val parts = rawTime.split(":")
                val hour = parts.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
                val minute = parts.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
                val prayerCal = java.util.Calendar.getInstance(tz).apply {
                    timeInMillis = nowMillis
                    set(java.util.Calendar.HOUR_OF_DAY, hour)
                    set(java.util.Calendar.MINUTE, minute)
                    set(java.util.Calendar.SECOND, 0)
                    set(java.util.Calendar.MILLISECOND, 0)
                    val offsetMin = settings.prayerOffsetMinutes(key)
                    if (offsetMin != 0) add(java.util.Calendar.MINUTE, offsetMin)
                }
                val scheduledMs = prayerCal.timeInMillis
                if (scheduledMs > nowMillis || scheduledMs <= lastKnownAliveMillis) return@mapNotNull null
                if (nowMillis - scheduledMs > MISSED_PRAYER_MAX_LOOKBACK_MS) return@mapNotNull null
                val alreadyFired = logs.any { log ->
                    !log.isTest &&
                        log.prayerKey == key.name &&
                        log.firedAtMillis != null &&
                        log.firedAtMillis >= scheduledMs - 5L * 60_000L &&
                        log.firedAtMillis <= scheduledMs + 60L * 60_000L
                }
                if (alreadyFired) return@mapNotNull null
                MissedPrayer(key = key, scheduledMillis = scheduledMs, displayTime = timeFmt.format(java.util.Date(scheduledMs)))
            }

        if (missedCandidates.isEmpty()) return

        val latestMissed = missedCandidates.maxByOrNull { it.scheduledMillis } ?: return
        val dedupKey = "missed_${todayKey}_${latestMissed.key.name}"
        if (!prefs.tryClaimAlarmDelivery(dedupKey, nowMillis = nowMillis, windowMs = MISSED_PRAYER_MAX_LOOKBACK_MS)) {
            Log.i(TAG, "BootReceiver: missed-prayer notification already sent for $dedupKey")
            return
        }

        val longGap = (nowMillis - lastKnownAliveMillis) > LONG_GAP_WARNING_MS || missedCandidates.size > 1
        val prayerLabel = context.getString(latestMissed.key.labelResId)
        val baseBody = context.getString(
            ly.zadalmuslim.app.R.string.missed_prayer_notif_body,
            prayerLabel,
            latestMissed.displayTime
        )
        val fullBody = if (longGap) {
            "$baseBody\n${context.getString(ly.zadalmuslim.app.R.string.missed_prayer_notif_long_gap_note)}"
        } else {
            baseBody
        }
        val title = context.getString(ly.zadalmuslim.app.R.string.missed_prayer_notif_title, prayerLabel)

        val openAppIntent = Intent(context, ly.zadalmuslim.app.MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val openPending = android.app.PendingIntent.getActivity(
            context,
            MISSED_PRAYER_NOTIF_ID,
            openAppIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val notification = androidx.core.app.NotificationCompat.Builder(context, PermissionHelper.CHANNEL_MISSED_PRAYER)
            .setSmallIcon(ly.zadalmuslim.app.R.drawable.ic_stat_mosque)
            .setContentTitle(title)
            .setContentText(fullBody)
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(fullBody))
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .build()
        nm.notify(MISSED_PRAYER_NOTIF_ID + latestMissed.key.ordinal, notification)
        Log.i(TAG, "BootReceiver: posted silent missed-prayer notification for $dedupKey (longGap=$longGap)")
    }

    companion object {
        private const val TAG = "ZadAlarm"
        private const val WAKE_LOCK_TIMEOUT_MS = 10_000L
        private const val MISSED_PRAYER_MAX_LOOKBACK_MS = 24L * 60L * 60L * 1000L
        private const val LONG_GAP_WARNING_MS = 4L * 60L * 60L * 1000L
        const val MISSED_PRAYER_NOTIF_ID = 4200

        private val HANDLED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON",
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_USER_UNLOCKED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        )

        private val BOOT_MISSED_PRAYER_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON",
            Intent.ACTION_USER_UNLOCKED
        )

        private val DIAGNOSTIC_RESTORE_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON",
            Intent.ACTION_USER_UNLOCKED,
            Intent.ACTION_MY_PACKAGE_REPLACED
        )

        private val asyncExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "ZadBootReceiver").apply { isDaemon = true }
        }
        private val activeTaskCount = AtomicInteger(0)
        private val latchLock = Any()
        @Volatile
        private var lastLatch: CountDownLatch? = null

        internal var nowMillisProvider: () -> Long = { System.currentTimeMillis() }
        internal var rescheduleAllAction: (Context) -> Int = { AlarmScheduler.rescheduleAll(it) }
        internal var ensurePeriodicWork: (Context) -> Unit = { AdhanWorkScheduler.ensurePeriodicSyncAndAudio(it) }
        internal var ensureSafetyCheckWork: (Context) -> Unit = { AdhanWorkScheduler.ensureAlarmSafetyCheck(it) }
        internal var enqueueAudioPrefetchAction: (Context, String) -> Unit = { ctx, id ->
            AdhanWorkScheduler.enqueueAudioPrefetch(ctx, id)
        }
        internal var requestWidgetUpdate: (Context) -> Unit = { ZadPrayerWidgetProvider.requestUpdate(it) }

        internal fun resetHooksForTests() {
            nowMillisProvider = { System.currentTimeMillis() }
            rescheduleAllAction = { AlarmScheduler.rescheduleAll(it) }
            ensurePeriodicWork = { AdhanWorkScheduler.ensurePeriodicSyncAndAudio(it) }
            ensureSafetyCheckWork = { AdhanWorkScheduler.ensureAlarmSafetyCheck(it) }
            enqueueAudioPrefetchAction = { ctx, id -> AdhanWorkScheduler.enqueueAudioPrefetch(ctx, id) }
            requestWidgetUpdate = { ZadPrayerWidgetProvider.requestUpdate(it) }
        }

        internal fun awaitPendingWork(timeoutMs: Long = 5_000L): Boolean {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (true) {
                val latch = synchronized(latchLock) { lastLatch }
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0L) return activeTaskCount.get() == 0
                if (latch == null || latch.count == 0L) {
                    if (activeTaskCount.get() == 0) return true
                } else {
                    if (!latch.await(remaining, TimeUnit.MILLISECONDS)) return false
                }
            }
        }
    }
}

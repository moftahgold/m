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

        PermissionHelper.ensureNotificationChannels(context)
        Log.i(TAG, "BootReceiver: calling AlarmScheduler.rescheduleAll (action=$action)")
        val rescheduleResult = runCatching {
            rescheduleAllAction(context)
        }
        val rescheduleSucceeded = rescheduleResult.isSuccess
        if (rescheduleSucceeded) {
            val scheduledCount = rescheduleResult.getOrDefault(0)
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
                    id = "boot_reschedule_error_${System.currentTimeMillis() / 60_000L}",
                    prayerKey = "BOOT",
                    prayerNameAr = context.getString(ly.zadalmuslim.app.R.string.boot_recovery_label),
                    isTest = false,
                    scheduledAtMillis = System.currentTimeMillis(),
                    audioStatus = context.getString(ly.zadalmuslim.app.R.string.boot_reschedule_failed_status),
                    error = errMsg
                )
            }.onFailure { logErr ->
                Log.e(TAG, "BootReceiver: failed persisting reschedule failure into app log", logErr)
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

    companion object {
        private const val TAG = "ZadAlarm"
        private const val WAKE_LOCK_TIMEOUT_MS = 10_000L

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

        internal var rescheduleAllAction: (Context) -> Int = { AlarmScheduler.rescheduleAll(it) }
        internal var ensurePeriodicWork: (Context) -> Unit = { AdhanWorkScheduler.ensurePeriodicSyncAndAudio(it) }
        internal var enqueueAudioPrefetchAction: (Context, String) -> Unit = { ctx, id ->
            AdhanWorkScheduler.enqueueAudioPrefetch(ctx, id)
        }
        internal var requestWidgetUpdate: (Context) -> Unit = { ZadPrayerWidgetProvider.requestUpdate(it) }

        internal fun resetHooksForTests() {
            rescheduleAllAction = { AlarmScheduler.rescheduleAll(it) }
            ensurePeriodicWork = { AdhanWorkScheduler.ensurePeriodicSyncAndAudio(it) }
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

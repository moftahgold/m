package ly.zadalmuslim.app.nativealarm

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.data.AdhanAudioRepository
import ly.zadalmuslim.app.data.AdhanDownloadResult
import ly.zadalmuslim.app.data.AdhanManifestRepository
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.network.IslamicRepository
import ly.zadalmuslim.app.widget.ZadPrayerWidgetProvider
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class DailySyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val syncTimings = inputData.getBoolean(KEY_SYNC_TIMINGS, true)
        Log.i(TAG, "DailySyncWorker.doWork START attempt=$runAttemptCount syncTimings=$syncTimings")

        val prefs = NusukPreferences(applicationContext)
        val settings = prefs.load()
        val settingsTz = settings.resolvedTimeZone()
        val nowMillis = System.currentTimeMillis()
        var freshTimings: Map<PrayerKey, String>? = null
        var transientFailure = false

        if (syncTimings) {
            runCatching {
                val res = IslamicRepository.fetchPrayerTimes(
                    latitude = settings.latitude,
                    longitude = settings.longitude,
                    methodId = settings.methodId,
                    asrSchool = settings.asrSchool,
                    hijriOffsetDays = settings.hijriOffsetDays,
                    timeZone = settingsTz,
                    nowMillis = nowMillis
                )
                val resolvedTz = if (
                    res.resolvedTimeZoneId.isNotBlank() &&
                    ly.zadalmuslim.app.data.NusukSettingsSnapshot.isValidTimeZoneId(res.resolvedTimeZoneId)
                ) {
                    java.util.TimeZone.getTimeZone(res.resolvedTimeZoneId)
                } else {
                    settingsTz
                }
                if (resolvedTz.id != settings.timeZoneId &&
                    (settings.isGpsActive || settings.cityId.startsWith("custom"))
                ) {
                    prefs.update { it.copy(timeZoneId = resolvedTz.id) }
                }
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
                    longitude = settings.longitude,
                    prayerTimeOffsets = settings.prayerTimeOffsets,
                    nowMillis = nowMillis,
                    timeZone = resolvedTz
                )
                Log.i(TAG, "DailySyncWorker: fetched fresh prayer timings successfully (tz=${resolvedTz.id})")
            }.onFailure { err ->
                transientFailure = true
                Log.w(TAG, "DailySyncWorker: fetchPrayerTimes failed", err)
            }
        }

        if (!freshTimings.isNullOrEmpty()) {
            runCatching {
                AlarmScheduler.rescheduleAll(
                    context = applicationContext,
                    explicitTimings = freshTimings
                )
                ZadPrayerWidgetProvider.requestUpdate(applicationContext)
            }.onFailure { err ->
                Log.e(TAG, "DailySyncWorker: rescheduleAll after sync failed", err)
            }
        }

        return if (transientFailure && runAttemptCount < 4) {
            Log.w(TAG, "DailySyncWorker: retrying (attempt=$runAttemptCount)")
            Result.retry()
        } else {
            Log.i(TAG, "DailySyncWorker.doWork DONE transientFailure=$transientFailure")
            Result.success()
        }
    }

    companion object {
        private const val TAG = "ZadAlarm"
        const val KEY_SYNC_TIMINGS = "sync_timings"
        const val KEY_MUEZZIN_ID = "muezzin_id"
    }
}

/**
 * Offline periodic safety worker (every 6 hours) that checks whether the next 7 days
 * of prayer alarms are still registered with AlarmManager and reschedules if any are missing.
 */
class AlarmSafetyCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = NusukPreferences(applicationContext)
        val settings = prefs.load()
        if (!settings.autoAdhanEnabled) {
            Log.d(TAG, "AlarmSafetyCheckWorker: autoAdhan disabled; skipping")
            return Result.success()
        }
        val expectedCount = PrayerKey.entries
            .count { it.hasAdhan && settings.isPrayerAdhanEnabled(it) } * AlarmScheduler.DAYS_TO_SCHEDULE
        val summary = AlarmScheduler.inspectScheduledAlarms(applicationContext)
        val actualCount = summary.scheduledAdhanCount
        if (actualCount < expectedCount) {
            Log.w(
                TAG,
                "AlarmSafetyCheckWorker: missing alarms detected ($actualCount/$expectedCount); calling rescheduleAll"
            )
            runCatching {
                rescheduleAction(applicationContext)
            }.onFailure { err ->
                Log.e(TAG, "AlarmSafetyCheckWorker: rescheduleAll failed", err)
                return Result.retry()
            }
        } else {
            Log.i(TAG, "AlarmSafetyCheckWorker: all $actualCount/$expectedCount alarms present")
        }
        return Result.success()
    }

    companion object {
        private const val TAG = "ZadAlarm"
        internal var rescheduleAction: (Context) -> Int = { AlarmScheduler.rescheduleAll(it) }
        internal fun resetHookForTests() {
            rescheduleAction = { AlarmScheduler.rescheduleAll(it) }
        }
    }
}

/**
 * Dedicated WorkManager worker for explicit user-initiated Adhan audio downloads.
 * Completely decoupled from AlarmScheduler and BootReceiver.
 */
class AdhanDownloadWorker(
    appContext: Context,
    params: WorkerParameters,
    private val httpClient: OkHttpClient?
) : CoroutineWorker(appContext, params) {

    constructor(appContext: Context, params: WorkerParameters) : this(
        appContext = appContext,
        params = params,
        httpClient = null
    )

    override suspend fun doWork(): Result {
        val muezzinId = inputData.getString(KEY_MUEZZIN_ID)?.trim().orEmpty()
        if (muezzinId.isEmpty() || AdhanManifestRepository.isBuiltInDefaultId(muezzinId)) {
            Log.w(TAG, "AdhanDownloadWorker: invalid muezzinId='$muezzinId'")
            return Result.failure()
        }

        val info = AdhanManifestRepository.findMuezzin(applicationContext, muezzinId)
        if (info == null) {
            Log.w(TAG, "AdhanDownloadWorker: muezzin not found in manifest ($muezzinId)")
            return Result.failure()
        }

        val notificationId = NOTIFICATION_ID_BASE + (muezzinId.hashCode() and 0x0FFF)
        ensureDownloadChannel(applicationContext)
        updateProgressNotification(
            context = applicationContext,
            notificationId = notificationId,
            title = applicationContext.getString(R.string.adhan_dl_notif_title, info.nameAr),
            text = applicationContext.getString(R.string.adhan_dl_notif_starting),
            progress = 0,
            indeterminate = true
        )

        val progressCallback: (Int, Long, Long) -> Unit = { pct, _, _ ->
            updateProgressNotification(
                context = applicationContext,
                notificationId = notificationId,
                title = applicationContext.getString(R.string.adhan_dl_notif_title, info.nameAr),
                text = applicationContext.getString(R.string.adhan_dl_notif_progress, pct),
                progress = pct,
                indeterminate = false
            )
        }
        val result = AdhanAudioRepository.downloadMuezzin(
            context = applicationContext,
            info = info,
            onProgress = progressCallback,
            httpClient = httpClient ?: AdhanAudioRepository.defaultClient
        )

        return when (result) {
            is AdhanDownloadResult.Success -> {
                val prefs = NusukPreferences(applicationContext)
                val settings = prefs.load()
                if (settings.pendingDefaultMuezzinId == muezzinId) {
                    prefs.update {
                        it.copy(
                            muezzinId = muezzinId,
                            muezzinExplicitlyChosen = true,
                            pendingDefaultMuezzinId = null
                        )
                    }
                    runCatching { AlarmScheduler.rescheduleAll(applicationContext) }
                        .onFailure { err -> Log.w(TAG, "AdhanDownloadWorker: rescheduleAll after auto-default failed", err) }
                    Log.i(TAG, "AdhanDownloadWorker: auto-promoted downloaded muezzin '$muezzinId' as default")
                }
                updateCompleteNotification(
                    context = applicationContext,
                    notificationId = notificationId,
                    title = applicationContext.getString(R.string.adhan_dl_notif_complete_title, info.nameAr),
                    text = if (settings.pendingDefaultMuezzinId == muezzinId) {
                        applicationContext.getString(R.string.adhan_dl_notif_complete_default)
                    } else {
                        applicationContext.getString(R.string.adhan_dl_notif_complete_ready)
                    }
                )
                Result.success()
            }
            is AdhanDownloadResult.DuplicateIgnored -> {
                cancelNotification(applicationContext, notificationId)
                Result.success()
            }
            is AdhanDownloadResult.Paused -> {
                cancelNotification(applicationContext, notificationId)
                Result.success()
            }
            is AdhanDownloadResult.Cancelled -> {
                cancelNotification(applicationContext, notificationId)
                Result.success()
            }
            is AdhanDownloadResult.Failure -> {
                if (result.retryable && runAttemptCount < MAX_RETRY_ATTEMPTS) {
                    Log.w(TAG, "AdhanDownloadWorker: transient failure for $muezzinId, retrying (attempt=$runAttemptCount)")
                    Result.retry()
                } else {
                    updateCompleteNotification(
                        context = applicationContext,
                        notificationId = notificationId,
                        title = applicationContext.getString(R.string.adhan_dl_notif_failed_title, info.nameAr),
                        text = result.reason
                    )
                    Result.failure()
                }
            }
        }
    }

    private fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun ensureDownloadChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ADHAN_DOWNLOADS) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ADHAN_DOWNLOADS,
                    context.getString(R.string.adhan_dl_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.adhan_dl_channel_desc)
                    setSound(null, null)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun updateProgressNotification(
        context: Context,
        notificationId: Int,
        title: String,
        text: String,
        progress: Int,
        indeterminate: Boolean
    ) {
        if (!canPostNotifications(context)) return
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val n = NotificationCompat.Builder(context, CHANNEL_ADHAN_DOWNLOADS)
                .setSmallIcon(R.drawable.ic_stat_mosque)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setProgress(100, progress.coerceIn(0, 100), indeterminate)
                .build()
            nm.notify(notificationId, n)
        }
    }

    private fun updateCompleteNotification(
        context: Context,
        notificationId: Int,
        title: String,
        text: String
    ) {
        if (!canPostNotifications(context)) return
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val n = NotificationCompat.Builder(context, CHANNEL_ADHAN_DOWNLOADS)
                .setSmallIcon(R.drawable.ic_stat_mosque)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .build()
            nm.notify(notificationId, n)
        }
    }

    private fun cancelNotification(context: Context, notificationId: Int) {
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(notificationId)
        }
    }

    companion object {
        private const val TAG = "ZadAlarm"
        const val KEY_MUEZZIN_ID = "muezzin_id"
        const val CHANNEL_ADHAN_DOWNLOADS = "adhan_downloads"
        private const val NOTIFICATION_ID_BASE = 8400
        const val MAX_RETRY_ATTEMPTS = 4
    }
}

object AdhanWorkScheduler {
    private const val TAG = "ZadAlarm"
    private const val UNIQUE_SYNC_WORK = "zad_daily_sync_once"
    private const val UNIQUE_PERIODIC_SYNC_WORK = "zad_periodic_sync_12h"
    const val UNIQUE_SAFETY_CHECK_WORK = "zad_alarm_safety_check_6h"
    const val UNIQUE_DOWNLOAD_PREFIX = "zad_adhan_download_"

    fun uniqueDownloadWorkName(muezzinId: String): String = "$UNIQUE_DOWNLOAD_PREFIX$muezzinId"

    private fun networkConstraints(wifiOnly: Boolean = false): Constraints =
        Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()

    fun downloadConstraints(wifiOnly: Boolean): Constraints =
        Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

    fun buildDownloadRequest(muezzinId: String, wifiOnly: Boolean) =
        OneTimeWorkRequestBuilder<AdhanDownloadWorker>()
            .setConstraints(downloadConstraints(wifiOnly))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
            .setInputData(workDataOf(AdhanDownloadWorker.KEY_MUEZZIN_ID to muezzinId))
            .addTag(UNIQUE_DOWNLOAD_PREFIX)
            .addTag(uniqueDownloadWorkName(muezzinId))
            .build()

    /**
     * Enqueues a unique per-muezzin audio download with KEEP policy so duplicate
     * concurrent downloads for the same muezzin cannot happen.
     */
    fun enqueueMuezzinDownload(
        context: Context,
        muezzinId: String,
        wifiOnly: Boolean
    ): Boolean {
        if (muezzinId.isBlank() || AdhanManifestRepository.isBuiltInDefaultId(muezzinId)) return false
        val req = buildDownloadRequest(muezzinId, wifiOnly)
        return runCatching {
            AdhanAudioRepository.markQueued(context, muezzinId)
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                uniqueDownloadWorkName(muezzinId),
                ExistingWorkPolicy.KEEP,
                req
            )
            Log.i(TAG, "AdhanWorkScheduler: enqueued unique download for $muezzinId (wifiOnly=$wifiOnly)")
            true
        }.onFailure { err ->
            Log.w(TAG, "AdhanWorkScheduler: failed enqueuing download for $muezzinId", err)
        }.getOrDefault(false)
    }

    fun cancelMuezzinDownload(context: Context, muezzinId: String) {
        if (muezzinId.isBlank()) return
        runCatching {
            WorkManager.getInstance(context.applicationContext)
                .cancelUniqueWork(uniqueDownloadWorkName(muezzinId))
        }.onFailure { err ->
            Log.w(TAG, "AdhanWorkScheduler: failed cancelling download for $muezzinId", err)
        }
        AdhanAudioRepository.cancelDownload(context, muezzinId)
    }

    fun enqueueImmediateSync(
        context: Context,
        syncTimings: Boolean = true,
        muezzinId: String? = null
    ) {
        val req = OneTimeWorkRequestBuilder<DailySyncWorker>()
            .setConstraints(networkConstraints(wifiOnly = false))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
            .setInputData(
                workDataOf(
                    DailySyncWorker.KEY_SYNC_TIMINGS to syncTimings,
                    DailySyncWorker.KEY_MUEZZIN_ID to muezzinId
                )
            )
            .build()
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_SYNC_WORK,
                ExistingWorkPolicy.REPLACE,
                req
            )
            Log.i(TAG, "AdhanWorkScheduler: enqueued immediate sync (timings=$syncTimings)")
        }.onFailure { err ->
            Log.w(TAG, "AdhanWorkScheduler: failed enqueuing immediate sync", err)
        }
    }

    /**
     * Backward-compatible wrapper delegating to the per-muezzin safe download queue.
     */
    fun enqueueAudioPrefetch(context: Context, muezzinId: String?) {
        val id = muezzinId?.trim().orEmpty()
        if (id.isEmpty() || AdhanManifestRepository.isBuiltInDefaultId(id)) return
        val wifiOnly = runCatching { NusukPreferences(context).load().downloadOnWifiOnly }.getOrDefault(true)
        enqueueMuezzinDownload(context, id, wifiOnly = wifiOnly)
    }

    fun ensurePeriodicSyncAndAudio(context: Context) {
        val periodic = PeriodicWorkRequestBuilder<DailySyncWorker>(12L, TimeUnit.HOURS)
            .setConstraints(networkConstraints(wifiOnly = false))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.MINUTES)
            .setInputData(workDataOf(DailySyncWorker.KEY_SYNC_TIMINGS to true))
            .build()
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_SYNC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                periodic
            )
            Log.i(TAG, "AdhanWorkScheduler: periodic 12h sync WorkManager registered")
        }.onFailure { err ->
            Log.w(TAG, "AdhanWorkScheduler: failed registering periodic WorkManager sync", err)
        }
    }

    fun ensureAlarmSafetyCheck(context: Context) {
        val safetyReq = PeriodicWorkRequestBuilder<AlarmSafetyCheckWorker>(6L, TimeUnit.HOURS)
            .build()
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_SAFETY_CHECK_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                safetyReq
            )
            Log.i(TAG, "AdhanWorkScheduler: periodic 6h alarm safety check registered")
        }.onFailure { err ->
            Log.w(TAG, "AdhanWorkScheduler: failed registering alarm safety check worker", err)
        }
    }
}

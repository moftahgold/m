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
        if (muezzinId.isEmpty() || muezzinId == "system_alarm") {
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
            title = "تحميل صوت ${info.nameAr}",
            text = "جارٍ بدء التحميل الآمن...",
            progress = 0,
            indeterminate = true
        )

        val progressCallback: (Int, Long, Long) -> Unit = { pct, _, _ ->
            updateProgressNotification(
                context = applicationContext,
                notificationId = notificationId,
                title = "تحميل صوت ${info.nameAr}",
                text = "التقدم: $pct%",
                progress = pct,
                indeterminate = false
            )
        }
        val result = if (httpClient != null) {
            AdhanAudioRepository.downloadMuezzin(
                context = applicationContext,
                info = info,
                onProgress = progressCallback,
                httpClient = httpClient
            )
        } else {
            AdhanAudioRepository.downloadMuezzin(
                context = applicationContext,
                info = info,
                onProgress = progressCallback
            )
        }

        return when (result) {
            is AdhanDownloadResult.Success -> {
                updateCompleteNotification(
                    context = applicationContext,
                    notificationId = notificationId,
                    title = "اكتمل تحميل ${info.nameAr}",
                    text = "الصوت جاهز الآن للعمل دون إنترنت."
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
                        title = "تعذّر تحميل ${info.nameAr}",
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
                    "تحميل أصوات الأذان",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "تقدم تحميل أصوات الأذان للاستخدام دون إنترنت"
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
        if (muezzinId.isBlank() || muezzinId == "system_alarm") return false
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
        if (id.isEmpty() || id == "system_alarm") return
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
}

package ly.zadalmuslim.app.nativealarm

import android.content.Context
import android.util.Log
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
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.network.IslamicRepository
import ly.zadalmuslim.app.util.AdhanAudioCache
import ly.zadalmuslim.app.widget.ZadPrayerWidgetProvider
import java.util.concurrent.TimeUnit

class DailySyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val syncTimings = inputData.getBoolean(KEY_SYNC_TIMINGS, true)
        val requestedMuezzinId = inputData.getString(KEY_MUEZZIN_ID)
        Log.i(
            TAG,
            "DailySyncWorker.doWork START attempt=$runAttemptCount syncTimings=$syncTimings muezzin=$requestedMuezzinId"
        )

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

        val effectiveMuezzinId = requestedMuezzinId?.takeIf { it.isNotBlank() } ?: settings.muezzinId
        val muezzin = NusukCatalog.muezzins.firstOrNull { it.id == effectiveMuezzinId }
        val audioUrl = muezzin?.audioUrl
        if (muezzin != null && !audioUrl.isNullOrBlank()) {
            val cached = runCatching {
                AdhanAudioCache.prefetchMuezzin(applicationContext, muezzin.id, audioUrl)
            }.onFailure { err ->
                Log.w(TAG, "DailySyncWorker: prefetchMuezzin threw for ${muezzin.id}", err)
            }.getOrNull()
            if (cached == null) {
                transientFailure = true
                Log.w(TAG, "DailySyncWorker: audio prefetch returned null for ${muezzin.id}")
            } else {
                Log.i(TAG, "DailySyncWorker: audio ready for ${muezzin.id} (${cached.length()}B)")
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

object AdhanWorkScheduler {
    private const val TAG = "ZadAlarm"
    private const val UNIQUE_SYNC_WORK = "zad_daily_sync_once"
    private const val UNIQUE_AUDIO_WORK = "zad_audio_prefetch_once"
    private const val UNIQUE_PERIODIC_SYNC_WORK = "zad_periodic_sync_12h"

    private fun networkConstraints(): Constraints =
        Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

    fun enqueueImmediateSync(
        context: Context,
        syncTimings: Boolean = true,
        muezzinId: String? = null
    ) {
        val req = OneTimeWorkRequestBuilder<DailySyncWorker>()
            .setConstraints(networkConstraints())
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
            Log.i(TAG, "AdhanWorkScheduler: enqueued immediate sync (timings=$syncTimings muezzin=$muezzinId)")
        }.onFailure { err ->
            Log.w(TAG, "AdhanWorkScheduler: failed enqueuing immediate sync", err)
        }
    }

    fun enqueueAudioPrefetch(context: Context, muezzinId: String?) {
        val req = OneTimeWorkRequestBuilder<DailySyncWorker>()
            .setConstraints(networkConstraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
            .setInputData(
                workDataOf(
                    DailySyncWorker.KEY_SYNC_TIMINGS to false,
                    DailySyncWorker.KEY_MUEZZIN_ID to muezzinId
                )
            )
            .build()
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_AUDIO_WORK,
                ExistingWorkPolicy.REPLACE,
                req
            )
            Log.i(TAG, "AdhanWorkScheduler: enqueued audio prefetch (muezzin=$muezzinId)")
        }.onFailure { err ->
            Log.w(TAG, "AdhanWorkScheduler: failed enqueuing audio prefetch", err)
        }
    }

    fun ensurePeriodicSyncAndAudio(context: Context) {
        val periodic = PeriodicWorkRequestBuilder<DailySyncWorker>(12L, TimeUnit.HOURS)
            .setConstraints(networkConstraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.MINUTES)
            .setInputData(workDataOf(DailySyncWorker.KEY_SYNC_TIMINGS to true))
            .build()
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_SYNC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                periodic
            )
            Log.i(TAG, "AdhanWorkScheduler: periodic 12h sync/audio WorkManager registered")
        }.onFailure { err ->
            Log.w(TAG, "AdhanWorkScheduler: failed registering periodic WorkManager sync", err)
        }
    }
}

package ly.zadalmuslim.app.data.quran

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
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.model.NusukCatalog
import java.util.concurrent.TimeUnit

/**
 * Independent WorkManager worker for explicit user-initiated Quran recitation downloads.
 * Completely outside `nativealarm/` and decoupled from AlarmManager/BootReceiver.
 */
class RecitationDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val qariId = inputData.getString(KEY_QARI_ID)?.trim().orEmpty()
        val surahNumber = inputData.getInt(KEY_SURAH_NUMBER, 0)
        if (qariId.isEmpty() || surahNumber !in 1..114) {
            Log.w(TAG, "RecitationDownloadWorker: invalid args qariId='$qariId' surah=$surahNumber")
            return Result.failure()
        }

        val entry = RecitationManifestRepository.findEntry(applicationContext, qariId, surahNumber)
        val surahName = NusukCatalog.defaultSurahList
            .firstOrNull { it.number == surahNumber }?.nameAr ?: "سورة $surahNumber"
        val qariName = RecitationManifestRepository.getQariDisplayName(qariId)
        val notificationId = NOTIFICATION_ID_BASE + ((entry.key.hashCode()) and 0x0FFF)

        ensureChannel(applicationContext)
        updateNotification(
            context = applicationContext,
            notificationId = notificationId,
            title = "تحميل تلاوة $surahName",
            text = "$qariName — جارٍ بدء التحميل...",
            progress = 0,
            indeterminate = true,
            ongoing = true
        )

        val result = RecitationAudioRepository.downloadSurah(
            context = applicationContext,
            entry = entry,
            onProgress = { pct, _, _ ->
                updateNotification(
                    context = applicationContext,
                    notificationId = notificationId,
                    title = "تحميل تلاوة $surahName",
                    text = "$qariName — $pct%",
                    progress = pct,
                    indeterminate = false,
                    ongoing = true
                )
            }
        )

        return when (result) {
            is RecitationDownloadResult.Success -> {
                updateNotification(
                    context = applicationContext,
                    notificationId = notificationId,
                    title = "اكتمل تحميل $surahName",
                    text = "$qariName — جاهزة للاستماع دون إنترنت.",
                    progress = 100,
                    indeterminate = false,
                    ongoing = false
                )
                Result.success()
            }
            is RecitationDownloadResult.DuplicateIgnored -> Result.success()
            is RecitationDownloadResult.Paused,
            is RecitationDownloadResult.Cancelled -> {
                dismissNotification(applicationContext, notificationId)
                Result.success()
            }
            is RecitationDownloadResult.Failure -> {
                if (result.retryable && runAttemptCount < 3) {
                    Log.w(TAG, "RecitationDownloadWorker: retrying ${entry.key} (attempt=$runAttemptCount)")
                    Result.retry()
                } else {
                    updateNotification(
                        context = applicationContext,
                        notificationId = notificationId,
                        title = "تعذّر تحميل $surahName",
                        text = result.reason,
                        progress = 0,
                        indeterminate = false,
                        ongoing = false
                    )
                    Result.failure()
                }
            }
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "تحميل التلاوات القرآنية",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "إشعارات تقدم تحميل سور القرآن الكريم للاستماع دون إنترنت"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(
        context: Context,
        notificationId: Int,
        title: String,
        text: String,
        progress: Int,
        indeterminate: Boolean,
        ongoing: Boolean
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_mosque)
                .setContentTitle(title)
                .setContentText(text)
                .setOnlyAlertOnce(true)
                .setOngoing(ongoing)
                .setAutoCancel(!ongoing)
                .setPriority(NotificationCompat.PRIORITY_LOW)
            if (ongoing) {
                builder.setProgress(100, progress.coerceIn(0, 100), indeterminate)
            }
            nm.notify(notificationId, builder.build())
        }
    }

    private fun dismissNotification(context: Context, notificationId: Int) {
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(notificationId)
        }
    }

    companion object {
        private const val TAG = "ZadQuran"
        const val KEY_QARI_ID = "qari_id"
        const val KEY_SURAH_NUMBER = "surah_number"
        const val CHANNEL_ID = "zad_recitation_downloads"
        private const val NOTIFICATION_ID_BASE = 8400

        fun uniqueWorkName(qariId: String, surahNumber: Int): String =
            "zad_recitation_download_${RecitationManifestRepository.sanitizeQariId(qariId)}_${surahNumber.coerceIn(1, 114)}"

        fun enqueueDownload(
            context: Context,
            qariId: String,
            surahNumber: Int,
            wifiOnly: Boolean
        ) {
            val safeQari = RecitationManifestRepository.sanitizeQariId(qariId)
            val safeSurah = surahNumber.coerceIn(1, 114)
            RecitationAudioRepository.markQueued(context, safeQari, safeSurah)
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val req = OneTimeWorkRequestBuilder<RecitationDownloadWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .setInputData(
                    workDataOf(
                        KEY_QARI_ID to safeQari,
                        KEY_SURAH_NUMBER to safeSurah
                    )
                )
                .build()
            runCatching {
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniqueWork(
                        uniqueWorkName(safeQari, safeSurah),
                        ExistingWorkPolicy.KEEP,
                        req
                    )
            }.onFailure { err ->
                Log.w(TAG, "RecitationDownloadWorker.enqueueDownload failed for $safeQari/$safeSurah", err)
            }
        }

        fun cancelDownload(context: Context, qariId: String, surahNumber: Int) {
            val safeQari = RecitationManifestRepository.sanitizeQariId(qariId)
            val safeSurah = surahNumber.coerceIn(1, 114)
            RecitationAudioRepository.cancelDownload(context, safeQari, safeSurah)
            runCatching {
                WorkManager.getInstance(context.applicationContext)
                    .cancelUniqueWork(uniqueWorkName(safeQari, safeSurah))
            }
        }
    }
}

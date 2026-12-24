package ly.zadalmuslim.app.data

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.model.MuezzinDownloadInfo
import ly.zadalmuslim.app.nativealarm.AdhanWorkScheduler
import ly.zadalmuslim.app.util.AdhanAudioCache
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

enum class AdhanDownloadErrorType(val messageRes: Int, val retryable: Boolean) {
    INSUFFICIENT_SPACE(R.string.adhan_dl_err_insufficient_space, retryable = false),
    STORAGE_PERMISSION(R.string.adhan_dl_err_storage_permission, retryable = false),
    INVALID_FILE(R.string.adhan_dl_err_invalid_file, retryable = false),
    NO_NETWORK(R.string.adhan_dl_err_no_network, retryable = true),
    TIMEOUT(R.string.adhan_dl_err_timeout, retryable = true),
    SERVER_ERROR(R.string.adhan_dl_err_server, retryable = true),
    UNKNOWN(R.string.adhan_dl_err_unknown, retryable = false)
}

object AdhanDownloadResilience {
    /**
     * Returns an ordered, de-duplicated list of valid HTTPS URLs:
     * primary [MuezzinDownloadInfo.audioUrl] first, then [MuezzinDownloadInfo.fallbackUrls].
     */
    fun buildCandidateUrls(info: MuezzinDownloadInfo): List<String> {
        val ordered = LinkedHashSet<String>()
        info.audioUrl?.trim()?.takeIf { AdhanManifestRepository.isValidHttpsUrl(it) }?.let { ordered.add(it) }
        info.fallbackUrls.forEach { raw ->
            val candidate = raw.trim()
            if (AdhanManifestRepository.isValidHttpsUrl(candidate)) {
                ordered.add(candidate)
            }
        }
        return ordered.toList()
    }

    fun classifyThrowable(err: Throwable): AdhanDownloadErrorType {
        val msg = err.message?.lowercase().orEmpty()
        return when {
            err is SocketTimeoutException || msg.contains("timeout") -> AdhanDownloadErrorType.TIMEOUT
            err is UnknownHostException || msg.contains("unable to resolve host") || msg.contains("network") ->
                AdhanDownloadErrorType.NO_NETWORK
            err is SecurityException || msg.contains("eacces") || msg.contains("permission denied") ->
                AdhanDownloadErrorType.STORAGE_PERMISSION
            msg.contains("enospc") || msg.contains("no space left") ->
                AdhanDownloadErrorType.INSUFFICIENT_SPACE
            err is IOException -> AdhanDownloadErrorType.NO_NETWORK
            else -> AdhanDownloadErrorType.UNKNOWN
        }
    }

    fun formatClassifiedError(context: Context, type: AdhanDownloadErrorType, httpCode: Int? = null): String {
        return if (type == AdhanDownloadErrorType.SERVER_ERROR && httpCode != null) {
            context.getString(type.messageRes, httpCode)
        } else {
            context.getString(type.messageRes)
        }
    }
}

/**
 * Periodic offline integrity verifier for the user's selected/pending downloadable muezzin.
 * Refreshes local UI state and enqueues a Wi-Fi-aware repair download if the file is missing or corrupted.
 */
class AdhanIntegrityWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = NusukPreferences(applicationContext)
        val settings = prefs.load()
        val candidateIds = listOfNotNull(
            settings.muezzinId,
            settings.pendingDefaultMuezzinId
        ).distinct().filter { !AdhanManifestRepository.isBuiltInDefaultId(it) }

        if (candidateIds.isEmpty()) {
            return Result.success()
        }

        candidateIds.forEach { id ->
            val info = AdhanManifestRepository.findMuezzin(applicationContext, id) ?: return@forEach
            if (info.isBundled || info.isDefault || info.audioUrl.isNullOrBlank()) return@forEach
            val check = AdhanAudioCache.validateCachedFile(
                context = applicationContext,
                muezzinId = info.id,
                expectedSizeBytes = info.sizeBytes,
                expectedSha256 = info.sha256
            )
            if (check.file == null) {
                Log.w(
                    TAG,
                    "AdhanIntegrityWorker: invalid/missing file for ${info.id} (${check.failure}); enqueueing repair download"
                )
                enqueueRepairAction(applicationContext, info.id, settings.downloadOnWifiOnly)
            }
        }
        AdhanAudioRepository.refreshLocalStates(applicationContext)
        return Result.success()
    }

    companion object {
        private const val TAG = "ZadAlarm"
        const val UNIQUE_INTEGRITY_WORK = "zad_adhan_integrity_check_24h"

        internal var enqueueRepairAction: (Context, String, Boolean) -> Boolean = { ctx, id, wifiOnly ->
            AdhanWorkScheduler.enqueueMuezzinDownload(ctx, id, wifiOnly)
        }

        internal fun resetHookForTests() {
            enqueueRepairAction = { ctx, id, wifiOnly ->
                AdhanWorkScheduler.enqueueMuezzinDownload(ctx, id, wifiOnly)
            }
        }

        fun ensureScheduled(context: Context) {
            val req = PeriodicWorkRequestBuilder<AdhanIntegrityWorker>(24L, TimeUnit.HOURS).build()
            runCatching {
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    UNIQUE_INTEGRITY_WORK,
                    ExistingPeriodicWorkPolicy.KEEP,
                    req
                )
            }.onFailure { err ->
                Log.w(TAG, "AdhanIntegrityWorker: failed scheduling periodic integrity check", err)
            }
        }
    }
}

package ly.zadalmuslim.app.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import ly.zadalmuslim.app.model.MuezzinDownloadInfo
import ly.zadalmuslim.app.util.AdhanAudioCache
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

enum class AdhanDownloadStatus(@androidx.annotation.StringRes val labelResId: Int) {
    NOT_DOWNLOADED(ly.zadalmuslim.app.R.string.download_status_available),
    QUEUED(ly.zadalmuslim.app.R.string.download_status_queued),
    DOWNLOADING(ly.zadalmuslim.app.R.string.download_status_downloading),
    PAUSED(ly.zadalmuslim.app.R.string.download_status_paused),
    VERIFYING(ly.zadalmuslim.app.R.string.download_status_verifying),
    DOWNLOADED(ly.zadalmuslim.app.R.string.download_status_downloaded),
    FAILED(ly.zadalmuslim.app.R.string.download_status_failed),
    UNAVAILABLE(ly.zadalmuslim.app.R.string.download_status_unavailable)
}

data class MuezzinDownloadState(
    val muezzinId: String,
    val status: AdhanDownloadStatus = AdhanDownloadStatus.NOT_DOWNLOADED,
    val progressPercent: Int = 0,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val errorMessage: String? = null,
    val isOfflineReady: Boolean = false
)

sealed class AdhanDownloadResult {
    data class Success(val file: File, val alreadyCached: Boolean = false) : AdhanDownloadResult()
    data class DuplicateIgnored(val muezzinId: String) : AdhanDownloadResult()
    data class Paused(val muezzinId: String, val downloadedBytes: Long) : AdhanDownloadResult()
    data class Cancelled(val muezzinId: String) : AdhanDownloadResult()
    data class Failure(
        val muezzinId: String,
        val reason: String,
        val retryable: Boolean
    ) : AdhanDownloadResult()
}

/**
 * Safe, resumable, integrity-verified Adhan audio download repository.
 * - Writes strictly to a `.part` temporary file.
 * - Supports HTTP `Range` resume when the server responds with 206 Partial Content.
 * - Enforces HTTPS-only remote URLs (except localhost loopback during unit tests).
 * - Verifies expected sizeBytes and SHA-256 before atomic replacement.
 * - Never deletes a previously valid local file if a new download/update fails.
 * - Prevents duplicate concurrent downloads for the same muezzin.
 */
object AdhanAudioRepository {
    private const val TAG = "ZadAlarm"

    @Volatile
    internal var allowInsecureLoopbackForTests: Boolean = false

    @Volatile
    internal var networkCheckOverride: ((Context) -> Boolean)? = null

    internal val defaultClient: OkHttpClient by lazy {
        ly.zadalmuslim.app.network.NetworkModule.clientWithTimeouts(
            connectTimeoutSeconds = 15,
            readTimeoutSeconds = 30
        )
    }

    private val muezzinMutexes = ConcurrentHashMap<String, Mutex>()
    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val pauseFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()

    private val _downloadStates = MutableStateFlow<Map<String, MuezzinDownloadState>>(emptyMap())
    val downloadStates: StateFlow<Map<String, MuezzinDownloadState>> = _downloadStates.asStateFlow()

    internal fun resetForTests() {
        allowInsecureLoopbackForTests = false
        networkCheckOverride = null
        activeCalls.values.forEach { runCatching { it.cancel() } }
        activeCalls.clear()
        pauseFlags.clear()
        cancelFlags.clear()
        muezzinMutexes.clear()
        _downloadStates.value = emptyMap()
    }

    private fun mutexFor(id: String): Mutex =
        muezzinMutexes.computeIfAbsent(id) { Mutex() }

    private fun isUrlAllowed(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        if (AdhanAudioCache.isHttpsUrl(url)) return true
        return allowInsecureLoopbackForTests &&
            (url.startsWith("http://127.0.0.1") || url.startsWith("http://localhost"))
    }

    private fun isNetworkAvailable(context: Context): Boolean =
        networkCheckOverride?.invoke(context) ?: AdhanAudioCache.isNetworkConnected(context)

    fun refreshLocalStates(context: Context) {
        val list = AdhanManifestRepository.getAllMuezzins(context)
        val updated = mutableMapOf<String, MuezzinDownloadState>()
        for (info in list) {
            val current = _downloadStates.value[info.id]
            if (current != null && (current.status == AdhanDownloadStatus.DOWNLOADING ||
                    current.status == AdhanDownloadStatus.VERIFYING ||
                    current.status == AdhanDownloadStatus.QUEUED)
            ) {
                updated[info.id] = current
                continue
            }
            if (info.isBundled || info.isDefault || AdhanManifestRepository.isBuiltInDefaultId(info.id)) {
                updated[info.id] = MuezzinDownloadState(
                    muezzinId = info.id,
                    status = AdhanDownloadStatus.DOWNLOADED,
                    progressPercent = 100,
                    isOfflineReady = true
                )
                continue
            }
            val cached = AdhanAudioCache.getCachedFile(
                context = context,
                muezzinId = info.id,
                expectedSizeBytes = info.sizeBytes,
                expectedSha256 = info.sha256
            )
            if (cached != null) {
                val size = cached.length()
                updated[info.id] = MuezzinDownloadState(
                    muezzinId = info.id,
                    status = AdhanDownloadStatus.DOWNLOADED,
                    progressPercent = 100,
                    downloadedBytes = size,
                    totalBytes = if (info.sizeBytes > 0L) info.sizeBytes else size,
                    isOfflineReady = true
                )
            } else {
                val part = AdhanAudioCache.getPartFile(context, info.id)
                val partBytes = if (part.exists()) part.length() else 0L
                val total = info.sizeBytes
                val pct = if (total > 0L && partBytes > 0L) {
                    ((partBytes * 100L) / total).toInt().coerceIn(0, 99)
                } else 0
                val status = when {
                    current?.status == AdhanDownloadStatus.FAILED -> AdhanDownloadStatus.FAILED
                    partBytes > 0L -> AdhanDownloadStatus.PAUSED
                    !isUrlAllowed(info.audioUrl) -> AdhanDownloadStatus.UNAVAILABLE
                    else -> AdhanDownloadStatus.NOT_DOWNLOADED
                }
                updated[info.id] = MuezzinDownloadState(
                    muezzinId = info.id,
                    status = status,
                    progressPercent = pct,
                    downloadedBytes = partBytes,
                    totalBytes = total,
                    errorMessage = if (status == AdhanDownloadStatus.FAILED) current?.errorMessage else null,
                    isOfflineReady = false
                )
            }
        }
        _downloadStates.value = updated
    }

    fun markQueued(context: Context, muezzinId: String) {
        val info = AdhanManifestRepository.findMuezzin(context, muezzinId)
        val hasLocal = info != null &&
            AdhanAudioCache.getCachedFile(context, muezzinId, info.sizeBytes, info.sha256) != null
        updateState(muezzinId) {
            it.copy(
                status = AdhanDownloadStatus.QUEUED,
                errorMessage = null,
                isOfflineReady = hasLocal
            )
        }
    }

    fun pauseDownload(muezzinId: String) {
        pauseFlags.computeIfAbsent(muezzinId) { AtomicBoolean(false) }.set(true)
        activeCalls[muezzinId]?.let { runCatching { it.cancel() } }
        updateState(muezzinId) { current ->
            if (current.status == AdhanDownloadStatus.DOWNLOADING ||
                current.status == AdhanDownloadStatus.QUEUED
            ) {
                current.copy(status = AdhanDownloadStatus.PAUSED, errorMessage = null)
            } else {
                current
            }
        }
    }

    fun cancelDownload(context: Context, muezzinId: String) {
        cancelFlags.computeIfAbsent(muezzinId) { AtomicBoolean(false) }.set(true)
        activeCalls[muezzinId]?.let { runCatching { it.cancel() } }
        AdhanAudioCache.deletePartFile(context, muezzinId)
        refreshLocalStates(context)
    }

    fun deleteDownloadedAudio(context: Context, muezzinId: String): Boolean {
        val info = AdhanManifestRepository.findMuezzin(context, muezzinId)
        if (info?.isBundled == true || info?.isDefault == true || AdhanManifestRepository.isBuiltInDefaultId(muezzinId)) {
            return false
        }
        cancelDownload(context, muezzinId)
        val deleted = AdhanAudioCache.deleteCachedFile(context, muezzinId)
        refreshLocalStates(context)
        return deleted
    }

    fun deleteAllDownloadedAudio(context: Context): Int {
        activeCalls.values.forEach { runCatching { it.cancel() } }
        activeCalls.clear()
        val list = AdhanManifestRepository.getAllMuezzins(context)
        var removedCount = 0
        for (info in list) {
            if (info.isBundled || info.isDefault || AdhanManifestRepository.isBuiltInDefaultId(info.id)) continue
            cancelFlags.computeIfAbsent(info.id) { AtomicBoolean(false) }.set(true)
            val targetExisted = AdhanAudioCache.getTargetFile(context, info.id).exists()
            val partExisted = AdhanAudioCache.getPartFile(context, info.id).exists()
            if (AdhanAudioCache.deleteCachedFile(context, info.id) && (targetExisted || partExisted)) {
                removedCount++
            }
        }
        // Clean up any orphaned files inside adhan_audio dir (keeping manifest_override.json intact)
        runCatching {
            AdhanAudioCache.audioDir(context).listFiles()?.forEach { f ->
                if (f.isFile && f.name != "manifest_override.json") {
                    f.delete()
                }
            }
        }
        refreshLocalStates(context)
        return removedCount
    }

    suspend fun downloadMuezzin(
        context: Context,
        info: MuezzinDownloadInfo,
        forceRedownload: Boolean = false,
        onProgress: ((progressPercent: Int, downloadedBytes: Long, totalBytes: Long) -> Unit)? = null,
        httpClient: OkHttpClient = defaultClient
    ): AdhanDownloadResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val id = info.id
        if (id.isBlank() || info.isDefault || AdhanManifestRepository.isBuiltInDefaultId(id)) {
            return@withContext AdhanDownloadResult.Failure(
                muezzinId = id,
                reason = "الصوت المحلي الافتراضي لا يحتاج إلى تحميل.",
                retryable = false
            )
        }

        val mutex = mutexFor(id)
        if (!mutex.tryLock()) {
            Log.i(TAG, "AdhanAudioRepository: duplicate concurrent download ignored for $id")
            return@withContext AdhanDownloadResult.DuplicateIgnored(id)
        }

        val pauseFlag = pauseFlags.computeIfAbsent(id) { AtomicBoolean(false) }.apply { set(false) }
        val cancelFlag = cancelFlags.computeIfAbsent(id) { AtomicBoolean(false) }.apply { set(false) }

        val targetFile = AdhanAudioCache.getTargetFile(appContext, id)
        val partFile = AdhanAudioCache.getPartFile(appContext, id)
        val hadValidOldFile = AdhanAudioCache.isValidLocalFile(targetFile, info.sizeBytes, info.sha256)

        try {
            if (!forceRedownload && hadValidOldFile) {
                val len = targetFile.length()
                updateState(id) {
                    MuezzinDownloadState(
                        muezzinId = id,
                        status = AdhanDownloadStatus.DOWNLOADED,
                        progressPercent = 100,
                        downloadedBytes = len,
                        totalBytes = if (info.sizeBytes > 0L) info.sizeBytes else len,
                        isOfflineReady = true
                    )
                }
                return@withContext AdhanDownloadResult.Success(targetFile, alreadyCached = true)
            }

            val candidateUrls = AdhanDownloadResilience.buildCandidateUrls(info)
            if (candidateUrls.isEmpty()) {
                val msg = "لا يوجد رابط HTTPS مرخّص مهيّأ حاليًا لهذا المؤذن."
                Log.w(TAG, "AdhanAudioRepository: invalid/missing HTTPS URL for $id")
                updateState(id) {
                    MuezzinDownloadState(
                        muezzinId = id,
                        status = if (hadValidOldFile) AdhanDownloadStatus.DOWNLOADED else AdhanDownloadStatus.UNAVAILABLE,
                        progressPercent = if (hadValidOldFile) 100 else 0,
                        errorMessage = if (hadValidOldFile) null else msg,
                        isOfflineReady = hadValidOldFile
                    )
                }
                return@withContext AdhanDownloadResult.Failure(id, msg, retryable = false)
            }

            if (!isNetworkAvailable(appContext)) {
                val msg = AdhanDownloadResilience.formatClassifiedError(appContext, AdhanDownloadErrorType.NO_NETWORK)
                Log.i(TAG, "AdhanAudioRepository: no network for downloading $id")
                updateState(id) {
                    it.copy(
                        status = if (hadValidOldFile) AdhanDownloadStatus.DOWNLOADED else AdhanDownloadStatus.FAILED,
                        errorMessage = msg,
                        isOfflineReady = hadValidOldFile
                    )
                }
                return@withContext AdhanDownloadResult.Failure(id, msg, retryable = true)
            }

            targetFile.parentFile?.mkdirs()
            val existingPartBytes = if (partFile.exists() && partFile.length() > 0L) partFile.length() else 0L

            updateState(id) {
                MuezzinDownloadState(
                    muezzinId = id,
                    status = AdhanDownloadStatus.DOWNLOADING,
                    progressPercent = if (info.sizeBytes > 0L) {
                        ((existingPartBytes * 100L) / info.sizeBytes).toInt().coerceIn(0, 99)
                    } else 0,
                    downloadedBytes = existingPartBytes,
                    totalBytes = info.sizeBytes,
                    isOfflineReady = hadValidOldFile
                )
            }

            var transferSucceeded = false
            var lastFailureMsg = ""
            var lastRetryable = true
            var lastHttpCode: Int? = null

            for ((urlIndex, safeUrl) in candidateUrls.withIndex()) {
                val currentPartBytes = if (partFile.exists() && partFile.length() > 0L) partFile.length() else 0L
                val reqBuilder = Request.Builder().url(safeUrl)
                if (currentPartBytes > 0L) {
                    reqBuilder.addHeader("Range", "bytes=$currentPartBytes-")
                }
                val call = httpClient.newCall(reqBuilder.build())
                activeCalls[id] = call

                val attemptResult: Result<AdhanDownloadResult?> = runCatching {
                    call.execute().use responseUse@{ response ->
                        if (response.code == 416 && partFile.exists() && partFile.length() > 0L) {
                            transferSucceeded = true
                            return@responseUse null
                        } else if (!response.isSuccessful) {
                            val code = response.code
                            lastHttpCode = code
                            val retryable = code == 408 || code == 429 || code in 500..599
                            lastRetryable = retryable
                            lastFailureMsg = AdhanDownloadResilience.formatClassifiedError(
                                appContext,
                                AdhanDownloadErrorType.SERVER_ERROR,
                                httpCode = code
                            )
                            Log.w(TAG, "AdhanAudioRepository: HTTP $code for $id (urlIndex=$urlIndex/${candidateUrls.size})")
                            if (!retryable && urlIndex == candidateUrls.lastIndex) {
                                runCatching { partFile.delete() }
                            }
                            return@responseUse if (!retryable && urlIndex == candidateUrls.lastIndex) {
                                AdhanDownloadResult.Failure(id, lastFailureMsg, retryable = false)
                            } else null
                        } else {
                            val contentType = response.header("Content-Type")?.lowercase().orEmpty()
                            if (contentType.startsWith("text/") ||
                                contentType.contains("html") ||
                                contentType.contains("json")
                            ) {
                                val msg = AdhanDownloadResilience.formatClassifiedError(
                                    appContext,
                                    AdhanDownloadErrorType.INVALID_FILE
                                )
                                Log.w(TAG, "AdhanAudioRepository: rejected content-type '$contentType' for $id (urlIndex=$urlIndex)")
                                runCatching { partFile.delete() }
                                lastFailureMsg = msg
                                lastRetryable = false
                                return@responseUse if (urlIndex == candidateUrls.lastIndex) {
                                    AdhanDownloadResult.Failure(id, msg, retryable = false)
                                } else null
                            }

                            val body = response.body
                                ?: run {
                                    lastFailureMsg = AdhanDownloadResilience.formatClassifiedError(
                                        appContext,
                                        AdhanDownloadErrorType.SERVER_ERROR,
                                        httpCode = response.code
                                    )
                                    lastRetryable = true
                                    return@responseUse null
                                }

                            val appendMode = response.code == 206 && currentPartBytes > 0L
                            var writtenBytes = if (appendMode) currentPartBytes else 0L
                            val bodyLen = body.contentLength()
                            val totalBytes = when {
                                info.sizeBytes > 0L -> info.sizeBytes
                                bodyLen > 0L -> writtenBytes + bodyLen
                                else -> 0L
                            }

                            FileOutputStream(partFile, appendMode).use { output ->
                                body.byteStream().use { input ->
                                    val buffer = ByteArray(8192)
                                    var lastReportedPercent = -1
                                    while (true) {
                                        if (cancelFlag.get()) {
                                            throw CancellationException("Download cancelled")
                                        }
                                        if (pauseFlag.get()) {
                                            output.flush()
                                            val pct = computePercent(writtenBytes, totalBytes)
                                            updateState(id) {
                                                MuezzinDownloadState(
                                                    muezzinId = id,
                                                    status = AdhanDownloadStatus.PAUSED,
                                                    progressPercent = pct,
                                                    downloadedBytes = writtenBytes,
                                                    totalBytes = totalBytes,
                                                    isOfflineReady = hadValidOldFile
                                                )
                                            }
                                            return@responseUse AdhanDownloadResult.Paused(id, writtenBytes)
                                        }
                                        val read = input.read(buffer)
                                        if (read == -1) break
                                        output.write(buffer, 0, read)
                                        writtenBytes += read
                                        val pct = computePercent(writtenBytes, totalBytes)
                                        if (pct != lastReportedPercent) {
                                            lastReportedPercent = pct
                                            updateState(id) {
                                                MuezzinDownloadState(
                                                    muezzinId = id,
                                                    status = AdhanDownloadStatus.DOWNLOADING,
                                                    progressPercent = pct,
                                                    downloadedBytes = writtenBytes,
                                                    totalBytes = totalBytes,
                                                    isOfflineReady = hadValidOldFile
                                                )
                                            }
                                            onProgress?.invoke(pct, writtenBytes, totalBytes)
                                        }
                                    }
                                    output.flush()
                                }
                            }
                            transferSucceeded = true
                            return@responseUse null
                        }
                    }
                }

                if (attemptResult.isSuccess) {
                    val terminal = attemptResult.getOrNull()
                    if (terminal is AdhanDownloadResult.Paused) {
                        return@withContext terminal
                    }
                    if (transferSucceeded) break
                    if (terminal is AdhanDownloadResult.Failure && urlIndex == candidateUrls.lastIndex) {
                        updateState(id) {
                            it.copy(
                                status = if (hadValidOldFile) AdhanDownloadStatus.DOWNLOADED else AdhanDownloadStatus.FAILED,
                                errorMessage = terminal.reason,
                                isOfflineReady = hadValidOldFile
                            )
                        }
                        return@withContext terminal
                    }
                } else {
                    val err = attemptResult.exceptionOrNull()!!
                    if (err is CancellationException || cancelFlag.get() || pauseFlag.get()) {
                        throw err
                    }
                    val errType = AdhanDownloadResilience.classifyThrowable(err)
                    lastFailureMsg = AdhanDownloadResilience.formatClassifiedError(appContext, errType)
                    lastRetryable = errType.retryable
                    Log.w(TAG, "AdhanAudioRepository: URL attempt $urlIndex/${candidateUrls.size} failed ($errType) for $id", err)
                    if (!errType.retryable) break
                }
            }

            if (!transferSucceeded) {
                val finalMsg = lastFailureMsg.ifBlank {
                    AdhanDownloadResilience.formatClassifiedError(
                        appContext,
                        if (lastHttpCode != null) AdhanDownloadErrorType.SERVER_ERROR else AdhanDownloadErrorType.UNKNOWN,
                        lastHttpCode
                    )
                }
                recordDownloadFailureToLog(appContext, info, finalMsg)
                return@withContext handleFailure(id, hadValidOldFile, finalMsg, retryable = lastRetryable)
            }

            if (cancelFlag.get()) {
                runCatching { partFile.delete() }
                updateState(id) {
                    it.copy(
                        status = if (hadValidOldFile) AdhanDownloadStatus.DOWNLOADED else AdhanDownloadStatus.NOT_DOWNLOADED,
                        progressPercent = if (hadValidOldFile) 100 else 0,
                        isOfflineReady = hadValidOldFile
                    )
                }
                return@withContext AdhanDownloadResult.Cancelled(id)
            }

            updateState(id) {
                it.copy(
                    status = AdhanDownloadStatus.VERIFYING,
                    progressPercent = 99,
                    isOfflineReady = hadValidOldFile
                )
            }

            val preCheck = AdhanAudioCache.validateLocalFile(
                file = partFile,
                expectedSizeBytes = info.sizeBytes,
                expectedSha256 = info.sha256
            )
            val committed = if (preCheck.isValid) {
                AdhanAudioCache.commitPartFileSafely(
                    partFile = partFile,
                    targetFile = targetFile,
                    expectedSizeBytes = info.sizeBytes,
                    expectedSha256 = info.sha256
                )
            } else {
                runCatching { partFile.delete() }
                false
            }
            if (!committed) {
                val reasonSuffix = preCheck.failure?.let { " [${it.name}: ${preCheck.detail}]" }.orEmpty()
                val msg = "فشل التحقق من سلامة الملف (الحجم أو بصمة SHA-256 غير مطابقة).$reasonSuffix"
                recordDownloadFailureToLog(appContext, info, msg)
                updateState(id) {
                    MuezzinDownloadState(
                        muezzinId = id,
                        status = if (hadValidOldFile) AdhanDownloadStatus.DOWNLOADED else AdhanDownloadStatus.FAILED,
                        progressPercent = if (hadValidOldFile) 100 else 0,
                        downloadedBytes = if (hadValidOldFile) targetFile.length() else 0L,
                        totalBytes = info.sizeBytes,
                        errorMessage = msg,
                        isOfflineReady = hadValidOldFile
                    )
                }
                return@withContext AdhanDownloadResult.Failure(id, msg, retryable = false)
            }

            saveMetadata(appContext, info, targetFile)
            val finalSize = targetFile.length()
            updateState(id) {
                MuezzinDownloadState(
                    muezzinId = id,
                    status = AdhanDownloadStatus.DOWNLOADED,
                    progressPercent = 100,
                    downloadedBytes = finalSize,
                    totalBytes = if (info.sizeBytes > 0L) info.sizeBytes else finalSize,
                    isOfflineReady = true
                )
            }
            onProgress?.invoke(100, finalSize, finalSize)
            Log.i(TAG, "AdhanAudioRepository: downloaded & verified $id (${finalSize}B)")
            AdhanDownloadResult.Success(targetFile)
        } catch (ce: CancellationException) {
            if (pauseFlag.get()) {
                val bytes = if (partFile.exists()) partFile.length() else 0L
                updateState(id) {
                    it.copy(
                        status = AdhanDownloadStatus.PAUSED,
                        downloadedBytes = bytes,
                        progressPercent = computePercent(bytes, info.sizeBytes),
                        isOfflineReady = hadValidOldFile
                    )
                }
                AdhanDownloadResult.Paused(id, bytes)
            } else {
                runCatching { partFile.delete() }
                updateState(id) {
                    it.copy(
                        status = if (hadValidOldFile) AdhanDownloadStatus.DOWNLOADED else AdhanDownloadStatus.NOT_DOWNLOADED,
                        progressPercent = if (hadValidOldFile) 100 else 0,
                        isOfflineReady = hadValidOldFile
                    )
                }
                AdhanDownloadResult.Cancelled(id)
            }
        } catch (ioe: IOException) {
            if (pauseFlag.get()) {
                val bytes = if (partFile.exists()) partFile.length() else 0L
                updateState(id) {
                    it.copy(
                        status = AdhanDownloadStatus.PAUSED,
                        downloadedBytes = bytes,
                        progressPercent = computePercent(bytes, info.sizeBytes),
                        isOfflineReady = hadValidOldFile
                    )
                }
                AdhanDownloadResult.Paused(id, bytes)
            } else if (cancelFlag.get()) {
                runCatching { partFile.delete() }
                AdhanDownloadResult.Cancelled(id)
            } else {
                val msg = "تعذّر إكمال التحميل بسبب الشبكة: ${ioe.message ?: "خطأ اتصال"}"
                Log.w(TAG, "AdhanAudioRepository: IO failure for $id", ioe)
                recordDownloadFailureToLog(appContext, info, msg)
                handleFailure(id, hadValidOldFile, msg, retryable = true)
            }
        } catch (err: Throwable) {
            val msg = "خطأ غير متوقع أثناء تحميل الأذان: ${err.message ?: err.javaClass.simpleName}"
            Log.e(TAG, "AdhanAudioRepository: unexpected failure for $id", err)
            recordDownloadFailureToLog(appContext, info, msg)
            handleFailure(id, hadValidOldFile, msg, retryable = false)
        } finally {
            activeCalls.remove(id)
            mutex.unlock()
        }
    }

    private fun handleFailure(
        id: String,
        hadValidOldFile: Boolean,
        msg: String,
        retryable: Boolean
    ): AdhanDownloadResult.Failure {
        updateState(id) {
            it.copy(
                status = if (hadValidOldFile) AdhanDownloadStatus.DOWNLOADED else AdhanDownloadStatus.FAILED,
                progressPercent = if (hadValidOldFile) 100 else it.progressPercent,
                errorMessage = msg,
                isOfflineReady = hadValidOldFile
            )
        }
        return AdhanDownloadResult.Failure(id, msg, retryable = retryable)
    }

    private fun saveMetadata(context: Context, info: MuezzinDownloadInfo, targetFile: File) {
        runCatching {
            val sha = info.sha256.ifBlank { AdhanAudioCache.computeSha256(targetFile) }
            val meta = JSONObject().apply {
                put("id", info.id)
                put("version", info.version)
                put("sizeBytes", targetFile.length())
                put("sha256", sha)
                put("downloadedAtMillis", System.currentTimeMillis())
                put("license", info.license)
            }
            AdhanAudioCache.getMetadataFile(context, info.id).writeText(meta.toString(), Charsets.UTF_8)
        }.onFailure { err ->
            Log.w(TAG, "AdhanAudioRepository: failed writing metadata for ${info.id}", err)
        }
    }

    private fun recordDownloadFailureToLog(
        context: Context,
        info: MuezzinDownloadInfo,
        error: String
    ) {
        runCatching {
            NusukPreferences(context).recordAdhanAudioOutcome(
                id = "download_err_${info.id}_${System.currentTimeMillis() / 60_000L}",
                prayerKey = "AUDIO_DL",
                prayerNameAr = "تحميل صوت ${info.nameAr}",
                isTest = false,
                scheduledAtMillis = System.currentTimeMillis(),
                audioStatus = "فشل التحميل (تم حفظ الملف السليم السابق إن وجد)",
                error = error
            )
        }.onFailure { err ->
            Log.w(TAG, "AdhanAudioRepository: failed logging download failure", err)
        }
    }

    private fun computePercent(downloaded: Long, total: Long): Int {
        if (total <= 0L) return 0
        return ((downloaded * 100L) / total).toInt().coerceIn(0, 99)
    }

    private fun updateState(
        muezzinId: String,
        transform: (MuezzinDownloadState) -> MuezzinDownloadState
    ) {
        _downloadStates.update { map ->
            val current = map[muezzinId] ?: MuezzinDownloadState(muezzinId = muezzinId)
            map + (muezzinId to transform(current))
        }
    }
}

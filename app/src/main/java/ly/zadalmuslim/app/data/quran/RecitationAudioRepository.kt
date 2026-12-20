package ly.zadalmuslim.app.data.quran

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

enum class RecitationDownloadStatus {
    NOT_DOWNLOADED,
    QUEUED,
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    DOWNLOADED,
    FAILED,
    UNAVAILABLE
}

data class RecitationDownloadState(
    val qariId: String,
    val surahNumber: Int,
    val status: RecitationDownloadStatus = RecitationDownloadStatus.NOT_DOWNLOADED,
    val progressPercent: Int = 0,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val errorMessage: String? = null,
    val isOfflineReady: Boolean = false,
    val isVerified: Boolean = false,
    val hasManifestSha256: Boolean = false
) {
    val key: String get() = RecitationManifestEntry.makeKey(qariId, surahNumber)
    val verificationLabelAr: String
        get() = if (isVerified) "تم التحقق من الملف" else "لم يتم التحقق من البصمة"
}

data class DownloadedRecitationItem(
    val qariId: String,
    val qariNameAr: String,
    val surahNumber: Int,
    val sizeBytes: Long,
    val file: File
)

sealed class RecitationDownloadResult {
    data class Success(
        val file: File,
        val alreadyCached: Boolean = false,
        val isVerified: Boolean = false
    ) : RecitationDownloadResult()
    data class DuplicateIgnored(val key: String) : RecitationDownloadResult()
    data class Paused(val key: String, val downloadedBytes: Long) : RecitationDownloadResult()
    data class Cancelled(val key: String) : RecitationDownloadResult()
    data class Failure(
        val key: String,
        val reason: String,
        val retryable: Boolean
    ) : RecitationDownloadResult()
}

/**
 * Offline-first, resumable, integrity-verified Quran recitation downloader and storage manager.
 * Completely independent from Adhan/AlarmManager systems.
 *
 * Storage layout: `filesDir/quran_recitations/<qariId>/surah_<003d>.mp3`
 * - Writes strictly to `.part` temporary files.
 * - Supports HTTP `Range` (206 Partial Content) resume.
 * - Verifies minimum size / expected sizeBytes and SHA-256 before atomic `.bak` swap.
 * - Deletes `.part` on integrity failure while preserving any previously valid MP3.
 * - Never auto-downloads on Mushaf open.
 */
object RecitationAudioRepository {
    private const val TAG = "ZadQuran"
    const val ROOT_DIR_NAME = "quran_recitations"
    const val MIN_VALID_AUDIO_BYTES = 4096L
    const val PART_EXTENSION = ".part"
    const val BACKUP_EXTENSION = ".bak"
    const val META_EXTENSION = ".meta.json"

    @Volatile
    internal var httpClientOverride: OkHttpClient? = null

    @Volatile
    internal var allowInsecureLoopbackForTests: Boolean = false

    @Volatile
    internal var networkCheckOverride: ((Context) -> Boolean)? = null

    private val defaultClient: OkHttpClient by lazy {
        ly.zadalmuslim.app.network.NetworkModule.clientWithTimeouts(
            connectTimeoutSeconds = 15,
            readTimeoutSeconds = 45
        )
    }

    private fun client(): OkHttpClient = httpClientOverride ?: defaultClient

    private val mutexes = ConcurrentHashMap<String, Mutex>()
    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val pauseFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()

    private val _downloadStates = MutableStateFlow<Map<String, RecitationDownloadState>>(emptyMap())
    val downloadStates: StateFlow<Map<String, RecitationDownloadState>> = _downloadStates.asStateFlow()

    internal fun resetForTests() {
        httpClientOverride = null
        allowInsecureLoopbackForTests = false
        networkCheckOverride = null
        activeCalls.values.forEach { runCatching { it.cancel() } }
        activeCalls.clear()
        pauseFlags.clear()
        cancelFlags.clear()
        mutexes.clear()
        _downloadStates.value = emptyMap()
    }

    private fun mutexFor(key: String): Mutex = mutexes.computeIfAbsent(key) { Mutex() }

    private fun isUrlAllowed(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        if (RecitationManifestRepository.isValidHttpsUrl(url)) return true
        return allowInsecureLoopbackForTests &&
            (url.startsWith("http://127.0.0.1") || url.startsWith("http://localhost"))
    }

    private fun isNetworkAvailable(context: Context): Boolean =
        networkCheckOverride?.invoke(context) ?: AdhanAudioCache.isNetworkConnected(context)

    fun rootDir(context: Context): File =
        File(context.applicationContext.filesDir, ROOT_DIR_NAME)

    fun getTargetFile(context: Context, qariId: String, surahNumber: Int): File {
        val safeQari = RecitationManifestRepository.sanitizeQariId(qariId)
        val entry = RecitationManifestRepository.findEntry(context, safeQari, surahNumber)
        val safeFile = RecitationManifestRepository.sanitizeFileName(entry.fileName, surahNumber)
        return File(File(rootDir(context), safeQari), safeFile)
    }

    fun getPartFile(context: Context, qariId: String, surahNumber: Int): File {
        val target = getTargetFile(context, qariId, surahNumber)
        return File(target.parentFile, "${target.name}$PART_EXTENSION")
    }

    fun getMetadataFile(context: Context, qariId: String, surahNumber: Int): File {
        val target = getTargetFile(context, qariId, surahNumber)
        return File(target.parentFile, "${target.name}$META_EXTENSION")
    }

    fun isValidAudioContentType(contentType: String?): Boolean {
        val normalized = contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        if (normalized.isEmpty()) return true
        return normalized.startsWith("audio/") || normalized == "application/octet-stream"
    }

    fun hasValidAudioHeader(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() < 12L) return false
        return runCatching {
            val header = ByteArray(12)
            val read = file.inputStream().use { it.read(header) }
            if (read < 4) return@runCatching false
            val b0 = header[0].toInt() and 0xFF
            val b1 = header[1].toInt() and 0xFF
            val b2 = header[2].toInt() and 0xFF
            val b3 = header[3].toInt() and 0xFF
            val isId3 = b0 == 'I'.code && b1 == 'D'.code && b2 == '3'.code
            val isMpegSync = b0 == 0xFF && (b1 and 0xE0) == 0xE0 && (b1 and 0x18) != 0x08 && (b1 and 0x06) != 0x00
            val isOgg = b0 == 'O'.code && b1 == 'g'.code && b2 == 'g'.code && b3 == 'S'.code
            val isRiff = b0 == 'R'.code && b1 == 'I'.code && b2 == 'F'.code && b3 == 'F'.code
            val isMp4Audio = read >= 8 &&
                header[4].toInt() == 'f'.code &&
                header[5].toInt() == 't'.code &&
                header[6].toInt() == 'y'.code &&
                header[7].toInt() == 'p'.code
            isId3 || isMpegSync || isOgg || isRiff || isMp4Audio
        }.getOrDefault(false)
    }

    fun isValidLocalRecitationFile(
        file: File,
        expectedSizeBytes: Long = 0L,
        expectedSha256: String = ""
    ): Boolean {
        if (!file.exists() || !file.isFile) return false
        val actualSize = file.length()
        if (expectedSizeBytes > 0L) {
            if (actualSize != expectedSizeBytes) {
                Log.w(TAG, "RecitationAudioRepository: size mismatch for ${file.name} (actual=$actualSize expected=$expectedSizeBytes)")
                return false
            }
        } else if (actualSize < MIN_VALID_AUDIO_BYTES) {
            Log.w(TAG, "RecitationAudioRepository: incomplete/truncated file ${file.name} (actual=$actualSize)")
            return false
        }
        val normalizedExpected = expectedSha256.trim().lowercase()
        if (normalizedExpected.isNotEmpty()) {
            val actualSha = runCatching { AdhanAudioCache.computeSha256(file) }.getOrNull() ?: return false
            if (!actualSha.equals(normalizedExpected, ignoreCase = true)) {
                Log.w(TAG, "RecitationAudioRepository: SHA-256 mismatch for ${file.name}")
                return false
            }
        } else if (!hasValidAudioHeader(file)) {
            Log.w(TAG, "RecitationAudioRepository: invalid audio header for unverified file ${file.name}")
            return false
        }
        return true
    }

    fun getValidLocalSurahFile(
        context: Context,
        qariId: String,
        surahNumber: Int,
        expectedSizeBytes: Long = 0L,
        expectedSha256: String = ""
    ): File? {
        val target = getTargetFile(context, qariId, surahNumber)
        val entry = if (expectedSizeBytes <= 0L || expectedSha256.isBlank()) {
            RecitationManifestRepository.findEntry(context, qariId, surahNumber)
        } else null
        val effSize = if (expectedSizeBytes > 0L) expectedSizeBytes else entry?.sizeBytes ?: 0L
        val effSha = expectedSha256.ifBlank { entry?.sha256.orEmpty() }
        return target.takeIf { isValidLocalRecitationFile(it, effSize, effSha) }
    }

    fun refreshLocalStates(context: Context, qariId: String) {
        val safeQari = RecitationManifestRepository.sanitizeQariId(qariId)
        val currentMap = _downloadStates.value
        val updated = currentMap.toMutableMap()
        for (surahNumber in 1..114) {
            val entry = RecitationManifestRepository.findEntry(context, safeQari, surahNumber)
            val key = entry.key
            val existing = currentMap[key]
            if (existing != null && (
                    existing.status == RecitationDownloadStatus.DOWNLOADING ||
                        existing.status == RecitationDownloadStatus.VERIFYING ||
                        existing.status == RecitationDownloadStatus.QUEUED
                    )
            ) {
                continue
            }
            val validFile = getValidLocalSurahFile(
                context = context,
                qariId = safeQari,
                surahNumber = surahNumber,
                expectedSizeBytes = entry.sizeBytes,
                expectedSha256 = entry.sha256
            )
            if (validFile != null) {
                val len = validFile.length()
                val verified = entry.hasSha256
                updated[key] = RecitationDownloadState(
                    qariId = safeQari,
                    surahNumber = surahNumber,
                    status = RecitationDownloadStatus.DOWNLOADED,
                    progressPercent = 100,
                    downloadedBytes = len,
                    totalBytes = if (entry.sizeBytes > 0L) entry.sizeBytes else len,
                    isOfflineReady = true,
                    isVerified = verified,
                    hasManifestSha256 = verified
                )
            } else {
                val partFile = getPartFile(context, safeQari, surahNumber)
                val partBytes = if (partFile.exists()) partFile.length() else 0L
                val status = when {
                    existing?.status == RecitationDownloadStatus.FAILED -> RecitationDownloadStatus.FAILED
                    partBytes > 0L -> RecitationDownloadStatus.PAUSED
                    !isUrlAllowed(entry.audioUrl) -> RecitationDownloadStatus.UNAVAILABLE
                    else -> RecitationDownloadStatus.NOT_DOWNLOADED
                }
                updated[key] = RecitationDownloadState(
                    qariId = safeQari,
                    surahNumber = surahNumber,
                    status = status,
                    progressPercent = computePercent(partBytes, entry.sizeBytes),
                    downloadedBytes = partBytes,
                    totalBytes = entry.sizeBytes,
                    errorMessage = if (status == RecitationDownloadStatus.FAILED) existing?.errorMessage else null,
                    isOfflineReady = false,
                    isVerified = false,
                    hasManifestSha256 = entry.hasSha256
                )
            }
        }
        _downloadStates.value = updated
    }

    fun markQueued(context: Context, qariId: String, surahNumber: Int) {
        val safeQari = RecitationManifestRepository.sanitizeQariId(qariId)
        val hasLocal = getValidLocalSurahFile(context, safeQari, surahNumber) != null
        updateState(safeQari, surahNumber) {
            it.copy(
                status = RecitationDownloadStatus.QUEUED,
                errorMessage = null,
                isOfflineReady = hasLocal
            )
        }
    }

    fun pauseDownload(qariId: String, surahNumber: Int) {
        val key = RecitationManifestEntry.makeKey(qariId, surahNumber)
        pauseFlags.computeIfAbsent(key) { AtomicBoolean(false) }.set(true)
        activeCalls[key]?.let { runCatching { it.cancel() } }
        updateState(qariId, surahNumber) { current ->
            if (current.status == RecitationDownloadStatus.DOWNLOADING ||
                current.status == RecitationDownloadStatus.QUEUED
            ) {
                current.copy(status = RecitationDownloadStatus.PAUSED, errorMessage = null)
            } else {
                current
            }
        }
    }

    fun cancelDownload(context: Context, qariId: String, surahNumber: Int) {
        val key = RecitationManifestEntry.makeKey(qariId, surahNumber)
        cancelFlags.computeIfAbsent(key) { AtomicBoolean(false) }.set(true)
        activeCalls[key]?.let { runCatching { it.cancel() } }
        runCatching { getPartFile(context, qariId, surahNumber).delete() }
        refreshLocalStates(context, qariId)
    }

    fun deleteRecitation(context: Context, qariId: String, surahNumber: Int): Boolean {
        cancelDownload(context, qariId, surahNumber)
        val target = getTargetFile(context, qariId, surahNumber)
        val part = getPartFile(context, qariId, surahNumber)
        val bak = File(target.parentFile, "${target.name}$BACKUP_EXTENSION")
        val meta = getMetadataFile(context, qariId, surahNumber)
        val deleted = runCatching {
            val ok = !target.exists() || target.delete()
            part.delete()
            bak.delete()
            meta.delete()
            ok
        }.getOrDefault(false)
        refreshLocalStates(context, qariId)
        return deleted
    }

    fun deleteAllRecitations(context: Context): Int {
        activeCalls.values.forEach { runCatching { it.cancel() } }
        activeCalls.clear()
        val root = rootDir(context)
        if (!root.exists()) return 0
        var count = 0
        root.walkBottomUp().forEach { f ->
            if (f.isFile && f.name.endsWith(".mp3")) count++
            if (f != root) runCatching { f.delete() }
        }
        _downloadStates.value = emptyMap()
        return count
    }

    fun getDownloadedEntries(context: Context): List<DownloadedRecitationItem> {
        val root = rootDir(context)
        if (!root.exists() || !root.isDirectory) return emptyList()
        val items = mutableListOf<DownloadedRecitationItem>()
        root.listFiles()?.filter { it.isDirectory }?.forEach { qariDir ->
            val qariId = qariDir.name
            val qariName = RecitationManifestRepository.getQariDisplayName(qariId)
            qariDir.listFiles()?.filter { it.isFile && it.name.endsWith(".mp3") }?.forEach { file ->
                val surahNum = Regex("surah_(\\d{1,3})\\.mp3").find(file.name)
                    ?.groupValues?.getOrNull(1)?.toIntOrNull() ?: return@forEach
                if (surahNum in 1..114 && isValidLocalRecitationFile(file)) {
                    items.add(
                        DownloadedRecitationItem(
                            qariId = qariId,
                            qariNameAr = qariName,
                            surahNumber = surahNum,
                            sizeBytes = file.length(),
                            file = file
                        )
                    )
                }
            }
        }
        return items.sortedWith(compareBy({ it.qariNameAr }, { it.surahNumber }))
    }

    fun getTotalRecitationsSizeBytes(context: Context): Long {
        val root = rootDir(context)
        if (!root.exists()) return 0L
        return root.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    suspend fun downloadSurah(
        context: Context,
        entry: RecitationManifestEntry,
        forceRedownload: Boolean = false,
        onProgress: ((progressPercent: Int, downloadedBytes: Long, totalBytes: Long) -> Unit)? = null
    ): RecitationDownloadResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val qariId = RecitationManifestRepository.sanitizeQariId(entry.qariId)
        val surahNumber = entry.surahNumber.coerceIn(1, 114)
        val key = RecitationManifestEntry.makeKey(qariId, surahNumber)

        val mutex = mutexFor(key)
        if (!mutex.tryLock()) {
            Log.i(TAG, "RecitationAudioRepository: duplicate download ignored for $key")
            return@withContext RecitationDownloadResult.DuplicateIgnored(key)
        }

        val pauseFlag = pauseFlags.computeIfAbsent(key) { AtomicBoolean(false) }.apply { set(false) }
        val cancelFlag = cancelFlags.computeIfAbsent(key) { AtomicBoolean(false) }.apply { set(false) }

        val targetFile = getTargetFile(appContext, qariId, surahNumber)
        val partFile = getPartFile(appContext, qariId, surahNumber)
        val hasManifestSha = entry.hasSha256
        val hadValidOldFile = isValidLocalRecitationFile(targetFile, entry.sizeBytes, entry.sha256)

        try {
            if (!forceRedownload && hadValidOldFile) {
                val len = targetFile.length()
                updateState(qariId, surahNumber) {
                    RecitationDownloadState(
                        qariId = qariId,
                        surahNumber = surahNumber,
                        status = RecitationDownloadStatus.DOWNLOADED,
                        progressPercent = 100,
                        downloadedBytes = len,
                        totalBytes = if (entry.sizeBytes > 0L) entry.sizeBytes else len,
                        isOfflineReady = true,
                        isVerified = hasManifestSha,
                        hasManifestSha256 = hasManifestSha
                    )
                }
                return@withContext RecitationDownloadResult.Success(
                    targetFile,
                    alreadyCached = true,
                    isVerified = hasManifestSha
                )
            }

            val url = entry.audioUrl?.trim()
            if (!isUrlAllowed(url)) {
                val msg = "لا يوجد رابط HTTPS مرخّص مهيّأ لهذه التلاوة حاليًا."
                updateState(qariId, surahNumber) {
                    RecitationDownloadState(
                        qariId = qariId,
                        surahNumber = surahNumber,
                        status = if (hadValidOldFile) RecitationDownloadStatus.DOWNLOADED else RecitationDownloadStatus.UNAVAILABLE,
                        progressPercent = if (hadValidOldFile) 100 else 0,
                        errorMessage = if (hadValidOldFile) null else msg,
                        isOfflineReady = hadValidOldFile
                    )
                }
                return@withContext RecitationDownloadResult.Failure(key, msg, retryable = false)
            }

            if (!isNetworkAvailable(appContext)) {
                val msg = "لا يوجد اتصال بالإنترنت حاليًا."
                updateState(qariId, surahNumber) {
                    it.copy(
                        status = if (hadValidOldFile) RecitationDownloadStatus.DOWNLOADED else RecitationDownloadStatus.FAILED,
                        errorMessage = msg,
                        isOfflineReady = hadValidOldFile
                    )
                }
                return@withContext RecitationDownloadResult.Failure(key, msg, retryable = true)
            }

            targetFile.parentFile?.mkdirs()
            val existingPartBytes = if (partFile.exists() && partFile.length() > 0L) partFile.length() else 0L
            val safeUrl = url?.takeIf { it.isNotBlank() }
                ?: return@withContext RecitationDownloadResult.Failure(
                    key,
                    "رابط تحميل التلاوة غير متاح.",
                    retryable = false
                )
            val reqBuilder = Request.Builder().url(safeUrl)
            if (existingPartBytes > 0L) {
                reqBuilder.addHeader("Range", "bytes=$existingPartBytes-")
            }

            updateState(qariId, surahNumber) {
                RecitationDownloadState(
                    qariId = qariId,
                    surahNumber = surahNumber,
                    status = RecitationDownloadStatus.DOWNLOADING,
                    progressPercent = computePercent(existingPartBytes, entry.sizeBytes),
                    downloadedBytes = existingPartBytes,
                    totalBytes = entry.sizeBytes,
                    isOfflineReady = hadValidOldFile
                )
            }

            val call = client().newCall(reqBuilder.build())
            activeCalls[key] = call

            var serverExpectedSizeBytes = entry.sizeBytes
            call.execute().use { response ->
                if (response.code == 416 && partFile.exists() && partFile.length() > 0L) {
                    // Range already satisfied — proceed to verification
                } else if (!response.isSuccessful) {
                    val code = response.code
                    val retryable = code == 408 || code == 429 || code in 500..599
                    val msg = "فشل تحميل التلاوة (HTTP $code)."
                    if (!retryable) runCatching { partFile.delete() }
                    return@withContext handleFailure(qariId, surahNumber, key, hadValidOldFile, msg, retryable)
                } else {
                    val contentType = response.header("Content-Type")?.trim().orEmpty()
                    if (!isValidAudioContentType(contentType)) {
                        runCatching { partFile.delete() }
                        return@withContext handleFailure(
                            qariId,
                            surahNumber,
                            key,
                            hadValidOldFile,
                            "نوع الملف المستلم غير صالح ($contentType).",
                            retryable = false
                        )
                    }

                    val body = response.body
                        ?: return@withContext handleFailure(
                            qariId,
                            surahNumber,
                            key,
                            hadValidOldFile,
                            "الاستجابة فارغة من الخادم.",
                            retryable = true
                        )

                    val appendMode = response.code == 206 && existingPartBytes > 0L
                    var writtenBytes = if (appendMode) existingPartBytes else 0L
                    val headerLen = response.header("Content-Length")?.toLongOrNull() ?: -1L
                    val bodyLen = if (headerLen > 0L) headerLen else body.contentLength()
                    val totalBytes = when {
                        entry.sizeBytes > 0L -> entry.sizeBytes
                        bodyLen > 0L -> writtenBytes + bodyLen
                        else -> 0L
                    }
                    if (serverExpectedSizeBytes <= 0L && totalBytes > 0L) {
                        serverExpectedSizeBytes = totalBytes
                    }

                    FileOutputStream(partFile, appendMode).use { output ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(8192)
                            var lastPct = -1
                            while (true) {
                                if (cancelFlag.get()) throw CancellationException("Cancelled")
                                if (pauseFlag.get()) {
                                    output.flush()
                                    val pct = computePercent(writtenBytes, totalBytes)
                                    updateState(qariId, surahNumber) {
                                        RecitationDownloadState(
                                            qariId = qariId,
                                            surahNumber = surahNumber,
                                            status = RecitationDownloadStatus.PAUSED,
                                            progressPercent = pct,
                                            downloadedBytes = writtenBytes,
                                            totalBytes = totalBytes,
                                            isOfflineReady = hadValidOldFile
                                        )
                                    }
                                    return@withContext RecitationDownloadResult.Paused(key, writtenBytes)
                                }
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                writtenBytes += read
                                val pct = computePercent(writtenBytes, totalBytes)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    updateState(qariId, surahNumber) {
                                        RecitationDownloadState(
                                            qariId = qariId,
                                            surahNumber = surahNumber,
                                            status = RecitationDownloadStatus.DOWNLOADING,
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
                }
            }

            if (cancelFlag.get()) {
                runCatching { partFile.delete() }
                updateState(qariId, surahNumber) {
                    it.copy(
                        status = if (hadValidOldFile) RecitationDownloadStatus.DOWNLOADED else RecitationDownloadStatus.NOT_DOWNLOADED,
                        progressPercent = if (hadValidOldFile) 100 else 0,
                        isOfflineReady = hadValidOldFile
                    )
                }
                return@withContext RecitationDownloadResult.Cancelled(key)
            }

            updateState(qariId, surahNumber) {
                it.copy(status = RecitationDownloadStatus.VERIFYING, progressPercent = 99, isOfflineReady = hadValidOldFile)
            }

            val committed = commitPartFileSafely(
                partFile = partFile,
                targetFile = targetFile,
                expectedSizeBytes = serverExpectedSizeBytes,
                expectedSha256 = entry.sha256
            )
            if (!committed) {
                val msg = if (hasManifestSha) {
                    "فشل التحقق من سلامة ملف التلاوة (الحجم أو بصمة SHA-256 غير مطابقة)."
                } else {
                    "فشل التحقق من سلامة ملف التلاوة (الحجم أو نوع الملف غير صالح)."
                }
                updateState(qariId, surahNumber) {
                    RecitationDownloadState(
                        qariId = qariId,
                        surahNumber = surahNumber,
                        status = if (hadValidOldFile) RecitationDownloadStatus.DOWNLOADED else RecitationDownloadStatus.FAILED,
                        progressPercent = if (hadValidOldFile) 100 else 0,
                        downloadedBytes = if (hadValidOldFile) targetFile.length() else 0L,
                        totalBytes = serverExpectedSizeBytes,
                        errorMessage = msg,
                        isOfflineReady = hadValidOldFile,
                        isVerified = hadValidOldFile && hasManifestSha,
                        hasManifestSha256 = hasManifestSha
                    )
                }
                return@withContext RecitationDownloadResult.Failure(key, msg, retryable = false)
            }

            saveMetadata(appContext, entry, targetFile)
            val finalSize = targetFile.length()
            updateState(qariId, surahNumber) {
                RecitationDownloadState(
                    qariId = qariId,
                    surahNumber = surahNumber,
                    status = RecitationDownloadStatus.DOWNLOADED,
                    progressPercent = 100,
                    downloadedBytes = finalSize,
                    totalBytes = if (serverExpectedSizeBytes > 0L) serverExpectedSizeBytes else finalSize,
                    isOfflineReady = true,
                    isVerified = hasManifestSha,
                    hasManifestSha256 = hasManifestSha
                )
            }
            onProgress?.invoke(100, finalSize, finalSize)
            RecitationDownloadResult.Success(targetFile, isVerified = hasManifestSha)
        } catch (ce: CancellationException) {
            if (pauseFlag.get()) {
                val bytes = if (partFile.exists()) partFile.length() else 0L
                updateState(qariId, surahNumber) {
                    it.copy(
                        status = RecitationDownloadStatus.PAUSED,
                        downloadedBytes = bytes,
                        progressPercent = computePercent(bytes, entry.sizeBytes),
                        isOfflineReady = hadValidOldFile
                    )
                }
                RecitationDownloadResult.Paused(key, bytes)
            } else {
                runCatching { partFile.delete() }
                RecitationDownloadResult.Cancelled(key)
            }
        } catch (ioe: IOException) {
            if (pauseFlag.get()) {
                val bytes = if (partFile.exists()) partFile.length() else 0L
                updateState(qariId, surahNumber) {
                    it.copy(
                        status = RecitationDownloadStatus.PAUSED,
                        downloadedBytes = bytes,
                        progressPercent = computePercent(bytes, entry.sizeBytes),
                        isOfflineReady = hadValidOldFile
                    )
                }
                RecitationDownloadResult.Paused(key, bytes)
            } else if (cancelFlag.get()) {
                runCatching { partFile.delete() }
                RecitationDownloadResult.Cancelled(key)
            } else {
                val msg = "تعذّر إكمال تحميل التلاوة بسبب الشبكة: ${ioe.message ?: "خطأ اتصال"}"
                handleFailure(qariId, surahNumber, key, hadValidOldFile, msg, retryable = true)
            }
        } catch (err: Throwable) {
            val msg = "خطأ غير متوقع أثناء تحميل التلاوة: ${err.message ?: err.javaClass.simpleName}"
            handleFailure(qariId, surahNumber, key, hadValidOldFile, msg, retryable = false)
        } finally {
            activeCalls.remove(key)
            mutex.unlock()
        }
    }

    internal fun commitPartFileSafely(
        partFile: File,
        targetFile: File,
        expectedSizeBytes: Long = 0L,
        expectedSha256: String = ""
    ): Boolean {
        if (!isValidLocalRecitationFile(partFile, expectedSizeBytes, expectedSha256)) {
            Log.w(TAG, "RecitationAudioRepository: rejecting invalid .part file ${partFile.name}")
            runCatching { partFile.delete() }
            return false
        }
        val backupFile = File(targetFile.parentFile, "${targetFile.name}$BACKUP_EXTENSION")
        return runCatching {
            targetFile.parentFile?.mkdirs()
            if (backupFile.exists()) backupFile.delete()
            val hadExisting = targetFile.exists()
            if (hadExisting && !targetFile.renameTo(backupFile)) {
                return false
            }
            if (!partFile.renameTo(targetFile)) {
                if (hadExisting && backupFile.exists()) backupFile.renameTo(targetFile)
                return false
            }
            if (backupFile.exists()) backupFile.delete()
            true
        }.onFailure {
            if (!targetFile.exists() && backupFile.exists()) {
                runCatching { backupFile.renameTo(targetFile) }
            }
        }.getOrDefault(false)
    }

    private fun saveMetadata(context: Context, entry: RecitationManifestEntry, targetFile: File) {
        runCatching {
            val isVerified = entry.hasSha256
            val sha = if (isVerified) entry.sha256.trim().lowercase() else AdhanAudioCache.computeSha256(targetFile)
            val json = JSONObject().apply {
                put("qariId", entry.qariId)
                put("surahNumber", entry.surahNumber)
                put("version", entry.version)
                put("sizeBytes", targetFile.length())
                put("sha256", sha)
                put("isVerified", isVerified)
                put("sha256Source", if (isVerified) "manifest" else "local_only")
                put("downloadedAtMillis", System.currentTimeMillis())
                put("license", entry.license)
            }
            getMetadataFile(context, entry.qariId, entry.surahNumber)
                .writeText(json.toString(), Charsets.UTF_8)
        }
    }

    private fun handleFailure(
        qariId: String,
        surahNumber: Int,
        key: String,
        hadValidOldFile: Boolean,
        msg: String,
        retryable: Boolean
    ): RecitationDownloadResult.Failure {
        updateState(qariId, surahNumber) {
            it.copy(
                status = if (hadValidOldFile) RecitationDownloadStatus.DOWNLOADED else RecitationDownloadStatus.FAILED,
                progressPercent = if (hadValidOldFile) 100 else it.progressPercent,
                errorMessage = msg,
                isOfflineReady = hadValidOldFile
            )
        }
        return RecitationDownloadResult.Failure(key, msg, retryable = retryable)
    }

    private fun computePercent(downloaded: Long, total: Long): Int {
        if (total <= 0L) return 0
        return ((downloaded * 100L) / total).toInt().coerceIn(0, 99)
    }

    private fun updateState(
        qariId: String,
        surahNumber: Int,
        transform: (RecitationDownloadState) -> RecitationDownloadState
    ) {
        val safeQari = RecitationManifestRepository.sanitizeQariId(qariId)
        val safeSurah = surahNumber.coerceIn(1, 114)
        val key = RecitationManifestEntry.makeKey(safeQari, safeSurah)
        _downloadStates.update { map ->
            val current = map[key] ?: RecitationDownloadState(qariId = safeQari, surahNumber = safeSurah)
            map + (key to transform(current))
        }
    }
}

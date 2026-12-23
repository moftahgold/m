package ly.zadalmuslim.app.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import ly.zadalmuslim.app.data.AdhanAudioRepository
import ly.zadalmuslim.app.data.AdhanManifestRepository
import java.io.File
import java.security.MessageDigest

enum class AudioValidationFailure {
    MISSING,
    TOO_SMALL,
    SIZE_MISMATCH,
    SHA256_MISMATCH,
    HASH_ERROR
}

data class LocalAudioValidation(
    val file: File?,
    val failure: AudioValidationFailure? = null,
    val detail: String = ""
) {
    val isValid: Boolean get() = file != null && failure == null
}

/**
 * Local-first Adhan audio cache with strict integrity checks (existence, size, SHA-256)
 * and safe atomic replacement so an existing valid file is never lost on failure.
 *
 * IMPORTANT: Playback at Adhan time must ONLY read local files via [getCachedFile]
 * and must NEVER trigger network downloads.
 */
object AdhanAudioCache {
    private const val TAG = "ZadAlarm"
    const val AUDIO_DIR_NAME = "adhan_audio"
    const val MIN_VALID_AUDIO_BYTES = 8192L
    const val PART_EXTENSION = ".part"
    const val BACKUP_EXTENSION = ".bak"
    const val META_EXTENSION = ".meta.json"

    fun audioDir(context: Context): File =
        File(context.applicationContext.filesDir, AUDIO_DIR_NAME)

    private fun resolveSafeFileName(context: Context, muezzinId: String): String {
        val manifestInfo = runCatching {
            AdhanManifestRepository.findMuezzin(context, muezzinId)
        }.getOrNull()
        val candidate = manifestInfo?.fileName?.takeIf { it.isNotBlank() } ?: "$muezzinId.mp3"
        val sanitized = AdhanManifestRepository.sanitizeFileName(candidate, muezzinId)
        return sanitized.ifBlank { "${muezzinId.replace(Regex("[^a-zA-Z0-9_-]"), "")}.mp3" }
    }

    fun getTargetFile(context: Context, muezzinId: String): File {
        val dir = audioDir(context)
        return File(dir, resolveSafeFileName(context, muezzinId))
    }

    fun getPartFile(context: Context, muezzinId: String): File {
        val target = getTargetFile(context, muezzinId)
        return File(target.parentFile, "${target.name}$PART_EXTENSION")
    }

    fun getBackupFile(context: Context, muezzinId: String): File {
        val target = getTargetFile(context, muezzinId)
        return File(target.parentFile, "${target.name}$BACKUP_EXTENSION")
    }

    fun getMetadataFile(context: Context, muezzinId: String): File {
        val target = getTargetFile(context, muezzinId)
        return File(target.parentFile, "${target.name}$META_EXTENSION")
    }

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun validateLocalFile(
        file: File,
        expectedSizeBytes: Long = 0L,
        expectedSha256: String = ""
    ): LocalAudioValidation {
        if (!file.exists() || !file.isFile) {
            return LocalAudioValidation(
                file = null,
                failure = AudioValidationFailure.MISSING,
                detail = "path=${file.name}"
            )
        }
        val actualSize = file.length()
        if (expectedSizeBytes > 0L) {
            if (actualSize != expectedSizeBytes) {
                val detail = "actual=${actualSize}B expected=${expectedSizeBytes}B"
                Log.w(TAG, "AdhanAudioCache: size mismatch for ${file.name} ($detail)")
                return LocalAudioValidation(
                    file = null,
                    failure = AudioValidationFailure.SIZE_MISMATCH,
                    detail = detail
                )
            }
        } else if (actualSize <= MIN_VALID_AUDIO_BYTES) {
            val detail = "actual=${actualSize}B min=${MIN_VALID_AUDIO_BYTES}B"
            Log.w(TAG, "AdhanAudioCache: file too small for ${file.name} ($detail)")
            return LocalAudioValidation(
                file = null,
                failure = AudioValidationFailure.TOO_SMALL,
                detail = detail
            )
        }
        val normalizedExpectedSha = expectedSha256.trim().lowercase()
        if (normalizedExpectedSha.isNotEmpty()) {
            val actualSha = runCatching { computeSha256(file) }
                .onFailure { err ->
                    Log.w(TAG, "AdhanAudioCache: SHA-256 computation failed for ${file.name}", err)
                }.getOrNull()
                ?: return LocalAudioValidation(
                    file = null,
                    failure = AudioValidationFailure.HASH_ERROR,
                    detail = "sha256 computation failed for ${file.name}"
                )
            if (!actualSha.equals(normalizedExpectedSha, ignoreCase = true)) {
                val detail = "actual=${actualSha.take(10)}.. expected=${normalizedExpectedSha.take(10)}.."
                Log.w(TAG, "AdhanAudioCache: SHA-256 mismatch for ${file.name} ($detail)")
                return LocalAudioValidation(
                    file = null,
                    failure = AudioValidationFailure.SHA256_MISMATCH,
                    detail = detail
                )
            }
        }
        return LocalAudioValidation(file = file, failure = null, detail = "ok:${actualSize}B")
    }

    fun isValidLocalFile(
        file: File,
        expectedSizeBytes: Long = 0L,
        expectedSha256: String = ""
    ): Boolean = validateLocalFile(file, expectedSizeBytes, expectedSha256).isValid

    fun validateCachedFile(
        context: Context,
        muezzinId: String,
        expectedSizeBytes: Long = 0L,
        expectedSha256: String = ""
    ): LocalAudioValidation {
        if (muezzinId.isBlank() || AdhanManifestRepository.isBuiltInDefaultId(muezzinId)) {
            return LocalAudioValidation(file = null, failure = AudioValidationFailure.MISSING, detail = "built_in_default")
        }
        val target = getTargetFile(context, muezzinId)
        val manifestInfo = if (expectedSizeBytes <= 0L || expectedSha256.isBlank()) {
            runCatching { AdhanManifestRepository.findMuezzin(context, muezzinId) }.getOrNull()
        } else null
        val effectiveSize = if (expectedSizeBytes > 0L) expectedSizeBytes else manifestInfo?.sizeBytes ?: 0L
        val effectiveSha = expectedSha256.ifBlank { manifestInfo?.sha256.orEmpty() }
        return validateLocalFile(target, effectiveSize, effectiveSha)
    }

    /**
     * Local-first lookup. Returns the cached audio file ONLY when it exists and passes
     * size/SHA-256 checks (when known). Never touches the network and never deletes files.
     */
    fun getCachedFile(
        context: Context,
        muezzinId: String,
        expectedSizeBytes: Long = 0L,
        expectedSha256: String = ""
    ): File? {
        if (muezzinId.isBlank() || AdhanManifestRepository.isBuiltInDefaultId(muezzinId)) return null
        return validateCachedFile(context, muezzinId, expectedSizeBytes, expectedSha256).file
    }

    fun getCachedFileSize(context: Context, muezzinId: String): Long {
        if (muezzinId.isBlank() || AdhanManifestRepository.isBuiltInDefaultId(muezzinId)) return 0L
        val file = getCachedFile(context, muezzinId) ?: return 0L
        return file.length()
    }

    /**
     * Atomically promotes a verified `.part` file to [targetFile] without risking loss
     * of an existing valid [targetFile]. On verification failure, only [partFile] is deleted.
     */
    fun commitPartFileSafely(
        partFile: File,
        targetFile: File,
        expectedSizeBytes: Long = 0L,
        expectedSha256: String = ""
    ): Boolean {
        val check = validateLocalFile(partFile, expectedSizeBytes, expectedSha256)
        if (!check.isValid) {
            Log.w(TAG, "AdhanAudioCache: rejecting invalid .part file ${partFile.name} (${check.failure}: ${check.detail}); keeping existing file untouched")
            runCatching { partFile.delete() }
            return false
        }

        val backupFile = File(targetFile.parentFile, "${targetFile.name}$BACKUP_EXTENSION")
        return runCatching {
            targetFile.parentFile?.mkdirs()
            if (backupFile.exists()) backupFile.delete()

            val hadExisting = targetFile.exists()
            if (hadExisting) {
                if (!targetFile.renameTo(backupFile)) {
                    Log.w(TAG, "AdhanAudioCache: failed backing up existing ${targetFile.name}; aborting replace")
                    return false
                }
            }

            if (!partFile.renameTo(targetFile)) {
                Log.w(TAG, "AdhanAudioCache: renameTo failed for ${targetFile.name}; restoring backup")
                if (hadExisting && backupFile.exists()) {
                    backupFile.renameTo(targetFile)
                }
                return false
            }

            if (backupFile.exists()) backupFile.delete()
            Log.i(TAG, "AdhanAudioCache: safely committed ${targetFile.name} (${targetFile.length()}B)")
            true
        }.onFailure { err ->
            Log.e(TAG, "AdhanAudioCache: commitPartFileSafely threw for ${targetFile.name}", err)
            if (!targetFile.exists() && backupFile.exists()) {
                runCatching { backupFile.renameTo(targetFile) }
            }
        }.getOrDefault(false)
    }

    /**
     * Explicit user-requested deletion or controlled cleanup.
     */
    fun deleteCachedFile(context: Context, muezzinId: String): Boolean {
        if (muezzinId.isBlank()) return false
        return runCatching {
            val target = getTargetFile(context, muezzinId)
            val part = getPartFile(context, muezzinId)
            val legacyTmp = File(target.parentFile, "${target.name}.tmp")
            val bak = getBackupFile(context, muezzinId)
            val meta = getMetadataFile(context, muezzinId)
            val deletedTarget = !target.exists() || target.delete()
            part.delete()
            legacyTmp.delete()
            bak.delete()
            meta.delete()
            deletedTarget
        }.onFailure { err ->
            Log.w(TAG, "AdhanAudioCache.deleteCachedFile failed for $muezzinId", err)
        }.getOrDefault(false)
    }

    fun deletePartFile(context: Context, muezzinId: String) {
        if (muezzinId.isBlank()) return
        runCatching {
            getPartFile(context, muezzinId).delete()
        }.onFailure { err ->
            Log.w(TAG, "AdhanAudioCache.deletePartFile failed for $muezzinId", err)
        }
    }

    fun isHttpsUrl(url: String?): Boolean = AdhanManifestRepository.isValidHttpsUrl(url)

    fun isNetworkConnected(context: Context): Boolean {
        return runCatching {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.onFailure { err ->
            Log.w(TAG, "AdhanAudioCache.isNetworkConnected check failed", err)
        }.getOrDefault(false)
    }

    /**
     * Kept for backward source compatibility only; delegates to [AdhanAudioRepository].
     * Never called from AdhanAlarmService or AdhanAlarmActivity at Adhan time.
     */
    suspend fun prefetchMuezzin(
        context: Context,
        muezzinId: String,
        audioUrl: String?
    ): File? {
        val base = AdhanManifestRepository.findMuezzin(context, muezzinId)
        val info = base?.copy(audioUrl = audioUrl ?: base.audioUrl)
            ?: return null
        AdhanAudioRepository.downloadMuezzin(context, info)
        return getCachedFile(context, muezzinId, info.sizeBytes, info.sha256)
    }
}

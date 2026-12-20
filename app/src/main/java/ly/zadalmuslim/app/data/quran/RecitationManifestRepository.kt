package ly.zadalmuslim.app.data.quran

import android.content.Context
import android.util.Log
import ly.zadalmuslim.app.model.NusukCatalog
import org.json.JSONObject
import java.io.File
import java.net.URI

data class RecitationManifestEntry(
    val qariId: String,
    val surahNumber: Int,
    val fileName: String = defaultFileName(surahNumber),
    val audioUrl: String? = null,
    val sizeBytes: Long = 0L,
    val sha256: String = "",
    val version: Int = 1,
    val license: String = "",
    val licenseUrl: String = ""
) {
    val key: String
        get() = makeKey(qariId, surahNumber)

    val hasSha256: Boolean
        get() = SHA256_REGEX.matches(sha256.trim())

    companion object {
        private val SHA256_REGEX = Regex("^[0-9a-fA-F]{64}$")

        fun makeKey(qariId: String, surahNumber: Int): String =
            "${qariId.trim()}_${surahNumber.coerceIn(1, 114)}"

        fun defaultFileName(surahNumber: Int): String =
            "surah_%03d.mp3".format(surahNumber.coerceIn(1, 114))
    }
}

data class RecitationManifest(
    val schemaVersion: Int = 1,
    val manifestVersion: Int = 1,
    val updatedAt: String = "",
    val remoteManifestUrl: String = "",
    val entries: List<RecitationManifestEntry> = emptyList()
)

/**
 * Loads and validates the updatable Quran recitation manifest (`assets/recitation_manifest.json`,
 * optionally overridden by a locally saved updated manifest file).
 * Strictly enforces HTTPS-only URLs and rejects unsafe file names or path traversal.
 */
object RecitationManifestRepository {
    private const val TAG = "ZadQuran"
    const val ASSET_FILE_NAME = "recitation_manifest.json"
    private const val OVERRIDE_FILE_NAME = "recitation_manifest_override.json"

    @Volatile
    private var cachedManifest: RecitationManifest? = null

    @Volatile
    internal var testOverrideManifest: RecitationManifest? = null

    fun resetCacheForTests() {
        cachedManifest = null
        testOverrideManifest = null
    }

    fun isValidHttpsUrl(url: String?): Boolean {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        return runCatching {
            val uri = URI(trimmed)
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    fun sanitizeQariId(raw: String?): String {
        val cleaned = raw?.trim().orEmpty().replace(Regex("[^a-zA-Z0-9._-]"), "")
        return cleaned.replace("..", "").ifBlank { "ar.alafasy" }
    }

    fun sanitizeFileName(raw: String?, surahNumber: Int): String {
        val candidate = raw?.trim().orEmpty()
        val fallback = RecitationManifestEntry.defaultFileName(surahNumber)
        if (candidate.isEmpty()) return fallback
        val hasTraversal = candidate.contains("..") || candidate.contains("/") || candidate.contains("\\")
        if (hasTraversal) {
            Log.w(TAG, "RecitationManifestRepository: rejected unsafe fileName='$candidate' for surah=$surahNumber")
            return fallback
        }
        return candidate
    }

    fun parseManifestJson(rawJson: String): RecitationManifest {
        val root = JSONObject(rawJson)
        val schemaVersion = root.optInt("schemaVersion", 1)
        val manifestVersion = root.optInt("manifestVersion", 1)
        val updatedAt = root.optString("updatedAt", "")
        val rawRemote = root.optString("remoteManifestUrl", "").trim()
        val remoteManifestUrl = if (rawRemote.isNotEmpty() && isValidHttpsUrl(rawRemote)) {
            rawRemote
        } else {
            if (rawRemote.isNotEmpty()) {
                Log.w(TAG, "RecitationManifestRepository: ignored non-HTTPS remoteManifestUrl")
            }
            ""
        }

        val entriesArray = root.optJSONArray("entries")
        val entries = mutableListOf<RecitationManifestEntry>()
        if (entriesArray != null) {
            for (i in 0 until entriesArray.length()) {
                val obj = entriesArray.optJSONObject(i) ?: continue
                val rawQariId = obj.optString("qariId", "").trim()
                val surahNumber = obj.optInt("surahNumber", 0)
                if (rawQariId.isEmpty() || surahNumber !in 1..114) continue
                val qariId = sanitizeQariId(rawQariId)
                val fileName = sanitizeFileName(obj.optString("fileName", ""), surahNumber)
                val rawAudioUrl = obj.optString("audioUrl", "").trim()
                val audioUrl = when {
                    rawAudioUrl.isEmpty() -> null
                    isValidHttpsUrl(rawAudioUrl) -> rawAudioUrl
                    else -> {
                        Log.w(TAG, "RecitationManifestRepository: rejected non-HTTPS audioUrl for $qariId/$surahNumber")
                        null
                    }
                }
                val rawLicenseUrl = obj.optString("licenseUrl", "").trim()
                val licenseUrl = if (rawLicenseUrl.isNotEmpty() && isValidHttpsUrl(rawLicenseUrl)) {
                    rawLicenseUrl
                } else ""
                entries.add(
                    RecitationManifestEntry(
                        qariId = qariId,
                        surahNumber = surahNumber,
                        fileName = fileName,
                        audioUrl = audioUrl,
                        sizeBytes = obj.optLong("sizeBytes", 0L).coerceAtLeast(0L),
                        sha256 = obj.optString("sha256", "").trim().lowercase(),
                        version = obj.optInt("version", 1).coerceAtLeast(1),
                        license = obj.optString("license", "").trim(),
                        licenseUrl = licenseUrl
                    )
                )
            }
        }

        return RecitationManifest(
            schemaVersion = schemaVersion,
            manifestVersion = manifestVersion,
            updatedAt = updatedAt,
            remoteManifestUrl = remoteManifestUrl,
            entries = entries
        )
    }

    fun loadManifest(context: Context, forceReload: Boolean = false): RecitationManifest {
        testOverrideManifest?.let { return it }
        if (!forceReload) {
            cachedManifest?.let { return it }
        }
        val appContext = context.applicationContext
        val overrideFile = File(File(appContext.filesDir, RecitationAudioRepository.ROOT_DIR_NAME), OVERRIDE_FILE_NAME)
        val parsed = runCatching {
            if (overrideFile.exists() && overrideFile.length() > 0L) {
                parseManifestJson(overrideFile.readText(Charsets.UTF_8))
            } else {
                appContext.assets.open(ASSET_FILE_NAME).bufferedReader(Charsets.UTF_8).use { reader ->
                    parseManifestJson(reader.readText())
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "RecitationManifestRepository: failed loading manifest", err)
        }.getOrElse {
            RecitationManifest()
        }
        cachedManifest = parsed
        return parsed
    }

    fun findEntry(
        context: Context,
        qariId: String,
        surahNumber: Int
    ): RecitationManifestEntry {
        val safeQariId = sanitizeQariId(qariId)
        val safeSurah = surahNumber.coerceIn(1, 114)
        val manifest = loadManifest(context)
        return manifest.entries.firstOrNull {
            it.qariId == safeQariId && it.surahNumber == safeSurah
        } ?: RecitationManifestEntry(
            qariId = safeQariId,
            surahNumber = safeSurah,
            fileName = RecitationManifestEntry.defaultFileName(safeSurah),
            audioUrl = null,
            license = "بانتظار مصدر مرخّص وموثّق عبر HTTPS"
        )
    }

    fun getQariDisplayName(qariId: String): String =
        NusukCatalog.qaris.firstOrNull { it.id == qariId }?.nameAr ?: qariId
}

package ly.zadalmuslim.app.data

import android.content.Context
import android.util.Log
import ly.zadalmuslim.app.model.MuezzinDownloadInfo
import ly.zadalmuslim.app.model.NusukCatalog
import org.json.JSONObject
import java.io.File
import java.net.URI

data class AdhanManifest(
    val schemaVersion: Int = 1,
    val manifestVersion: Int = 1,
    val updatedAt: String = "",
    val remoteManifestUrl: String = "",
    val defaultMuezzinId: String = "system_alarm",
    val muezzins: List<MuezzinDownloadInfo> = NusukCatalog.muezzins
)

/**
 * Loads and validates the updatable Adhan audio manifest (assets/adhan_manifest.json,
 * optionally overridden by a locally saved updated manifest file).
 * Strictly enforces HTTPS-only URLs and rejects unsafe file names.
 */
object AdhanManifestRepository {
    private const val TAG = "ZadAlarm"
    const val ASSET_FILE_NAME = "adhan_manifest.json"
    private const val OVERRIDE_FILE_NAME = "manifest_override.json"

    @Volatile
    private var cachedManifest: AdhanManifest? = null

    @Volatile
    internal var testOverrideManifest: AdhanManifest? = null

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

    fun sanitizeFileName(raw: String?, fallbackId: String): String {
        val candidate = raw?.trim().orEmpty()
        if (candidate.isEmpty()) return ""
        val hasTraversal = candidate.contains("..") || candidate.contains("/") || candidate.contains("\\")
        if (hasTraversal) {
            Log.w(TAG, "AdhanManifestRepository: rejected unsafe fileName='$candidate' for id=$fallbackId")
            return if (fallbackId == "system_alarm") "" else "${fallbackId.replace(Regex("[^a-zA-Z0-9_-]"), "")}.mp3"
        }
        return candidate
    }

    fun parseManifestJson(rawJson: String): AdhanManifest {
        val root = JSONObject(rawJson)
        val schemaVersion = root.optInt("schemaVersion", 1)
        val manifestVersion = root.optInt("manifestVersion", 1)
        val updatedAt = root.optString("updatedAt", "")
        val rawRemoteUrl = root.optString("remoteManifestUrl", "").trim()
        val remoteManifestUrl = if (rawRemoteUrl.isNotEmpty() && isValidHttpsUrl(rawRemoteUrl)) {
            rawRemoteUrl
        } else {
            if (rawRemoteUrl.isNotEmpty()) {
                Log.w(TAG, "AdhanManifestRepository: ignored non-HTTPS remoteManifestUrl='$rawRemoteUrl'")
            }
            ""
        }
        val defaultId = root.optString("defaultMuezzinId", "system_alarm").ifBlank { "system_alarm" }
        val array = root.optJSONArray("muezzins")
        val list = mutableListOf<MuezzinDownloadInfo>()
        if (array != null) {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                if (id.isEmpty()) continue
                val nameAr = obj.optString("nameAr", id).ifBlank { id }
                val originAr = obj.optString("originAr", "")
                val name = obj.optString("name", id).ifBlank { id }
                val rawAudioUrl = obj.optString("audioUrl", "").trim()
                val audioUrl = when {
                    rawAudioUrl.isEmpty() -> null
                    isValidHttpsUrl(rawAudioUrl) -> rawAudioUrl
                    else -> {
                        Log.w(TAG, "AdhanManifestRepository: rejected non-HTTPS audioUrl for $id")
                        null
                    }
                }
                val rawLicenseUrl = obj.optString("licenseUrl", "").trim()
                val licenseUrl = if (rawLicenseUrl.isNotEmpty() && isValidHttpsUrl(rawLicenseUrl)) {
                    rawLicenseUrl
                } else {
                    if (rawLicenseUrl.isNotEmpty()) {
                        Log.w(TAG, "AdhanManifestRepository: rejected non-HTTPS licenseUrl for $id")
                    }
                    ""
                }
                val isDefault = obj.optBoolean("isDefault", id == defaultId)
                val fileName = sanitizeFileName(
                    obj.optString("fileName", if (isDefault) "" else "$id.mp3"),
                    id
                )
                val sizeBytes = obj.optLong("sizeBytes", 0L).coerceAtLeast(0L)
                val sha256 = obj.optString("sha256", "").trim().lowercase()
                val version = obj.optInt("version", 1).coerceAtLeast(1)
                val durationSeconds = obj.optInt("durationSeconds", 0).coerceAtLeast(0)
                val license = obj.optString("license", "").trim()
                val sourceNote = obj.optString("sourceNote", "").trim()

                list.add(
                    MuezzinDownloadInfo(
                        id = id,
                        nameAr = nameAr,
                        originAr = originAr,
                        audioUrl = audioUrl,
                        name = name,
                        fileName = fileName,
                        sizeBytes = sizeBytes,
                        sha256 = sha256,
                        version = version,
                        durationSeconds = durationSeconds,
                        isDefault = isDefault,
                        license = license,
                        licenseUrl = licenseUrl,
                        sourceNote = sourceNote
                    )
                )
            }
        }
        val finalList = if (list.isEmpty()) NusukCatalog.muezzins else list
        return AdhanManifest(
            schemaVersion = schemaVersion,
            manifestVersion = manifestVersion,
            updatedAt = updatedAt,
            remoteManifestUrl = remoteManifestUrl,
            defaultMuezzinId = defaultId,
            muezzins = finalList
        )
    }

    fun loadManifest(context: Context, forceReload: Boolean = false): AdhanManifest {
        testOverrideManifest?.let { return it }
        if (!forceReload) {
            cachedManifest?.let { return it }
        }
        val appContext = context.applicationContext
        val overrideFile = File(File(appContext.filesDir, "adhan_audio"), OVERRIDE_FILE_NAME)
        val parsed = runCatching {
            if (overrideFile.exists() && overrideFile.length() > 0L) {
                parseManifestJson(overrideFile.readText(Charsets.UTF_8))
            } else {
                appContext.assets.open(ASSET_FILE_NAME).bufferedReader(Charsets.UTF_8).use { reader ->
                    parseManifestJson(reader.readText())
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "AdhanManifestRepository: failed loading manifest, falling back to catalog", err)
        }.getOrElse {
            AdhanManifest(muezzins = NusukCatalog.muezzins)
        }
        cachedManifest = parsed
        return parsed
    }

    fun getAllMuezzins(context: Context): List<MuezzinDownloadInfo> =
        loadManifest(context).muezzins

    fun findMuezzin(context: Context, muezzinId: String): MuezzinDownloadInfo? {
        val list = getAllMuezzins(context)
        return list.firstOrNull { it.id == muezzinId }
            ?: NusukCatalog.muezzins.firstOrNull { it.id == muezzinId }
    }

    fun getDefaultMuezzin(context: Context): MuezzinDownloadInfo {
        val manifest = loadManifest(context)
        return manifest.muezzins.firstOrNull { it.id == manifest.defaultMuezzinId }
            ?: manifest.muezzins.firstOrNull { it.isDefault }
            ?: NusukCatalog.muezzins.last()
    }
}

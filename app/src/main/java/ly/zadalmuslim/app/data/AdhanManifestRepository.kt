package ly.zadalmuslim.app.data

import android.content.Context
import android.util.Log
import ly.zadalmuslim.app.model.MuezzinDownloadInfo
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.model.PrayerKey
import org.json.JSONObject
import java.io.File
import java.net.URI

data class AdhanManifest(
    val schemaVersion: Int = 1,
    val manifestVersion: Int = 1,
    val updatedAt: String = "",
    val remoteManifestUrl: String = "",
    val defaultMuezzinId: String = AdhanManifestRepository.DEFAULT_MUEZZIN_ID,
    val muezzins: List<MuezzinDownloadInfo> = NusukCatalog.muezzins
)

/**
 * Loads and validates the updatable Adhan audio manifest (assets/adhan_manifest.json,
 * optionally overridden by a locally saved updated manifest file).
 * Strictly enforces HTTPS-only URLs, sanitized filenames, and manifest-driven bundled raw names.
 */
object AdhanManifestRepository {
    private const val TAG = "ZadAlarm"
    const val ASSET_FILE_NAME = "adhan_manifest.json"
    private const val OVERRIDE_FILE_NAME = "manifest_override.json"

    // Kept for backward compatibility with legacy prefs, tests, and default fallback.
    const val BUNDLED_REGULAR_ID = "bundled_regular"
    const val BUNDLED_FAJR_ID = "bundled_fajr"
    const val BUNDLED_MAKKAH_ID = "bundled_makkah"
    const val BUNDLED_MADINAH_ID = "bundled_madinah"
    const val BUNDLED_ALAQSA_ID = "bundled_alaqsa"
    const val LEGACY_DEFAULT_ID = "adhan_default"
    const val DEFAULT_MUEZZIN_ID = BUNDLED_REGULAR_ID
    const val LEGACY_SYSTEM_ALARM_ID = "system_alarm"

    /** Maps removed downloadable IDs to their new bundled IDs. */
    val LEGACY_BUNDLED_MIGRATION: Map<String, String> = mapOf(
        "makkah" to BUNDLED_MAKKAH_ID,
        "madinah" to BUNDLED_MADINAH_ID,
        "alaqsa" to BUNDLED_ALAQSA_ID
    )

    private val LEGACY_RAW_NAME_ALIASES: Map<String, String> = mapOf(
        BUNDLED_REGULAR_ID to "adhan_regular",
        BUNDLED_FAJR_ID to "adhan_fajr",
        BUNDLED_MAKKAH_ID to "adhan_makkah",
        BUNDLED_MADINAH_ID to "adhan_madinah",
        BUNDLED_ALAQSA_ID to "adhan_alaqsa",
        LEGACY_DEFAULT_ID to "adhan_default"
    )

    private val SAFE_RAW_RES_NAME = Regex("^[a-z0-9_]+$")

    @Volatile
    private var cachedManifest: AdhanManifest? = null

    fun resetCacheForTests() {
        cachedManifest = null
    }

    fun isBuiltInDefaultId(muezzinId: String?): Boolean {
        val id = muezzinId?.trim().orEmpty()
        if (id.isEmpty()) return false
        if (id in MuezzinDownloadInfo.BUILT_IN_IDS) return true
        val manifestEntry = cachedManifest?.muezzins?.firstOrNull { it.id == id }
        return manifestEntry?.isBundled == true || manifestEntry?.isDefault == true
    }

    fun isBundledEntry(info: MuezzinDownloadInfo?): Boolean =
        info != null && (info.bundled || info.rawResName.isNotBlank() || info.id in MuezzinDownloadInfo.BUNDLED_RAW_IDS)

    fun sanitizeRawResName(raw: String?): String {
        val candidate = raw?.trim()?.lowercase().orEmpty()
        if (candidate.isEmpty()) return ""
        return if (SAFE_RAW_RES_NAME.matches(candidate)) candidate else ""
    }

    /**
     * Resolves a stable bundled muezzin identifier to its runtime `R.raw.*` resource ID
     * using `rawResName` from [muezzins] first, with legacy ID aliases only as fallback.
     * Never persists integer resource IDs across app versions.
     */
    fun resolveBundledRawResId(
        muezzinId: String?,
        muezzins: List<MuezzinDownloadInfo> = cachedManifest?.muezzins ?: emptyList(),
        lookup: (String) -> Int
    ): Int {
        val id = muezzinId?.trim().orEmpty()
        if (id.isEmpty() || id == LEGACY_SYSTEM_ALARM_ID) return 0
        val entry = muezzins.firstOrNull { it.id == id }
        val manifestRawName = sanitizeRawResName(entry?.rawResName)
        if (manifestRawName.isNotEmpty()) {
            val resId = lookup(manifestRawName)
            if (resId != 0) return resId
            // If manifest explicitly defines rawResName for this bundled entry and it is missing, return 0.
            if (entry?.bundled == true) return 0
        }
        val legacyAlias = LEGACY_RAW_NAME_ALIASES[id] ?: return 0
        return lookup(legacyAlias)
    }

    fun resolveBundledRawResId(
        muezzinId: String?,
        lookup: (String) -> Int
    ): Int = resolveBundledRawResId(
        muezzinId = muezzinId,
        muezzins = cachedManifest?.muezzins ?: NusukCatalog.muezzins,
        lookup = lookup
    )

    fun resolveBundledRawResId(context: Context, muezzinId: String?): Int {
        val manifest = loadManifest(context)
        return resolveBundledRawResId(muezzinId, manifest.muezzins) { resName ->
            context.resources.getIdentifier(resName, "raw", context.packageName)
        }
    }

    /**
     * Returns true when a bundled entry actually exists in `res/raw/`.
     * Non-bundled entries (downloads, `system_alarm`) always return true here.
     */
    fun isBundledAvailable(
        info: MuezzinDownloadInfo,
        muezzins: List<MuezzinDownloadInfo>,
        rawResLookup: (String) -> Int
    ): Boolean {
        if (!isBundledEntry(info)) return true
        return resolveBundledRawResId(info.id, muezzins, rawResLookup) != 0
    }

    fun isBundledAvailable(context: Context, info: MuezzinDownloadInfo): Boolean {
        if (!isBundledEntry(info)) return true
        return resolveBundledRawResId(context, info.id) != 0
    }

    /**
     * Returns bundled entries whose raw resource exists on disk, ordered so entries matching
     * [prayerKey]'s specific scope (e.g., `FAJR_ONLY` for Fajr) appear before `ALL` entries.
     */
    fun getAvailableBundledMuezzins(
        muezzins: List<MuezzinDownloadInfo>,
        prayerKey: PrayerKey?,
        rawResLookup: (String) -> Int
    ): List<Pair<MuezzinDownloadInfo, Int>> {
        val scopeSpecific = mutableListOf<Pair<MuezzinDownloadInfo, Int>>()
        val general = mutableListOf<Pair<MuezzinDownloadInfo, Int>>()
        for (info in muezzins) {
            if (!isBundledEntry(info)) continue
            val resId = resolveBundledRawResId(info.id, muezzins, rawResLookup)
            if (resId == 0) continue
            if (prayerKey == PrayerKey.FAJR &&
                info.prayerScope.equals(MuezzinDownloadInfo.PRAYER_SCOPE_FAJR_ONLY, ignoreCase = true)
            ) {
                scopeSpecific.add(info to resId)
            } else if (info.supportsPrayer(prayerKey)) {
                general.add(info to resId)
            }
        }
        return scopeSpecific + general
    }

    fun getAvailableBundledMuezzins(
        context: Context,
        prayerKey: PrayerKey?
    ): List<Pair<MuezzinDownloadInfo, Int>> {
        val manifest = loadManifest(context)
        return getAvailableBundledMuezzins(manifest.muezzins, prayerKey) { resName ->
            context.resources.getIdentifier(resName, "raw", context.packageName)
        }
    }

    /**
     * Returns entries safe to show in the UI picker:
     * hides any `bundled == true` entry whose raw resource file is missing from `res/raw/`.
     */
    fun getVisibleMuezzins(
        muezzins: List<MuezzinDownloadInfo>,
        rawResLookup: (String) -> Int
    ): List<MuezzinDownloadInfo> = muezzins.filter { info ->
        if (isBundledEntry(info)) {
            resolveBundledRawResId(info.id, muezzins, rawResLookup) != 0
        } else {
            true
        }
    }

    fun getVisibleMuezzins(context: Context): List<MuezzinDownloadInfo> {
        val manifest = loadManifest(context)
        return getVisibleMuezzins(manifest.muezzins) { resName ->
            context.resources.getIdentifier(resName, "raw", context.packageName)
        }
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
            return if (isBuiltInDefaultId(fallbackId)) "" else "${fallbackId.replace(Regex("[^a-zA-Z0-9_-]"), "")}.mp3"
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
        val defaultId = root.optString("defaultMuezzinId", DEFAULT_MUEZZIN_ID).ifBlank { DEFAULT_MUEZZIN_ID }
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
                val rawResName = sanitizeRawResName(obj.optString("rawResName", ""))
                val bundled = obj.optBoolean("bundled", rawResName.isNotEmpty())
                val isDefault = obj.optBoolean("isDefault", bundled || id == defaultId)
                val fileName = sanitizeFileName(
                    obj.optString("fileName", if (isDefault || bundled) "" else "$id.mp3"),
                    id
                )
                val sizeBytes = obj.optLong("sizeBytes", 0L).coerceAtLeast(0L)
                val sha256 = obj.optString("sha256", "").trim().lowercase()
                val version = obj.optInt("version", 1).coerceAtLeast(1)
                val durationSeconds = obj.optInt("durationSeconds", 0).coerceAtLeast(0)
                val license = obj.optString("license", "").trim()
                val sourceNote = obj.optString("sourceNote", "").trim()
                val rawScope = obj.optString("prayerScope", MuezzinDownloadInfo.PRAYER_SCOPE_ALL)
                    .trim()
                    .uppercase()
                val prayerScope = if (rawScope == MuezzinDownloadInfo.PRAYER_SCOPE_FAJR_ONLY) {
                    MuezzinDownloadInfo.PRAYER_SCOPE_FAJR_ONLY
                } else {
                    MuezzinDownloadInfo.PRAYER_SCOPE_ALL
                }
                val fallbackArray = obj.optJSONArray("fallbackUrls")
                val fallbackUrls = buildList {
                    if (fallbackArray != null) {
                        for (j in 0 until fallbackArray.length()) {
                            val candidate = fallbackArray.optString(j, "").trim()
                            if (candidate.isNotEmpty() && isValidHttpsUrl(candidate)) {
                                add(candidate)
                            } else if (candidate.isNotEmpty()) {
                                Log.w(TAG, "AdhanManifestRepository: rejected non-HTTPS fallbackUrl for $id")
                            }
                        }
                    }
                }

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
                        sourceNote = sourceNote,
                        prayerScope = prayerScope,
                        fallbackUrls = fallbackUrls,
                        bundled = bundled,
                        rawResName = rawResName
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
        return manifest.muezzins.firstOrNull { it.id == manifest.defaultMuezzinId && isBundledAvailable(context, it) }
            ?: getAvailableBundledMuezzins(context, null).firstOrNull()?.first
            ?: manifest.muezzins.firstOrNull { it.id == LEGACY_SYSTEM_ALARM_ID }
            ?: manifest.muezzins.firstOrNull { it.isDefault }
            ?: NusukCatalog.muezzins.last()
    }
}

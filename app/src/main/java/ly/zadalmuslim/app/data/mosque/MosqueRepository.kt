package ly.zadalmuslim.app.data.mosque

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ly.zadalmuslim.app.util.AdhanAudioCache
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Local-first nearby mosques repository backed by Overpass API (OpenStreetMap, HTTPS, no API key).
 * - Displays cached results first when valid for `(rounded region, radiusMeters)`.
 * - Enforces a minimum request interval to prevent repeated rapid API calls.
 * - Falls back to stale cache with timestamp on network/API failure.
 * - Cleans expired cache files older than [MAX_CACHE_RETENTION_MS].
 * - Never touches AlarmManager / BootReceiver / QuranDatabase.
 */
class MosqueRepository(context: Context) : MosqueDataSource {
    private val appContext = context.applicationContext
    private val cacheDir: File by lazy {
        File(appContext.filesDir, CACHE_DIR_NAME).apply { mkdirs() }
    }

    @Volatile
    private var lastRemoteRequestMillis: Long = 0L

    @Volatile
    private var lastRemoteKey: String = ""

    @Volatile
    internal var httpClientOverride: OkHttpClient? = null

    @Volatile
    internal var networkCheckOverride: ((Context) -> Boolean)? = null

    @Volatile
    internal var clockMillis: () -> Long = { System.currentTimeMillis() }

    private val defaultClient: OkHttpClient by lazy {
        ly.zadalmuslim.app.network.NetworkModule.clientWithTimeouts(
            connectTimeoutSeconds = 12,
            readTimeoutSeconds = 20
        )
    }

    private fun client(): OkHttpClient = httpClientOverride ?: defaultClient

    private fun isOnline(): Boolean =
        networkCheckOverride?.invoke(appContext) ?: AdhanAudioCache.isNetworkConnected(appContext)

    fun cacheKeyFor(latitude: Double, longitude: Double, radiusMeters: Int): String {
        val latBucket = (latitude * 100.0).roundToInt()
        val lonBucket = (longitude * 100.0).roundToInt()
        val safeRadius = radiusMeters.coerceIn(500, 15_000)
        return "mosques_${latBucket}_${lonBucket}_r$safeRadius"
    }

    private fun cacheFileFor(key: String): File = File(cacheDir, "$key.json")

    fun loadCached(
        latitude: Double,
        longitude: Double,
        radiusMeters: Int
    ): MosqueSearchResult? {
        val key = cacheKeyFor(latitude, longitude, radiusMeters)
        val file = cacheFileFor(key)
        if (!file.exists() || file.length() == 0L) return null
        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val updatedAt = root.optLong("updatedAtMillis", 0L)
            val savedRadius = root.optInt("radiusMeters", radiusMeters)
            val arr = root.optJSONArray("mosques") ?: JSONArray()
            val list = mutableListOf<MosqueEntity>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val lat = obj.optDouble("latitude", Double.NaN)
                val lon = obj.optDouble("longitude", Double.NaN)
                if (lat.isNaN() || lon.isNaN()) continue
                list.add(
                    MosqueEntity(
                        id = obj.optString("id", ""),
                        name = obj.optString("name", "مسجد"),
                        address = obj.optString("address", ""),
                        latitude = lat,
                        longitude = lon,
                        distanceMeters = distanceMeters(latitude, longitude, lat, lon),
                        phone = obj.optString("phone", ""),
                        website = obj.optString("website", ""),
                        sourceName = obj.optString("sourceName", MosqueEntity.SOURCE_OSM_OVERPASS)
                    )
                )
            }
            list.sortBy { it.distanceMeters }
            MosqueSearchResult(
                status = if (list.isEmpty()) MosqueSearchStatus.EMPTY else MosqueSearchStatus.SUCCESS,
                mosques = list,
                radiusMeters = savedRadius,
                centerLatitude = latitude,
                centerLongitude = longitude,
                updatedAtMillis = updatedAt,
                sourceName = MosqueEntity.SOURCE_OSM_OVERPASS,
                isFromCache = true
            )
        }.getOrNull()
    }

    fun pruneExpiredCache() {
        val now = clockMillis()
        runCatching {
            cacheDir.listFiles()?.forEach { file ->
                if (file.isFile && now - file.lastModified() > MAX_CACHE_RETENTION_MS) {
                    file.delete()
                }
            }
        }
    }

    override suspend fun searchNearbyMosques(
        latitude: Double,
        longitude: Double,
        radiusMeters: Int,
        forceRefresh: Boolean
    ): MosqueSearchResult = withContext(Dispatchers.IO) {
        val safeRadius = radiusMeters.coerceIn(500, 15_000)
        val key = cacheKeyFor(latitude, longitude, safeRadius)
        val now = clockMillis()
        val cached = loadCached(latitude, longitude, safeRadius)
        val isCacheFresh = cached != null && cached.updatedAtMillis > 0L &&
            (now - cached.updatedAtMillis) in 0L..CACHE_TTL_MS

        // 1. Fresh cache hit (unless manual refresh requested after cooldown)
        if (cached != null && isCacheFresh && !forceRefresh) {
            return@withContext cached.copy(
                messageAr = "تم عرض نتائج محفوظة محليًا (${cached.mosques.size} مسجد)."
            )
        }

        // 2. Throttle duplicate rapid requests for same region/radius
        val isThrottled = key == lastRemoteKey &&
            lastRemoteRequestMillis > 0L &&
            (now - lastRemoteRequestMillis) in 0L until MIN_REQUEST_INTERVAL_MS
        if (isThrottled && cached != null) {
            return@withContext cached.copy(
                messageAr = "تم تحديث هذه المنطقة قبل قليل — يتم عرض النتائج المحفوظة."
            )
        }

        // 3. Offline check — return stale cache honestly when present
        if (!isOnline()) {
            return@withContext if (cached != null) {
                cached.copy(
                    status = MosqueSearchStatus.STALE_CACHE,
                    isFromCache = true,
                    messageAr = "لا يوجد اتصال بالإنترنت — تم عرض نتائج محفوظة قديمة."
                )
            } else {
                MosqueSearchResult(
                    status = MosqueSearchStatus.NO_INTERNET,
                    radiusMeters = safeRadius,
                    centerLatitude = latitude,
                    centerLongitude = longitude,
                    messageAr = "لا يوجد اتصال بالإنترنت ولا توجد نتائج محفوظة لهذه المنطقة."
                )
            }
        }

        lastRemoteKey = key
        lastRemoteRequestMillis = now

        val query = buildOverpassQuery(latitude, longitude, safeRadius)
        val request = Request.Builder()
            .url(OVERPASS_ENDPOINT_HTTPS)
            .header("User-Agent", ly.zadalmuslim.app.network.NetworkModule.DEFAULT_USER_AGENT)
            .post("data=$query".toRequestBody("application/x-www-form-urlencoded; charset=utf-8".toMediaType()))
            .build()

        var usedSource = MosqueEntity.SOURCE_OSM_OVERPASS
        val remoteResult = runCatching {
            client().newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code}")
                }
                val body = response.body?.string().orEmpty()
                parseOverpassResponse(body, latitude, longitude)
            }
        }.recoverCatching { overpassErr ->
            // Overpass public server frequently returns HTTP 502/429 under load; fall back to Nominatim bounded search
            val deltaDeg = (safeRadius / 111_000.0).coerceIn(0.01, 0.25)
            val west = String.format(Locale.US, "%.5f", longitude - deltaDeg)
            val east = String.format(Locale.US, "%.5f", longitude + deltaDeg)
            val north = String.format(Locale.US, "%.5f", latitude + deltaDeg)
            val south = String.format(Locale.US, "%.5f", latitude - deltaDeg)
            val nomUrl = "https://nominatim.openstreetmap.org/search?format=jsonv2&accept-language=ar" +
                "&q=%D9%85%D8%B3%D8%AC%D8%AF&bounded=1&viewbox=$west,$north,$east,$south&limit=30"
            val nomReq = Request.Builder()
                .url(nomUrl)
                .header("User-Agent", ly.zadalmuslim.app.network.NetworkModule.DEFAULT_USER_AGENT)
                .get()
                .build()
            runCatching {
                client().newCall(nomReq).execute().use { nomResp ->
                    if (!nomResp.isSuccessful) throw IOException("Nominatim HTTP ${nomResp.code}")
                    val nomBody = nomResp.body?.string().orEmpty()
                    val parsed = parseNominatimMosques(nomBody, latitude, longitude, safeRadius)
                    usedSource = "OpenStreetMap (Nominatim)"
                    parsed
                }
            }.getOrElse {
                throw overpassErr
            }
        }

        remoteResult.fold(
            onSuccess = { mosques ->
                val result = MosqueSearchResult(
                    status = if (mosques.isEmpty()) MosqueSearchStatus.EMPTY else MosqueSearchStatus.SUCCESS,
                    mosques = mosques,
                    radiusMeters = safeRadius,
                    centerLatitude = latitude,
                    centerLongitude = longitude,
                    updatedAtMillis = clockMillis(),
                    sourceName = usedSource,
                    isFromCache = false,
                    messageAr = if (mosques.isEmpty()) {
                        "لم يتم العثور على مساجد ضمن نطاق ${safeRadius / 1000.0} كم."
                    } else {
                        "تم العثور على ${mosques.size} مسجد عبر $usedSource."
                    }
                )
                saveCache(key, result)
                pruneExpiredCache()
                result
            },
            onFailure = { err ->
                val reason = err.message?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                if (cached != null) {
                    cached.copy(
                        status = MosqueSearchStatus.STALE_CACHE,
                        isFromCache = true,
                        messageAr = "تعذّر التحديث من المصدر حاليًا$reason — تم عرض نتائج محفوظة قديمة."
                    )
                } else {
                    MosqueSearchResult(
                        status = MosqueSearchStatus.ERROR,
                        radiusMeters = safeRadius,
                        centerLatitude = latitude,
                        centerLongitude = longitude,
                        messageAr = "تعذّر البحث عن المساجد القريبة حاليًا$reason — يمكنك فتحها مباشرة في خرائط Google."
                    )
                }
            }
        )
    }

    internal fun parseNominatimMosques(
        rawJson: String,
        originLat: Double,
        originLon: Double,
        maxRadiusMeters: Int
    ): List<MosqueEntity> {
        val arr = JSONArray(rawJson)
        val results = mutableListOf<MosqueEntity>()
        val seenKeys = mutableSetOf<String>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val lat = obj.optString("lat").toDoubleOrNull() ?: continue
            val lon = obj.optString("lon").toDoubleOrNull() ?: continue
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) continue
            val dist = distanceMeters(originLat, originLon, lat, lon)
            if (dist > maxRadiusMeters * 1.25) continue
            val name = obj.optString("name").trim().ifBlank { "مسجد" }
            val address = obj.optString("display_name").trim()
                .split("،", ",")
                .drop(1)
                .take(2)
                .joinToString("، ") { it.trim() }
            val dedupKey = "${name.lowercase()}_${(lat * 10000).roundToInt()}_${(lon * 10000).roundToInt()}"
            if (!seenKeys.add(dedupKey)) continue
            val id = "nom_${obj.optLong("place_id", i.toLong())}"
            results.add(
                MosqueEntity(
                    id = id,
                    name = name,
                    address = address,
                    latitude = lat,
                    longitude = lon,
                    distanceMeters = dist,
                    sourceName = "OpenStreetMap (Nominatim)"
                )
            )
        }
        return results.sortedBy { it.distanceMeters }
    }

    private fun buildOverpassQuery(lat: Double, lon: Double, radiusMeters: Int): String {
        val latStr = String.format(Locale.US, "%.5f", lat)
        val lonStr = String.format(Locale.US, "%.5f", lon)
        return "[out:json][timeout:15];(" +
            "node[\"amenity\"=\"place_of_worship\"][\"religion\"=\"muslim\"](around:$radiusMeters,$latStr,$lonStr);" +
            "way[\"amenity\"=\"place_of_worship\"][\"religion\"=\"muslim\"](around:$radiusMeters,$latStr,$lonStr);" +
            ");out center 60;"
    }

    internal fun parseOverpassResponse(
        rawJson: String,
        originLat: Double,
        originLon: Double
    ): List<MosqueEntity> {
        val root = JSONObject(rawJson)
        val elements = root.optJSONArray("elements") ?: return emptyList()
        val results = mutableListOf<MosqueEntity>()
        val seenKeys = mutableSetOf<String>()

        for (i in 0 until elements.length()) {
            val el = elements.optJSONObject(i) ?: continue
            val center = el.optJSONObject("center")
            val lat = if (el.has("lat")) el.optDouble("lat", Double.NaN)
            else center?.optDouble("lat", Double.NaN) ?: Double.NaN
            val lon = if (el.has("lon")) el.optDouble("lon", Double.NaN)
            else center?.optDouble("lon", Double.NaN) ?: Double.NaN
            if (lat.isNaN() || lon.isNaN() || lat !in -90.0..90.0 || lon !in -180.0..180.0) continue

            val tags = el.optJSONObject("tags")
            val name = tags?.optString("name:ar").takeIf { !it.isNullOrBlank() }
                ?: tags?.optString("name").takeIf { !it.isNullOrBlank() }
                ?: "مسجد"
            val street = tags?.optString("addr:street").orEmpty().trim()
            val city = tags?.optString("addr:city").orEmpty().trim()
            val suburb = tags?.optString("addr:suburb").orEmpty().trim()
            val address = listOf(street, suburb, city).filter { it.isNotBlank() }.joinToString("، ")
            val phone = tags?.optString("phone").orEmpty().trim()
                .ifBlank { tags?.optString("contact:phone").orEmpty().trim() }
            val website = tags?.optString("website").orEmpty().trim()
                .ifBlank { tags?.optString("contact:website").orEmpty().trim() }
                .takeIf { it.startsWith("https://", ignoreCase = true) }
                .orEmpty()

            val dedupKey = "${name.lowercase()}_${(lat * 10000).roundToInt()}_${(lon * 10000).roundToInt()}"
            if (!seenKeys.add(dedupKey)) continue

            val id = "${el.optString("type", "node")}_${el.optLong("id", i.toLong())}"
            results.add(
                MosqueEntity(
                    id = id,
                    name = name,
                    address = address,
                    latitude = lat,
                    longitude = lon,
                    distanceMeters = distanceMeters(originLat, originLon, lat, lon),
                    phone = phone,
                    website = website,
                    sourceName = MosqueEntity.SOURCE_OSM_OVERPASS
                )
            )
        }
        return results.sortedBy { it.distanceMeters }
    }

    private fun saveCache(key: String, result: MosqueSearchResult) {
        runCatching {
            val arr = JSONArray()
            result.mosques.forEach { m ->
                arr.put(
                    JSONObject().apply {
                        put("id", m.id)
                        put("name", m.name)
                        put("address", m.address)
                        put("latitude", m.latitude)
                        put("longitude", m.longitude)
                        put("phone", m.phone)
                        put("website", m.website)
                        put("sourceName", m.sourceName)
                    }
                )
            }
            val root = JSONObject().apply {
                put("updatedAtMillis", result.updatedAtMillis)
                put("radiusMeters", result.radiusMeters)
                put("sourceName", result.sourceName)
                put("mosques", arr)
            }
            val target = cacheFileFor(key)
            val tmp = File(cacheDir, "$key.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                target.writeText(root.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    fun clearAllCache() {
        runCatching {
            cacheDir.listFiles()?.forEach { it.delete() }
            lastRemoteRequestMillis = 0L
            lastRemoteKey = ""
        }
    }

    companion object {
        const val OVERPASS_ENDPOINT_HTTPS = "https://overpass-api.de/api/interpreter"
        const val CACHE_DIR_NAME = "mosques_cache"
        const val CACHE_TTL_MS = 6L * 60L * 60L * 1000L // 6 hours
        const val MAX_CACHE_RETENTION_MS = 7L * 24L * 60L * 60L * 1000L // 7 days
        const val MIN_REQUEST_INTERVAL_MS = 15_000L // 15s debounce/throttle

        fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val earthRadiusM = 6_371_000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
            val c = 2 * atan2(sqrt(a), sqrt(1 - a))
            return earthRadiusM * c
        }
    }
}

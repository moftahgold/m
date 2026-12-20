package ly.zadalmuslim.app.network

import ly.zadalmuslim.app.model.HijriDateInfo
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.model.PageAyahAudioItem
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.model.SurahIndexItem
import ly.zadalmuslim.app.util.OfflinePrayerCalculator
import com.squareup.moshi.JsonClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.io.IOException
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import retrofit2.HttpException

@JsonClass(generateAdapter = true)
data class AladhanResponse(
    val code: Int = 0,
    val data: AladhanData? = null
)

@JsonClass(generateAdapter = true)
data class AladhanMeta(
    val timezone: String = ""
)

@JsonClass(generateAdapter = true)
data class AladhanData(
    val timings: Map<String, String> = emptyMap(),
    val date: AladhanDate? = null,
    val meta: AladhanMeta? = null
)

@JsonClass(generateAdapter = true)
data class AladhanDate(
    val readable: String = "",
    val hijri: AladhanHijri? = null
)

@JsonClass(generateAdapter = true)
data class AladhanHijri(
    val day: String = "",
    val year: String = "",
    val month: AladhanHijriMonth? = null,
    val weekday: AladhanWeekday? = null
)

@JsonClass(generateAdapter = true)
data class AladhanHijriMonth(
    val number: Int = 0,
    val ar: String = ""
)

@JsonClass(generateAdapter = true)
data class AladhanWeekday(
    val ar: String = ""
)

@JsonClass(generateAdapter = true)
data class QuranSurahsResponse(
    val code: Int = 0,
    val data: List<QuranSurahDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class QuranSurahDto(
    val number: Int = 1,
    val name: String = "",
    val revelationType: String = "Meccan",
    val numberOfAyahs: Int = 0
)

@JsonClass(generateAdapter = true)
data class QuranPageResponse(
    val code: Int = 0,
    val data: QuranPageData? = null
)

@JsonClass(generateAdapter = true)
data class QuranPageData(
    val number: Int = 1,
    val ayahs: List<QuranAyahDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class QuranAyahDto(
    val number: Int = 1,
    val text: String = "",
    val numberInSurah: Int = 1,
    val surah: QuranAyahSurahDto? = null
)

@JsonClass(generateAdapter = true)
data class QuranAyahSurahDto(
    val number: Int = 1,
    val name: String = ""
)

interface AladhanApiService {
    @GET("timings/{date}")
    suspend fun getTimings(
        @Path("date") dateDdMmYyyy: String,
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("method") method: Int,
        @Query("school") school: Int = 0,
        @Query("latitudeAdjustmentMethod") latitudeAdjustmentMethod: Int = 3
    ): AladhanResponse
}

interface AlQuranApiService {
    @GET("surah")
    suspend fun getSurahs(): QuranSurahsResponse

    @GET("page/{page}/quran-uthmani")
    suspend fun getPageAyahs(
        @Path("page") page: Int
    ): QuranPageResponse
}

data class PrayerFetchResult(
    val timings: Map<PrayerKey, String>,
    val hijriDate: HijriDateInfo,
    val rawHijriDate: HijriDateInfo,
    val gregorianDate: String,
    val resolvedTimeZoneId: String = ""
)

data class GlobalPlaceResult(
    val nameAr: String,
    val subtitleAr: String,
    val latitude: Double,
    val longitude: Double
)

object IslamicRepository {
    @Volatile
    internal var httpClientOverride: OkHttpClient? = null

    @Volatile
    internal var clockMillis: () -> Long = { System.currentTimeMillis() }

    private const val PLACES_CACHE_TTL_MS = 15L * 60L * 1000L // 15 minutes
    private const val PLACES_MIN_INTERVAL_MS = 1_100L // Nominatim policy: max ~1 req/sec
    private const val PLACES_CACHE_MAX_ENTRIES = 40

    private data class CachedPlaceSearch(
        val timestampMillis: Long,
        val results: List<GlobalPlaceResult>
    )

    private val placesCache = java.util.concurrent.ConcurrentHashMap<String, CachedPlaceSearch>()
    @Volatile
    private var lastPlacesRequestMillis: Long = 0L

    internal fun resetPlacesCacheForTests() {
        placesCache.clear()
        lastPlacesRequestMillis = 0L
        httpClientOverride = null
        clockMillis = { System.currentTimeMillis() }
    }

    private val defaultOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val okHttpClient: OkHttpClient
        get() = httpClientOverride ?: defaultOkHttpClient

    private val aladhanApi: AladhanApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.aladhan.com/v1/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create())
            .build()
            .create(AladhanApiService::class.java)
    }

    private val alQuranApi: AlQuranApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.alquran.cloud/v1/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create())
            .build()
            .create(AlQuranApiService::class.java)
    }

    private val hhMmRegex = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")

    suspend fun fetchPrayerTimes(
        latitude: Double,
        longitude: Double,
        methodId: Int,
        asrSchool: Int = 0,
        hijriOffsetDays: Int = 0,
        timeZone: TimeZone = TimeZone.getDefault(),
        nowMillis: Long = System.currentTimeMillis()
    ): PrayerFetchResult {
        require(!latitude.isNaN() && latitude in -90.0..90.0) { "إحداثيات خط العرض غير صالحة" }
        require(!longitude.isNaN() && longitude in -180.0..180.0) { "إحداثيات خط الطول غير صالحة" }

        val dateStr = SimpleDateFormat("dd-MM-yyyy", Locale.US).apply {
            this.timeZone = timeZone
        }.format(Date(nowMillis))

        var lastError: Throwable? = null
        var response: AladhanResponse? = null
        for (attempt in 0..1) {
            try {
                response = aladhanApi.getTimings(
                    dateDdMmYyyy = dateStr,
                    latitude = latitude,
                    longitude = longitude,
                    method = methodId,
                    school = asrSchool.coerceIn(0, 1),
                    latitudeAdjustmentMethod = 3
                )
                break
            } catch (e: HttpException) {
                lastError = e
                val shouldRetry = e.code() in 500..599 && attempt == 0
                if (!shouldRetry) throw IllegalStateException("خطأ من خادم المواقيت (${e.code()})", e)
                delay(400L)
            } catch (e: IOException) {
                lastError = e
                if (attempt == 0) delay(400L) else throw e
            }
        }
        val safeResponse = response ?: throw (lastError ?: IllegalStateException("تعذر الاتصال بخادم المواقيت"))
        if (safeResponse.code != 200) {
            throw IllegalStateException("استجابة غير صالحة من خادم المواقيت (${safeResponse.code})")
        }
        val data = safeResponse.data ?: throw IllegalStateException("تعذر قراءة مواقيت الصلاة")

        val mapped = mutableMapOf<PrayerKey, String>()
        PrayerKey.entries.forEach { key ->
            val raw = data.timings[key.apiKey]?.substringBefore(" ")?.trim()
            if (!raw.isNullOrBlank() && hhMmRegex.matches(raw)) {
                mapped[key] = raw
            }
        }
        if (mapped.size < 5 || PrayerKey.entries.filter { it.hasAdhan }.any { it !in mapped }) {
            throw IllegalStateException("بيانات مواقيت الصلاة ناقصة أو غير صالحة")
        }

        val apiTzId = data.meta?.timezone?.trim().orEmpty()
        val effectiveTz = if (apiTzId.isNotBlank() && TimeZone.getAvailableIDs().contains(apiTzId)) {
            TimeZone.getTimeZone(apiTzId)
        } else {
            timeZone
        }
        val rawHijri = HijriDateInfo(
            day = data.date?.hijri?.day.orEmpty(),
            monthAr = data.date?.hijri?.month?.ar.orEmpty(),
            year = data.date?.hijri?.year.orEmpty(),
            weekdayAr = data.date?.hijri?.weekday?.ar.orEmpty(),
            monthNumber = data.date?.hijri?.month?.number ?: 0
        )
        val adjustedHijri = OfflinePrayerCalculator.adjustHijriDate(
            raw = rawHijri,
            hijriOffsetDays = hijriOffsetDays,
            fallbackNowMillis = nowMillis,
            timeZone = effectiveTz
        )
        val gregorian = SimpleDateFormat("EEEE d MMMM yyyy", Locale("ar")).apply {
            this.timeZone = effectiveTz
        }.format(Date(nowMillis))
        return PrayerFetchResult(
            timings = mapped,
            hijriDate = adjustedHijri,
            rawHijriDate = rawHijri,
            gregorianDate = gregorian,
            resolvedTimeZoneId = effectiveTz.id
        )
    }

    suspend fun fetchSurahs(): List<SurahIndexItem> {
        return runCatching {
            val response = alQuranApi.getSurahs()
            if (response.data.size == 114) {
                response.data.map { dto ->
                    val startPage = NusukCatalog.surahStartPages.getOrElse(dto.number - 1) { 1 }
                    SurahIndexItem(
                        number = dto.number,
                        nameAr = dto.name,
                        revelationTypeAr = if (dto.revelationType.equals("Meccan", true)) "مكية" else "مدنية",
                        ayahsCount = dto.numberOfAyahs,
                        startPage = startPage
                    )
                }
            } else {
                NusukCatalog.defaultSurahList
            }
        }.getOrElse { NusukCatalog.defaultSurahList }
    }

    suspend fun fetchPageAyahs(page: Int): List<PageAyahAudioItem> {
        val response = alQuranApi.getPageAyahs(page.coerceIn(1, 604))
        val ayahs = response.data?.ayahs.orEmpty()
        return ayahs.map { dto ->
            PageAyahAudioItem(
                globalNumber = dto.number,
                numberInSurah = dto.numberInSurah,
                surahNameAr = dto.surah?.name.orEmpty(),
                text = dto.text
            )
        }
    }

    fun parseCoordinates(raw: String): Pair<Double, Double>? {
        val normalized = raw.trim()
            .replace('،', ',')
            .replace(';', ',')
        val parts = normalized.split(Regex("[,\\s]+")).filter { it.isNotBlank() }
        if (parts.size != 2) return null
        val lat = parts[0].toDoubleOrNull() ?: return null
        val lon = parts[1].toDoubleOrNull() ?: return null
        if (lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) return null
        return lat to lon
    }

    suspend fun searchPlacesOnline(query: String): List<GlobalPlaceResult> =
        searchPlacesOnlineResult(query).getOrDefault(emptyList())

    suspend fun searchPlacesOnlineResult(query: String): Result<List<GlobalPlaceResult>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext Result.success(emptyList())
        val cacheKey = trimmed.lowercase(Locale.ROOT)
        val now = clockMillis()
        val cached = placesCache[cacheKey]
        if (cached != null && (now - cached.timestampMillis) in 0L..PLACES_CACHE_TTL_MS) {
            return@withContext Result.success(cached.results)
        }
        if (lastPlacesRequestMillis > 0L && (now - lastPlacesRequestMillis) in 0L until PLACES_MIN_INTERVAL_MS) {
            return@withContext cached?.let { Result.success(it.results) }
                ?: Result.failure(IllegalStateException("يرجى الانتظار لحظة قبل إرسال بحث جديد"))
        }
        lastPlacesRequestMillis = now

        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val url = "https://nominatim.openstreetmap.org/search?format=jsonv2&accept-language=ar&addressdetails=1&limit=8&q=$encoded"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "ZadAlMuslimAndroid/1.0.1 (+https://ly.zadalmuslim.app)")
            .build()

        runCatching {
            okHttpClient.newCall(request).execute().use { response ->
                when (response.code) {
                    in 200..299 -> Unit
                    429 -> throw IllegalStateException("تم تجاوز حد البحث المؤقت — حاول بعد لحظات")
                    in 400..499 -> throw IllegalStateException("تعذر تنفيذ البحث (${response.code})")
                    in 500..599 -> throw IllegalStateException("خدمة البحث غير متاحة حالياً (${response.code})")
                    else -> throw IllegalStateException("استجابة غير متوقعة من خدمة البحث (${response.code})")
                }
                val body = response.body?.string() ?: return@use emptyList()
                val array = JSONArray(body)
                val results = mutableListOf<GlobalPlaceResult>()
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val lat = obj.optString("lat").toDoubleOrNull() ?: continue
                    val lon = obj.optString("lon").toDoubleOrNull() ?: continue
                    if (lat !in -90.0..90.0 || lon !in -180.0..180.0) continue
                    val displayName = obj.optString("display_name").trim()
                    val address = obj.optJSONObject("address")
                    val shortName = obj.optString("name").trim().ifBlank {
                        address?.optString("city")?.takeIf { it.isNotBlank() }
                            ?: address?.optString("town")?.takeIf { it.isNotBlank() }
                            ?: address?.optString("village")?.takeIf { it.isNotBlank() }
                            ?: displayName.substringBefore(",").trim()
                    }
                    val country = address?.optString("country").orEmpty().trim()
                    val state = address?.optString("state").orEmpty().trim()
                    val subtitle = listOf(state, country)
                        .filter { it.isNotBlank() && it != shortName }
                        .distinct()
                        .joinToString(" • ")
                        .ifBlank { displayName }
                    if (shortName.isNotBlank()) {
                        results.add(
                            GlobalPlaceResult(
                                nameAr = shortName,
                                subtitleAr = subtitle,
                                latitude = lat,
                                longitude = lon
                            )
                        )
                    }
                }
                if (placesCache.size >= PLACES_CACHE_MAX_ENTRIES) {
                    val oldestKey = placesCache.entries.minByOrNull { it.value.timestampMillis }?.key
                    if (oldestKey != null) placesCache.remove(oldestKey)
                }
                placesCache[cacheKey] = CachedPlaceSearch(timestampMillis = clockMillis(), results = results)
                results
            }
        }
    }
}

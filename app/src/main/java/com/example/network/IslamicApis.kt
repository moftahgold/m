package com.example.network

import com.example.model.HijriDateInfo
import com.example.model.NusukCatalog
import com.example.model.PageAyahAudioItem
import com.example.model.PrayerKey
import com.example.model.SurahIndexItem
import com.example.util.OfflinePrayerCalculator
import com.squareup.moshi.JsonClass
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class AladhanResponse(
    val code: Int = 0,
    val data: AladhanData? = null
)

@JsonClass(generateAdapter = true)
data class AladhanData(
    val timings: Map<String, String> = emptyMap(),
    val date: AladhanDate? = null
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
    val gregorianDate: String
)

object IslamicRepository {
    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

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

    suspend fun fetchPrayerTimes(
        latitude: Double,
        longitude: Double,
        methodId: Int,
        asrSchool: Int = 0,
        hijriOffsetDays: Int = 0
    ): PrayerFetchResult {
        val dateStr = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())
        val response = aladhanApi.getTimings(
            dateDdMmYyyy = dateStr,
            latitude = latitude,
            longitude = longitude,
            method = methodId,
            school = asrSchool.coerceIn(0, 1),
            latitudeAdjustmentMethod = 3
        )
        val data = response.data ?: throw IllegalStateException("تعذر قراءة مواقيت الصلاة")

        val mapped = mutableMapOf<PrayerKey, String>()
        PrayerKey.entries.forEach { key ->
            val raw = data.timings[key.apiKey]?.substringBefore(" ")?.trim()
            if (!raw.isNullOrBlank()) {
                mapped[key] = raw
            }
        }
        val rawHijri = HijriDateInfo(
            day = data.date?.hijri?.day.orEmpty(),
            monthAr = data.date?.hijri?.month?.ar.orEmpty(),
            year = data.date?.hijri?.year.orEmpty(),
            weekdayAr = data.date?.hijri?.weekday?.ar.orEmpty(),
            monthNumber = data.date?.hijri?.month?.number ?: 0
        )
        val adjustedHijri = OfflinePrayerCalculator.adjustHijriDate(rawHijri, hijriOffsetDays)
        val gregorian = SimpleDateFormat("EEEE d MMMM yyyy", Locale("ar")).format(Date())
        return PrayerFetchResult(
            timings = mapped,
            hijriDate = adjustedHijri,
            rawHijriDate = rawHijri,
            gregorianDate = gregorian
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
}

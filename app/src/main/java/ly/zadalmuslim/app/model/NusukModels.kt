package ly.zadalmuslim.app.model

import androidx.annotation.StringRes
import ly.zadalmuslim.app.R

enum class NusukTab(val labelAr: String, @StringRes val labelResId: Int) {
    PRAYER("الصلاة", R.string.nav_prayer),
    MUSHAF("المصحف", R.string.nav_mushaf),
    QIBLA("القبلة", R.string.nav_qibla),
    ADHKAR("الأذكار", R.string.nav_adhkar),
    SETTINGS("الإعدادات", R.string.nav_settings)
}

enum class PrayerKey(
    val apiKey: String,
    val nameAr: String,
    val hasAdhan: Boolean,
    @StringRes val labelResId: Int
) {
    FAJR("Fajr", "الفجر", true, R.string.prayer_fajr),
    SUNRISE("Sunrise", "الشروق", false, R.string.prayer_sunrise),
    DHUHR("Dhuhr", "الظهر", true, R.string.prayer_dhuhr),
    ASR("Asr", "العصر", true, R.string.prayer_asr),
    MAGHRIB("Maghrib", "المغرب", true, R.string.prayer_maghrib),
    ISHA("Isha", "العشاء", true, R.string.prayer_isha)
}

data class PrayerUiItem(
    val key: PrayerKey,
    val time24: String,
    val displayTime: String,
    val remainingText: String,
    val isNext: Boolean,
    val isPassed: Boolean
)

data class HijriDateInfo(
    val day: String = "",
    val monthAr: String = "",
    val year: String = "",
    val weekdayAr: String = "",
    val monthNumber: Int = 0
) {
    val formatted: String
        get() = listOf(weekdayAr, day, monthAr, if (year.isNotBlank()) "$year هـ" else "")
            .filter { it.isNotBlank() }
            .joinToString(" ")
}

data class CityPreset(
    val id: String,
    val nameAr: String,
    val countryAr: String,
    val latitude: Double,
    val longitude: Double,
    val methodId: Int,
    val timeZoneId: String = ""
)

data class CalculationMethodOption(
    val id: Int,
    val nameAr: String
)

data class MuezzinOption(
    val id: String,
    val nameAr: String,
    val originAr: String,
    val audioUrl: String?,
    val name: String = id,
    val fileName: String = if (id in BUILT_IN_IDS) "" else "$id.mp3",
    val sizeBytes: Long = 0L,
    val sha256: String = "",
    val version: Int = 1,
    val durationSeconds: Int = 0,
    val isDefault: Boolean = (id in BUILT_IN_IDS),
    val license: String = "",
    val licenseUrl: String = "",
    val sourceNote: String = "",
    val prayerScope: String = PRAYER_SCOPE_ALL,
    val fallbackUrls: List<String> = emptyList(),
    val bundled: Boolean = false,
    val rawResName: String = ""
) {
    /**
     * True when this entry represents a bundled raw resource (`res/raw/<rawResName>`)
     * or a legacy bundled identifier rather than an optional download or `system_alarm`.
     */
    val isBundled: Boolean
        get() = bundled || rawResName.isNotBlank() || id in BUNDLED_RAW_IDS

    fun supportsPrayer(prayerKey: PrayerKey?): Boolean {
        if (prayerKey == null) return true
        return when (prayerScope.uppercase()) {
            PRAYER_SCOPE_FAJR_ONLY -> prayerKey == PrayerKey.FAJR
            else -> true
        }
    }

    companion object {
        const val PRAYER_SCOPE_ALL = "ALL"
        const val PRAYER_SCOPE_FAJR_ONLY = "FAJR_ONLY"
        val BUNDLED_RAW_IDS = setOf(
            "bundled_regular",
            "bundled_fajr",
            "bundled_makkah",
            "bundled_madinah",
            "bundled_alaqsa",
            "adhan_default"
        )
        val BUILT_IN_IDS = BUNDLED_RAW_IDS + setOf("system_alarm")
    }
}

typealias MuezzinDownloadInfo = MuezzinOption

data class QariOption(
    val id: String,
    val nameAr: String,
    val styleAr: String
)

enum class MushafEdition(val id: String, val labelAr: String) {
    MADANI_ADAPTIVE("madani_adaptive", "مصحف المدينة المنورة (حفص)"),
    MADANI_TAJWEED("madani_tajweed", "مصحف التجويد الملون (حفص)"),
    QURAN_CLASSIC("quran_classic", "المصحف المطبوع الكلاسيكي (حفص)");

    fun pageImageUrls(page: Int, isDark: Boolean): List<String> =
        MushafImageSources.urlsFor(this, page, isDark)

    companion object {
        fun fromId(id: String): MushafEdition =
            entries.firstOrNull { it.id == id } ?: MADANI_ADAPTIVE
    }
}

enum class AppThemePreset(
    val id: String,
    val labelAr: String,
    val primaryHex: Long,
    val secondaryHex: Long,
    val accentHex: Long,
    val darkPrimaryHex: Long
) {
    EMERALD("emerald", "زمرد الحرمين", 0xFF065F46, 0xFFD97706, 0xFF10B981, 0xFF34D399),
    ANDALUS_BLUE("andalus", "أزرق أندلسي", 0xFF1E3A8A, 0xFF0284C7, 0xFF38BDF8, 0xFF60A5FA),
    ABBASID_GOLD("abbasid", "ذهبي عباسي", 0xFF78350F, 0xFFD97706, 0xFFF59E0B, 0xFFFBBF24),
    DAMASCUS_VIOLET("damascus", "ليلي دمشقي", 0xFF5B21B6, 0xFF9333EA, 0xFFC084FC, 0xFFA78BFA),
    MEDINA_TEAL("medina", "تيل المدينة", 0xFF0F766E, 0xFF0D9488, 0xFF2DD4BF, 0xFF5EEAD4);

    companion object {
        fun fromId(id: String): AppThemePreset =
            entries.firstOrNull { it.id == id } ?: EMERALD
    }
}

enum class IslamicPatternStyle(val id: String, val labelAr: String) {
    EIGHT_POINT_STAR("star8", "النجمة الثمانية"),
    ARABESQUE("arabesque", "أرابيسك هندسي"),
    ZELLIGE("zellige", "الزليج المغربي"),
    NONE("none", "بدون زخرفة");

    companion object {
        fun fromId(id: String): IslamicPatternStyle =
            entries.firstOrNull { it.id == id } ?: EIGHT_POINT_STAR
    }
}

data class SurahIndexItem(
    val number: Int,
    val nameAr: String,
    val revelationTypeAr: String,
    val ayahsCount: Int,
    val startPage: Int
)

data class JuzIndexItem(
    val number: Int,
    val titleAr: String,
    val startPage: Int
)

data class PageAyahAudioItem(
    val globalNumber: Int,
    val numberInSurah: Int,
    val surahNameAr: String,
    val text: String
)

enum class AdhkarCategory(val id: String, val labelAr: String) {
    MORNING("morning", "أذكار الصباح"),
    EVENING("evening", "أذكار المساء"),
    AFTER_PRAYER("after_prayer", "بعد الصلاة"),
    SLEEP("sleep", "أذكار النوم"),
    DUAS("duas", "أدعية مأثورة"),
    TASBIH("tasbih", "السبحة الإلكترونية")
}

data class AdhkarItem(
    val id: String,
    val category: AdhkarCategory,
    val title: String,
    val text: String,
    val repeatCount: Int,
    val reference: String
)

data class PermissionAuditState(
    val notificationsGranted: Boolean = false,
    val locationGranted: Boolean = false,
    val overlayGranted: Boolean = false,
    val exactAlarmGranted: Boolean = false,
    val fullScreenIntentGranted: Boolean = false,
    val batteryOptimizationExempt: Boolean = false
) {
    val allGranted: Boolean
        get() = notificationsGranted && locationGranted && overlayGranted &&
            exactAlarmGranted && fullScreenIntentGranted

    val criticalAlarmsReady: Boolean
        get() = notificationsGranted && exactAlarmGranted

    val fullBackgroundReady: Boolean
        get() = notificationsGranted && exactAlarmGranted &&
            fullScreenIntentGranted && batteryOptimizationExempt
}

object NusukCatalog {
    val cities = listOf(
        CityPreset("tripoli", "طرابلس", "ليبيا", 32.8872, 13.1913, 5, "Africa/Tripoli"),
        CityPreset("benghazi", "بنغازي", "ليبيا", 32.1194, 20.0868, 5, "Africa/Tripoli"),
        CityPreset("misrata", "مصراتة", "ليبيا", 32.3754, 15.0925, 5, "Africa/Tripoli"),
        CityPreset("makkah", "مكة المكرمة", "السعودية", 21.4225, 39.8262, 4, "Asia/Riyadh"),
        CityPreset("madinah", "المدينة المنورة", "السعودية", 24.4672, 39.6111, 4, "Asia/Riyadh"),
        CityPreset("riyadh", "الرياض", "السعودية", 24.7136, 46.6753, 4, "Asia/Riyadh"),
        CityPreset("cairo", "القاهرة", "مصر", 30.0444, 31.2357, 5, "Africa/Cairo"),
        CityPreset("dubai", "دبي", "الإمارات", 25.2048, 55.2708, 8, "Asia/Dubai"),
        CityPreset("doha", "الدوحة", "قطر", 25.2854, 51.5310, 10, "Asia/Qatar"),
        CityPreset("kuwait", "الكويت", "الكويت", 29.3759, 47.9774, 9, "Asia/Kuwait"),
        CityPreset("amman", "عمّان", "الأردن", 31.9454, 35.9284, 23, "Asia/Amman"),
        CityPreset("tunis", "تونس", "تونس", 36.8065, 10.1815, 18, "Africa/Tunis"),
        CityPreset("algiers", "الجزائر", "الجزائر", 36.7538, 3.0588, 19, "Africa/Algiers"),
        CityPreset("rabat", "الرباط", "المغرب", 34.0209, -6.8416, 21, "Africa/Casablanca"),
        CityPreset("istanbul", "إسطنبول", "تركيا", 41.0082, 28.9784, 13, "Europe/Istanbul"),
        CityPreset("london", "لندن", "المملكة المتحدة", 51.5072, -0.1276, 15, "Europe/London")
    )

    val calculationMethods = listOf(
        CalculationMethodOption(5, "الهيئة المصرية العامة للمساحة"),
        CalculationMethodOption(4, "جامعة أم القرى - مكة المكرمة"),
        CalculationMethodOption(3, "رابطة العالم الإسلامي"),
        CalculationMethodOption(8, "منطقة الخليج"),
        CalculationMethodOption(10, "دولة قطر"),
        CalculationMethodOption(9, "دولة الكويت"),
        CalculationMethodOption(18, "الجمهورية التونسية"),
        CalculationMethodOption(19, "وزارة الشؤون الدينية الجزائرية"),
        CalculationMethodOption(21, "المملكة المغربية"),
        CalculationMethodOption(13, "رئاسة الشؤون الدينية التركية"),
        CalculationMethodOption(2, "الجمعية الإسلامية لأمريكا الشمالية (ISNA)")
    )

    val muezzins = listOf(
        MuezzinOption(
            id = "bundled_regular",
            nameAr = "الأذان المدمج (عادي)",
            originAr = "محلي — CC0",
            audioUrl = null,
            name = "Bundled Regular Adhan",
            fileName = "",
            isDefault = true,
            bundled = true,
            rawResName = "adhan_regular",
            license = "CC0 1.0 Universal (Wikimedia Commons)",
            licenseUrl = "https://creativecommons.org/publicdomain/zero/1.0/",
            sourceNote = "تلاوة عاقب عزيز (عمل أصلي مكرّس للملكية العامة CC0)"
        ),
        MuezzinOption(
            id = "bundled_fajr",
            nameAr = "الأذان المدمج (الفجر)",
            originAr = "محلي — الدوحة",
            audioUrl = null,
            name = "Bundled Fajr Adhan",
            fileName = "",
            isDefault = true,
            bundled = true,
            rawResName = "adhan_fajr",
            prayerScope = MuezzinOption.PRAYER_SCOPE_FAJR_ONLY,
            license = "Public Domain Mark 1.0 (Internet Archive)",
            licenseUrl = "https://creativecommons.org/publicdomain/mark/1.0/",
            sourceNote = "أذان الفجر المسجّل في الدوحة، قطر (مخصص لصلاة الفجر فقط)"
        ),
        MuezzinOption(
            id = "bundled_makkah",
            nameAr = "أذان الحرم المكي الشريف",
            originAr = "مكة المكرمة",
            audioUrl = null,
            name = "Al-Masjid al-Haram (Makkah)",
            fileName = "",
            isDefault = true,
            bundled = true,
            rawResName = "adhan_makkah",
            license = "TODO — يُضاف عند توفير الملف من مالك المشروع",
            sourceNote = "ملف محلي اختياري في res/raw/adhan_makkah"
        ),
        MuezzinOption(
            id = "bundled_madinah",
            nameAr = "أذان المسجد النبوي الشريف",
            originAr = "المدينة المنورة",
            audioUrl = null,
            name = "Al-Masjid an-Nabawi (Madinah)",
            fileName = "",
            isDefault = true,
            bundled = true,
            rawResName = "adhan_madinah",
            license = "TODO — يُضاف عند توفير الملف من مالك المشروع",
            sourceNote = "ملف محلي اختياري في res/raw/adhan_madinah"
        ),
        MuezzinOption(
            id = "bundled_alaqsa",
            nameAr = "أذان المسجد الأقصى المبارك",
            originAr = "القدس",
            audioUrl = null,
            name = "Al-Aqsa Mosque (Jerusalem)",
            fileName = "",
            isDefault = true,
            bundled = true,
            rawResName = "adhan_alaqsa",
            license = "TODO — يُضاف عند توفير الملف من مالك المشروع",
            sourceNote = "ملف محلي اختياري في res/raw/adhan_alaqsa"
        ),
        MuezzinOption(
            id = "adhan_default",
            nameAr = "الأذان الافتراضي (محلي)",
            originAr = "محلي",
            audioUrl = null,
            name = "Default Adhan (Bundled)",
            fileName = "",
            isDefault = true,
            bundled = true,
            rawResName = "adhan_default",
            license = "ملف صوتي محلي اختياري يضعه مالك المشروع في res/raw/adhan_default مع fallback لنغمة المنبه",
            sourceNote = "يُشغّل res/raw/adhan_default عند توفره، وإلا يتراجع تلقائيًا لنغمة منبه الهاتف دون إنترنت."
        ),
        MuezzinOption(
            id = "system_alarm",
            nameAr = "نغمة منبه الهاتف (بدون إنترنت)",
            originAr = "محلي",
            audioUrl = null,
            name = "System Alarm Tone",
            fileName = "",
            isDefault = true,
            bundled = false,
            rawResName = "",
            license = "نغمة النظام المحلية المثبتة على الهاتف (بدون تحميل أو إنترنت)",
            sourceNote = "يُستخدم تلقائيًا كصوت احتياطي أخير عند عدم توفر أي ملف أذان مدمج أو محمّل."
        ),
        MuezzinOption(
            id = "abdulbasit",
            nameAr = "عبد الباسط عبد الصمد",
            originAr = "مصر",
            audioUrl = null,
            name = "Abdul Basit Abdus Samad",
            fileName = "abdulbasit.mp3",
            license = "بانتظار مصدر مرخّص وموثّق عبر HTTPS",
            sourceNote = "يمكن تهيئة الرابط وبصمة SHA-256 والترخيص عبر adhan_manifest.json."
        ),
        MuezzinOption(
            id = "alafasy",
            nameAr = "مشاري راشد العفاسي (أذان الفجر فقط)",
            originAr = "الكويت",
            audioUrl = null,
            name = "Mishary Rashid Alafasy (Fajr)",
            fileName = "alafasy.mp3",
            prayerScope = MuezzinOption.PRAYER_SCOPE_FAJR_ONLY,
            license = "بانتظار مصدر مرخّص وموثّق عبر HTTPS",
            sourceNote = "يمكن تهيئة الرابط وبصمة SHA-256 والترخيص عبر adhan_manifest.json."
        )
    )

    val qaris = listOf(
        QariOption("ar.alafasy", "مشاري راشد العفاسي", "حفص — مرتل"),
        QariOption("ar.husary", "محمود خليل الحصري", "حفص — مرتل"),
        QariOption("ar.minshawi", "محمد صديق المنشاوي", "حفص — مرتل"),
        QariOption("ar.abdulbasitmurattal", "عبد الباسط عبد الصمد", "حفص — مرتل"),
        QariOption("ar.abdurrahmaansudais", "عبد الرحمن السديس", "حفص — الحرم"),
        QariOption("ar.mahermuaiqly", "ماهر المعيقلي", "حفص — الحرم")
    )

    val tasbihPhrases = listOf(
        "سبحان الله",
        "الحمد لله",
        "لا إله إلا الله",
        "الله أكبر",
        "سبحان الله وبحمده، سبحان الله العظيم",
        "أستغفر الله العظيم وأتوب إليه",
        "لا حول ولا قوة إلا بالله",
        "اللهم صلّ وسلم على نبينا محمد"
    )

    // Madani Mushaf 604-page exact Juz start pages
    private val juzStartPages = intArrayOf(
        1, 22, 42, 62, 82, 102, 121, 142, 162, 182,
        201, 222, 242, 262, 282, 302, 322, 342, 362, 382,
        402, 422, 442, 462, 482, 502, 522, 542, 562, 582
    )

    private val juzNamesAr = listOf(
        "الجزء الأول (آلم)", "الجزء الثاني (سيقول)", "الجزء الثالث (تلك الرسل)",
        "الجزء الرابع (لن تنالوا)", "الجزء الخامس (والمحصنات)", "الجزء السادس (لا يحب الله)",
        "الجزء السابع (وإذا سمعوا)", "الجزء الثامن (ولو أننا)", "الجزء التاسع (قال الملأ)",
        "الجزء العاشر (واعلموا)", "الجزء الحادي عشر (يعتذرون)", "الجزء الثاني عشر (وما من دابة)",
        "الجزء الثالث عشر (وما أبرئ)", "الجزء الرابع عشر (ربما)", "الجزء الخامس عشر (سبحان الذي)",
        "الجزء السادس عشر (قال ألم)", "الجزء السابع عشر (اقترب)", "الجزء الثامن عشر (قد أفلح)",
        "الجزء التاسع عشر (وقال الذين)", "الجزء العشرون (أمن خلق)", "الجزء الحادي والعشرون (اتل ما أوحي)",
        "الجزء الثاني والعشرون (ومن يقنت)", "الجزء الثالث والعشرون (وما لي)", "الجزء الرابع والعشرون (فمن أظلم)",
        "الجزء الخامس والعشرون (إليه يرد)", "الجزء السادس والعشرون (حم)", "الجزء السابع والعشرون (قال فما خطبكم)",
        "الجزء الثامن والعشرون (قد سمع الله)", "الجزء التاسع والعشرون (تبارك الذي)", "الجزء الثلاثون (عمّ)"
    )

    val juzList: List<JuzIndexItem> = juzStartPages.indices.map { i ->
        JuzIndexItem(
            number = i + 1,
            titleAr = juzNamesAr[i],
            startPage = juzStartPages[i]
        )
    }

    // Standard Madani Mushaf exact start pages for all 114 Surahs
    val surahStartPages = intArrayOf(
        1, 2, 50, 77, 106, 128, 151, 177, 187, 208,
        221, 235, 249, 255, 262, 267, 282, 293, 305, 312,
        322, 332, 342, 350, 359, 367, 377, 385, 396, 404,
        411, 415, 418, 428, 434, 440, 446, 453, 458, 467,
        477, 483, 489, 496, 499, 502, 507, 511, 515, 518,
        520, 523, 526, 528, 531, 534, 537, 542, 545, 549,
        551, 553, 554, 556, 558, 560, 562, 564, 566, 568,
        570, 572, 574, 575, 577, 578, 580, 582, 583, 585,
        586, 587, 587, 589, 590, 591, 591, 592, 593, 594,
        595, 595, 596, 596, 597, 597, 598, 598, 599, 599,
        600, 600, 601, 601, 601, 602, 602, 602, 603, 603,
        603, 604, 604, 604
    )

    val defaultSurahList: List<SurahIndexItem> = listOf(
        SurahIndexItem(1, "سُورَةُ ٱلْفَاتِحَةِ", "مكية", 7, 1),
        SurahIndexItem(2, "سُورَةُ البَقَرَةِ", "مدنية", 286, 2),
        SurahIndexItem(3, "سُورَةُ آلِ عِمۡرَانَ", "مدنية", 200, 50),
        SurahIndexItem(4, "سُورَةُ النِّسَاءِ", "مدنية", 176, 77),
        SurahIndexItem(5, "سُورَةُ المَائـِدَةِ", "مدنية", 120, 106),
        SurahIndexItem(6, "سُورَةُ الأَنۡعَامِ", "مكية", 165, 128),
        SurahIndexItem(7, "سُورَةُ الأَعۡرَافِ", "مكية", 206, 151),
        SurahIndexItem(8, "سُورَةُ الأَنفَالِ", "مدنية", 75, 177),
        SurahIndexItem(9, "سُورَةُ التَّوۡبَةِ", "مدنية", 129, 187),
        SurahIndexItem(10, "سُورَةُ يُونُسَ", "مكية", 109, 208),
        SurahIndexItem(11, "سُورَةُ هُودٍ", "مكية", 123, 221),
        SurahIndexItem(12, "سُورَةُ يُوسُفَ", "مكية", 111, 235),
        SurahIndexItem(13, "سُورَةُ الرَّعۡدِ", "مدنية", 43, 249),
        SurahIndexItem(14, "سُورَةُ إِبۡرَاهِيمَ", "مكية", 52, 255),
        SurahIndexItem(15, "سُورَةُ الحِجۡرِ", "مكية", 99, 262),
        SurahIndexItem(16, "سُورَةُ النَّحۡلِ", "مكية", 128, 267),
        SurahIndexItem(17, "سُورَةُ الإِسۡرَاءِ", "مكية", 111, 282),
        SurahIndexItem(18, "سُورَةُ الكَهۡفِ", "مكية", 110, 293),
        SurahIndexItem(19, "سُورَةُ مَرۡيَمَ", "مكية", 98, 305),
        SurahIndexItem(20, "سُورَةُ طه", "مكية", 135, 312),
        SurahIndexItem(21, "سُورَةُ الأَنبِيَاءِ", "مكية", 112, 322),
        SurahIndexItem(22, "سُورَةُ الحَجِّ", "مدنية", 78, 332),
        SurahIndexItem(23, "سُورَةُ المُؤۡمِنُونَ", "مكية", 118, 342),
        SurahIndexItem(24, "سُورَةُ النُّورِ", "مدنية", 64, 350),
        SurahIndexItem(25, "سُورَةُ الفُرۡقَانِ", "مكية", 77, 359),
        SurahIndexItem(26, "سُورَةُ الشُّعَرَاءِ", "مكية", 227, 367),
        SurahIndexItem(27, "سُورَةُ النَّمۡلِ", "مكية", 93, 377),
        SurahIndexItem(28, "سُورَةُ القَصَصِ", "مكية", 88, 385),
        SurahIndexItem(29, "سُورَةُ العَنكَبُوتِ", "مكية", 69, 396),
        SurahIndexItem(30, "سُورَةُ الرُّومِ", "مكية", 60, 404),
        SurahIndexItem(31, "سُورَةُ لُقۡمَانَ", "مكية", 34, 411),
        SurahIndexItem(32, "سُورَةُ السَّجۡدَةِ", "مكية", 30, 415),
        SurahIndexItem(33, "سُورَةُ الأَحۡزَابِ", "مدنية", 73, 418),
        SurahIndexItem(34, "سُورَةُ سَبَإٍ", "مكية", 54, 428),
        SurahIndexItem(35, "سُورَةُ فَاطِرٍ", "مكية", 45, 434),
        SurahIndexItem(36, "سُورَةُ يسٓ", "مكية", 83, 440),
        SurahIndexItem(37, "سُورَةُ الصَّافَّاتِ", "مكية", 182, 446),
        SurahIndexItem(38, "سُورَةُ صٓ", "مكية", 88, 453),
        SurahIndexItem(39, "سُورَةُ الزُّمَرِ", "مكية", 75, 458),
        SurahIndexItem(40, "سُورَةُ غَافِرٍ", "مكية", 85, 467),
        SurahIndexItem(41, "سُورَةُ فُصِّلَتۡ", "مكية", 54, 477),
        SurahIndexItem(42, "سُورَةُ الشُّورَىٰ", "مكية", 53, 483),
        SurahIndexItem(43, "سُورَةُ الزُّخۡرُفِ", "مكية", 89, 489),
        SurahIndexItem(44, "سُورَةُ الدُّخَانِ", "مكية", 59, 496),
        SurahIndexItem(45, "سُورَةُ الجَاثِيَةِ", "مكية", 37, 499),
        SurahIndexItem(46, "سُورَةُ الأَحۡقَافِ", "مكية", 35, 502),
        SurahIndexItem(47, "سُورَةُ مُحَمَّدٍ", "مدنية", 38, 507),
        SurahIndexItem(48, "سُورَةُ الفَتۡحِ", "مدنية", 29, 511),
        SurahIndexItem(49, "سُورَةُ الحُجُرَاتِ", "مدنية", 18, 515),
        SurahIndexItem(50, "سُورَةُ قٓ", "مكية", 45, 518),
        SurahIndexItem(51, "سُورَةُ الذَّارِيَاتِ", "مكية", 60, 520),
        SurahIndexItem(52, "سُورَةُ الطُّورِ", "مكية", 49, 523),
        SurahIndexItem(53, "سُورَةُ النَّجۡمِ", "مكية", 62, 526),
        SurahIndexItem(54, "سُورَةُ القَمَرِ", "مكية", 55, 528),
        SurahIndexItem(55, "سُورَةُ الرَّحۡمَٰن", "مدنية", 78, 531),
        SurahIndexItem(56, "سُورَةُ الوَاقِعَةِ", "مكية", 96, 534),
        SurahIndexItem(57, "سُورَةُ الحَدِيدِ", "مدنية", 29, 537),
        SurahIndexItem(58, "سُورَةُ المُجَادِلَةِ", "مدنية", 22, 542),
        SurahIndexItem(59, "سُورَةُ الحَشۡرِ", "مدنية", 24, 545),
        SurahIndexItem(60, "سُورَةُ المُمۡتَحَنَةِ", "مدنية", 13, 549),
        SurahIndexItem(61, "سُورَةُ الصَّفِّ", "مدنية", 14, 551),
        SurahIndexItem(62, "سُورَةُ الجُمُعَةِ", "مدنية", 11, 553),
        SurahIndexItem(63, "سُورَةُ المُنَافِقُونَ", "مدنية", 11, 554),
        SurahIndexItem(64, "سُورَةُ التَّغَابُنِ", "مدنية", 18, 556),
        SurahIndexItem(65, "سُورَةُ الطَّلَاقِ", "مدنية", 12, 558),
        SurahIndexItem(66, "سُورَةُ التَّحۡرِيمِ", "مدنية", 12, 560),
        SurahIndexItem(67, "سُورَةُ المُلۡكِ", "مكية", 30, 562),
        SurahIndexItem(68, "سُورَةُ القَلَمِ", "مكية", 52, 564),
        SurahIndexItem(69, "سُورَةُ الحَاقَّةِ", "مكية", 52, 566),
        SurahIndexItem(70, "سُورَةُ المَعَارِجِ", "مكية", 44, 568),
        SurahIndexItem(71, "سُورَةُ نُوحٍ", "مكية", 28, 570),
        SurahIndexItem(72, "سُورَةُ الجِنِّ", "مكية", 28, 572),
        SurahIndexItem(73, "سُورَةُ المُزَّمِّلِ", "مكية", 20, 574),
        SurahIndexItem(74, "سُورَةُ المُدَّثِّرِ", "مكية", 56, 575),
        SurahIndexItem(75, "سُورَةُ القِيَامَةِ", "مكية", 40, 577),
        SurahIndexItem(76, "سُورَةُ الإِنسَانِ", "مدنية", 31, 578),
        SurahIndexItem(77, "سُورَةُ المُرۡسَلَاتِ", "مكية", 50, 580),
        SurahIndexItem(78, "سُورَةُ النَّبَإِ", "مكية", 40, 582),
        SurahIndexItem(79, "سُورَةُ النَّازِعَاتِ", "مكية", 46, 583),
        SurahIndexItem(80, "سُورَةُ عَبَسَ", "مكية", 42, 585),
        SurahIndexItem(81, "سُورَةُ التَّكۡوِيرِ", "مكية", 29, 586),
        SurahIndexItem(82, "سُورَةُ الانفِطَارِ", "مكية", 19, 587),
        SurahIndexItem(83, "سُورَةُ المُطَفِّفِينَ", "مكية", 36, 587),
        SurahIndexItem(84, "سُورَةُ الانشِقَاقِ", "مكية", 25, 589),
        SurahIndexItem(85, "سُورَةُ البُرُوجِ", "مكية", 22, 590),
        SurahIndexItem(86, "سُورَةُ الطَّارِقِ", "مكية", 17, 591),
        SurahIndexItem(87, "سُورَةُ الأَعۡلَىٰ", "مكية", 19, 591),
        SurahIndexItem(88, "سُورَةُ الغَاشِيَةِ", "مكية", 26, 592),
        SurahIndexItem(89, "سُورَةُ الفَجۡرِ", "مكية", 30, 593),
        SurahIndexItem(90, "سُورَةُ البَلَدِ", "مكية", 20, 594),
        SurahIndexItem(91, "سُورَةُ الشَّمۡسِ", "مكية", 15, 595),
        SurahIndexItem(92, "سُورَةُ اللَّيۡلِ", "مكية", 21, 595),
        SurahIndexItem(93, "سُورَةُ الضُّحَىٰ", "مكية", 11, 596),
        SurahIndexItem(94, "سُورَةُ الشَّرۡحِ", "مكية", 8, 596),
        SurahIndexItem(95, "سُورَةُ التِّينِ", "مكية", 8, 597),
        SurahIndexItem(96, "سُورَةُ العَلَقِ", "مكية", 19, 597),
        SurahIndexItem(97, "سُورَةُ القَدۡرِ", "مكية", 5, 598),
        SurahIndexItem(98, "سُورَةُ البَيِّنَةِ", "مدنية", 8, 598),
        SurahIndexItem(99, "سُورَةُ الزَّلۡزَلَةِ", "مدنية", 8, 599),
        SurahIndexItem(100, "سُورَةُ العَادِيَاتِ", "مكية", 11, 599),
        SurahIndexItem(101, "سُورَةُ القَارِعَةِ", "مكية", 11, 600),
        SurahIndexItem(102, "سُورَةُ التَّكَاثُرِ", "مكية", 8, 600),
        SurahIndexItem(103, "سُورَةُ العَصۡرِ", "مكية", 3, 601),
        SurahIndexItem(104, "سُورَةُ الهُمَزَةِ", "مكية", 9, 601),
        SurahIndexItem(105, "سُورَةُ الفِيلِ", "مكية", 5, 601),
        SurahIndexItem(106, "سُورَةُ قُرَيۡشٍ", "مكية", 4, 602),
        SurahIndexItem(107, "سُورَةُ المَاعُونِ", "مكية", 7, 602),
        SurahIndexItem(108, "سُورَةُ الكَوۡثَرِ", "مكية", 3, 602),
        SurahIndexItem(109, "سُورَةُ الكَافِرُونَ", "مكية", 6, 603),
        SurahIndexItem(110, "سُورَةُ النَّصۡرِ", "مدنية", 3, 603),
        SurahIndexItem(111, "سُورَةُ المَسَدِ", "مكية", 5, 603),
        SurahIndexItem(112, "سُورَةُ الإِخۡلَاصِ", "مكية", 4, 604),
        SurahIndexItem(113, "سُورَةُ الفَلَقِ", "مكية", 5, 604),
        SurahIndexItem(114, "سُورَةُ النَّاسِ", "مكية", 6, 604)
    )
}

data class AdhanLogEntry(
    val id: String,
    val prayerKey: String,
    val prayerNameAr: String,
    val isTest: Boolean,
    val scheduledAtMillis: Long,
    val firedAtMillis: Long? = null,
    val audioStatus: String? = null,
    val error: String? = null,
    val statusCode: String? = null,
    val statusArgs: String? = null
)

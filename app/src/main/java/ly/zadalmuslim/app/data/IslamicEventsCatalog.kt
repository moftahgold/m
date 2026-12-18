package ly.zadalmuslim.app.data

import android.icu.util.IslamicCalendar
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class DailyVerseItem(
    val textAr: String,
    val surahNameAr: String,
    val ayahNumber: Int,
    val mushafPage: Int
)

data class ReligiousOccasionItem(
    val id: String,
    val titleAr: String,
    val subtitleAr: String,
    val hijriDateLabel: String,
    val gregorianDateLabel: String,
    val daysRemaining: Int
)

object IslamicEventsCatalog {

    val dailyVerses: List<DailyVerseItem> = listOf(
        DailyVerseItem(
            textAr = "﴿فَإِنَّ مَعَ الْعُسْرِ يُسْرًا ۝ إِنَّ مَعَ الْعُسْرِ يُسْرًا﴾",
            surahNameAr = "سورة الشرح",
            ayahNumber = 5,
            mushafPage = 596
        ),
        DailyVerseItem(
            textAr = "﴿الَّذِينَ آمَنُوا وَتَطْمَئِنُّ قُلُوبُهُم بِذِكْرِ اللَّهِ ۗ أَلَا بِذِكْرِ اللَّهِ تَطْمَئِنُّ الْقُلُوبُ﴾",
            surahNameAr = "سورة الرعد",
            ayahNumber = 28,
            mushafPage = 252
        ),
        DailyVerseItem(
            textAr = "﴿وَمَن يَتَوَكَّلْ عَلَى اللَّهِ فَهُوَ حَسْبُهُ ۚ إِنَّ اللَّهَ بَالِغُ أَمْرِهِ﴾",
            surahNameAr = "سورة الطلاق",
            ayahNumber = 3,
            mushafPage = 558
        ),
        DailyVerseItem(
            textAr = "﴿رَبَّنَا آتِنَا فِي الدُّنْيَا حَسَنَةً وَفِي الْآخِرَةِ حَسَنَةً وَقِنَا عَذَابَ النَّارِ﴾",
            surahNameAr = "سورة البقرة",
            ayahNumber = 201,
            mushafPage = 31
        ),
        DailyVerseItem(
            textAr = "﴿لَا يُكَلِّفُ اللَّهُ نَفْسًا إِلَّا وُسْعَهَا﴾",
            surahNameAr = "سورة البقرة",
            ayahNumber = 286,
            mushafPage = 49
        ),
        DailyVerseItem(
            textAr = "﴿فَاذْكُرُونِي أَذْكُرْكُمْ وَاشْكُرُوا لِي وَلَا تَكْفُرُونِ﴾",
            surahNameAr = "سورة البقرة",
            ayahNumber = 152,
            mushafPage = 23
        ),
        DailyVerseItem(
            textAr = "﴿وَاسْتَعِينُوا بِالصَّبْرِ وَالصَّلَاةِ ۚ وَإِنَّهَا لَكَبِيرَةٌ إِلَّا عَلَى الْخَاشِعِينَ﴾",
            surahNameAr = "سورة البقرة",
            ayahNumber = 45,
            mushafPage = 7
        ),
        DailyVerseItem(
            textAr = "﴿وَقُل رَّبِّ زِدْنِي عِلْمًا﴾",
            surahNameAr = "سورة طه",
            ayahNumber = 114,
            mushafPage = 320
        ),
        DailyVerseItem(
            textAr = "﴿إِنَّ اللَّهَ مَعَ الصَّابِرِينَ﴾",
            surahNameAr = "سورة البقرة",
            ayahNumber = 153,
            mushafPage = 23
        ),
        DailyVerseItem(
            textAr = "﴿وَإِذَا سَأَلَكَ عِبَادِي عَنِّي فَإِنِّي قَرِيبٌ ۖ أُجِيبُ دَعْوَةَ الدَّاعِ إِذَا دَعَانِ﴾",
            surahNameAr = "سورة البقرة",
            ayahNumber = 186,
            mushafPage = 28
        ),
        DailyVerseItem(
            textAr = "﴿قُلْ يَا عِبَادِيَ الَّذِينَ أَسْرَفُوا عَلَىٰ أَنفُسِهِمْ لَا تَقْنَطُوا مِن رَّحْمَةِ اللَّهِ﴾",
            surahNameAr = "سورة الزمر",
            ayahNumber = 53,
            mushafPage = 464
        ),
        DailyVerseItem(
            textAr = "﴿إِنَّ الصَّلَاةَ تَنْهَىٰ عَنِ الْفَحْشَاءِ وَالْمُنكَرِ ۗ وَلَذِكْرُ اللَّهِ أَكْبَرُ﴾",
            surahNameAr = "سورة العنكبوت",
            ayahNumber = 45,
            mushafPage = 401
        ),
        DailyVerseItem(
            textAr = "﴿وَمَا تَوْفِيقِي إِلَّا بِاللَّهِ ۚ عَلَيْهِ تَوَكَّلْتُ وَإِلَيْهِ أُنِيبُ﴾",
            surahNameAr = "سورة هود",
            ayahNumber = 88,
            mushafPage = 231
        ),
        DailyVerseItem(
            textAr = "﴿وَلَسَوْفَ يُعْطِيكَ رَبُّكَ فَتَرْضَىٰ﴾",
            surahNameAr = "سورة الضحى",
            ayahNumber = 5,
            mushafPage = 596
        ),
        DailyVerseItem(
            textAr = "﴿رَبِّ اشْرَحْ لِي صَدْرِي ۝ وَيَسِّرْ لِي أَمْرِي﴾",
            surahNameAr = "سورة طه",
            ayahNumber = 25,
            mushafPage = 313
        ),
        DailyVerseItem(
            textAr = "﴿حَسْبُنَا اللَّهُ وَنِعْمَ الْوَكِيلُ﴾",
            surahNameAr = "سورة آل عمران",
            ayahNumber = 173,
            mushafPage = 73
        ),
        DailyVerseItem(
            textAr = "﴿إِنَّ اللَّهَ وَمَلَائِكَتَهُ يُصَلُّونَ عَلَى النَّبِيِّ ۚ يَا أَيُّهَا الَّذِينَ آمَنُوا صَلُّوا عَلَيْهِ وَسَلِّمُوا تَسْلِيمًا﴾",
            surahNameAr = "سورة الأحزاب",
            ayahNumber = 56,
            mushafPage = 426
        ),
        DailyVerseItem(
            textAr = "﴿وَمَن يَتَّقِ اللَّهَ يَجْعَل لَّهُ مَخْرَجًا ۝ وَيَرْزُقْهُ مِنْ حَيْثُ لَا يَحْتَسِبُ﴾",
            surahNameAr = "سورة الطلاق",
            ayahNumber = 2,
            mushafPage = 558
        )
    )

    fun verseOfToday(calendar: Calendar = Calendar.getInstance()): DailyVerseItem {
        val dayOfYear = calendar.get(Calendar.DAY_OF_YEAR).coerceAtLeast(1)
        val index = (dayOfYear - 1) % dailyVerses.size
        return dailyVerses[index]
    }

    private data class OccasionDef(
        val id: String,
        val titleAr: String,
        val subtitleAr: String,
        val monthZeroBased: Int,
        val dayOfMonth: Int,
        val monthNameAr: String
    )

    private val occasionDefs = listOf(
        OccasionDef("hijri_new_year", "رأس السنة الهجرية", "بداية العام الهجري الجديد — تقبل الله طاعاتكم", 0, 1, "محرم"),
        OccasionDef("ashura", "يوم عاشوراء", "صيامه يكفر السنة الماضية بإذن الله", 0, 10, "محرم"),
        OccasionDef("mawlid", "ذكرى المولد النبوي الشريف", "أكثروا من الصلاة والسلام على رسول الله ﷺ", 2, 12, "ربيع الأول"),
        OccasionDef("isra_miraj", "ذكرى الإسراء والمعراج", "رحلة النبي ﷺ من المسجد الحرام إلى الأقصى", 6, 27, "رجب"),
        OccasionDef("mid_shaban", "ليلة النصف من شعبان", "ليلة مباركة ترفع فيها الأعمال وتعم المغفرة", 7, 15, "شعبان"),
        OccasionDef("ramadan_start", "غرة شهر رمضان المبارك", "شهر الصيام والقرآن والرحمة والعتق من النار", 8, 1, "رمضان"),
        OccasionDef("badr", "ذكرى غزوة بدر الكبرى", "يوم الفرقان والنصر المبين للمسلمين", 8, 17, "رمضان"),
        OccasionDef("laylat_al_qadr", "ليلة ٢٧ رمضان — من ليالي القدر المرجوّة", "خير من ألف شهر — التمسوها في العشر الأواخر", 8, 27, "رمضان"),
        OccasionDef("eid_fitr", "عيد الفطر المبارك", "أيام فرح وصلة رحم وإخراج زكاة الفطر", 9, 1, "شوال"),
        OccasionDef("arafah", "يوم عرفة", "أفضل أيام العام — صيامه يكفر سنتين لغير الحاج", 11, 9, "ذو الحجة"),
        OccasionDef("eid_adha", "عيد الأضحى المبارك", "أيام التكبير والنحر وصلة الأرحام", 11, 10, "ذو الحجة")
    )

    fun upcomingOccasions(
        nowMillis: Long = System.currentTimeMillis(),
        hijriOffsetDays: Int = 0,
        timeZone: java.util.TimeZone = java.util.TimeZone.getDefault()
    ): List<ReligiousOccasionItem> {
        return runCatching {
            val safeOffset = hijriOffsetDays.coerceIn(-2, 2)
            val icuTz = android.icu.util.TimeZone.getTimeZone(timeZone.id)
            val todayCal = IslamicCalendar(icuTz).apply {
                timeInMillis = nowMillis
                set(android.icu.util.Calendar.HOUR_OF_DAY, 0)
                set(android.icu.util.Calendar.MINUTE, 0)
                set(android.icu.util.Calendar.SECOND, 0)
                set(android.icu.util.Calendar.MILLISECOND, 0)
                if (safeOffset != 0) {
                    add(android.icu.util.Calendar.DAY_OF_MONTH, safeOffset)
                }
            }
            val currentHijriYear = todayCal.get(android.icu.util.Calendar.YEAR)
            val dateFormat = SimpleDateFormat("d MMMM yyyy", Locale("ar")).apply {
                this.timeZone = timeZone
            }

            occasionDefs.map { def ->
                val target = IslamicCalendar(icuTz).apply {
                    set(android.icu.util.Calendar.YEAR, currentHijriYear)
                    set(android.icu.util.Calendar.MONTH, def.monthZeroBased)
                    set(android.icu.util.Calendar.DAY_OF_MONTH, def.dayOfMonth)
                    set(android.icu.util.Calendar.HOUR_OF_DAY, 0)
                    set(android.icu.util.Calendar.MINUTE, 0)
                    set(android.icu.util.Calendar.SECOND, 0)
                    set(android.icu.util.Calendar.MILLISECOND, 0)
                }
                if (target.timeInMillis < todayCal.timeInMillis) {
                    target.set(android.icu.util.Calendar.YEAR, currentHijriYear + 1)
                }
                val diffDays = (((target.timeInMillis - todayCal.timeInMillis) + 43_200_000L) / 86_400_000L)
                    .toInt()
                    .coerceAtLeast(0)
                val adjustedGregorianDate = Date(target.timeInMillis - safeOffset * 86_400_000L)

                ReligiousOccasionItem(
                    id = def.id,
                    titleAr = def.titleAr,
                    subtitleAr = def.subtitleAr,
                    hijriDateLabel = "${def.dayOfMonth} ${def.monthNameAr}",
                    gregorianDateLabel = dateFormat.format(adjustedGregorianDate),
                    daysRemaining = diffDays
                )
            }.sortedBy { it.daysRemaining }
        }.getOrElse { emptyList() }
    }
}

package com.example.util

import android.icu.util.IslamicCalendar
import com.example.model.HijriDateInfo
import com.example.model.PrayerKey
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/**
 * Pure Kotlin astronomical prayer time calculator so Adhan alarms and prayer schedules
 * always work even on first launch with zero internet connection or during extended offline use.
 */
object OfflinePrayerCalculator {

    private data class MethodParams(
        val fajrAngle: Double,
        val ishaAngle: Double = 17.5,
        val ishaFixedMinutesAfterMaghrib: Int? = null
    )

    private fun paramsForMethod(methodId: Int): MethodParams = when (methodId) {
        2 -> MethodParams(fajrAngle = 15.0, ishaAngle = 15.0) // ISNA
        3 -> MethodParams(fajrAngle = 18.0, ishaAngle = 17.0) // MWL
        4 -> MethodParams(fajrAngle = 18.5, ishaFixedMinutesAfterMaghrib = 90) // Umm Al-Qura
        5 -> MethodParams(fajrAngle = 19.5, ishaAngle = 17.5) // Egyptian General Authority
        8 -> MethodParams(fajrAngle = 19.5, ishaFixedMinutesAfterMaghrib = 90) // Gulf
        9 -> MethodParams(fajrAngle = 18.0, ishaAngle = 17.5) // Kuwait
        10 -> MethodParams(fajrAngle = 18.0, ishaFixedMinutesAfterMaghrib = 90) // Qatar
        13 -> MethodParams(fajrAngle = 18.0, ishaAngle = 17.0) // Diyanet Turkey
        18 -> MethodParams(fajrAngle = 18.0, ishaAngle = 18.0) // Tunisia
        19 -> MethodParams(fajrAngle = 18.0, ishaAngle = 17.0) // Algeria
        21 -> MethodParams(fajrAngle = 19.0, ishaAngle = 17.0) // Morocco
        else -> MethodParams(fajrAngle = 19.5, ishaAngle = 17.5)
    }

    fun calculateToday(
        latitude: Double,
        longitude: Double,
        methodId: Int,
        calendar: Calendar = Calendar.getInstance()
    ): Map<PrayerKey, String> {
        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH) + 1
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        val tzOffsetHours = TimeZone.getDefault().getOffset(calendar.timeInMillis) / 3_600_000.0

        val jd = julianDate(year, month, day) - longitude / (15.0 * 24.0)
        val params = paramsForMethod(methodId)

        var fajr = 5.0
        var sunrise = 6.0
        var dhuhr = 12.0
        var asr = 15.5
        var maghrib = 18.0
        var isha = 19.5

        // Two refinement passes using fractional day offsets
        repeat(2) {
            fajr = sunAngleTime(jd + fajr / 24.0, latitude, params.fajrAngle, ccw = true)
            sunrise = sunAngleTime(jd + sunrise / 24.0, latitude, 0.833, ccw = true)
            dhuhr = midDay(jd + dhuhr / 24.0)
            asr = asrTime(jd + asr / 24.0, latitude, shadowFactor = 1.0)
            maghrib = sunAngleTime(jd + maghrib / 24.0, latitude, 0.833, ccw = false)
            isha = if (params.ishaFixedMinutesAfterMaghrib != null) {
                maghrib + params.ishaFixedMinutesAfterMaghrib / 60.0
            } else {
                sunAngleTime(jd + isha / 24.0, latitude, params.ishaAngle, ccw = false)
            }
        }

        val shift = tzOffsetHours - longitude / 15.0
        return linkedMapOf(
            PrayerKey.FAJR to formatHour(fajr + shift),
            PrayerKey.SUNRISE to formatHour(sunrise + shift),
            PrayerKey.DHUHR to formatHour(dhuhr + shift),
            PrayerKey.ASR to formatHour(asr + shift),
            PrayerKey.MAGHRIB to formatHour(maghrib + shift),
            PrayerKey.ISHA to formatHour(isha + shift)
        )
    }

    private fun julianDate(year: Int, month: Int, day: Int): Double {
        var y = year
        var m = month
        if (m <= 2) {
            y -= 1
            m += 12
        }
        val a = floor(y / 100.0)
        val b = 2.0 - a + floor(a / 4.0)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    private fun sunPosition(jd: Double): Pair<Double, Double> {
        val d = jd - 2451545.0
        val g = fixAngle(357.529 + 0.98560028 * d)
        val q = fixAngle(280.459 + 0.98564736 * d)
        val l = fixAngle(q + 1.915 * sinDeg(g) + 0.020 * sinDeg(2.0 * g))
        val e = 23.439 - 0.00000036 * d
        val ra = atan2(cosDeg(e) * sinDeg(l), cosDeg(l)) * 180.0 / PI / 15.0
        val eqt = q / 15.0 - fixHour(ra)
        val decl = asin(sinDeg(e) * sinDeg(l)) * 180.0 / PI
        return decl to eqt
    }

    private fun midDay(jd: Double): Double {
        val (_, eqt) = sunPosition(jd)
        return fixHour(12.0 - eqt)
    }

    private fun sunAngleTime(jd: Double, lat: Double, angle: Double, ccw: Boolean): Double {
        val (decl, _) = sunPosition(jd)
        val noon = midDay(jd)
        val num = -sinDeg(angle) - sinDeg(decl) * sinDeg(lat)
        val den = cosDeg(decl) * cosDeg(lat)
        val ratio = (num / den).coerceIn(-0.999, 0.999)
        val t = acos(ratio) * 180.0 / PI / 15.0
        return noon + if (ccw) -t else t
    }

    private fun asrTime(jd: Double, lat: Double, shadowFactor: Double): Double {
        val (decl, _) = sunPosition(jd)
        val angle = -atan(1.0 / (shadowFactor + tan(Math.toRadians(kotlin.math.abs(lat - decl))))) * 180.0 / PI
        return sunAngleTime(jd, lat, -angle, ccw = false)
    }

    private fun sinDeg(deg: Double): Double = sin(Math.toRadians(deg))
    private fun cosDeg(deg: Double): Double = cos(Math.toRadians(deg))

    private fun fixAngle(a: Double): Double {
        val res = a - 360.0 * floor(a / 360.0)
        return if (res < 0) res + 360.0 else res
    }

    private fun fixHour(a: Double): Double {
        val res = a - 24.0 * floor(a / 24.0)
        return if (res < 0) res + 24.0 else res
    }

    private fun formatHour(hoursRaw: Double): String {
        val fixed = fixHour(hoursRaw + 0.5 / 60.0)
        val h = floor(fixed).toInt().coerceIn(0, 23)
        val m = floor((fixed - h) * 60.0).toInt().coerceIn(0, 59)
        return String.format(Locale.US, "%02d:%02d", h, m)
    }

    private val hijriMonthsAr = listOf(
        "محرم", "صفر", "ربيع الأول", "ربيع الآخر",
        "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان",
        "رمضان", "شوال", "ذو القعدة", "ذو الحجة"
    )

    fun calculateTodayHijri(nowMillis: Long = System.currentTimeMillis()): HijriDateInfo {
        return runCatching {
            val islamic = IslamicCalendar(Date(nowMillis))
            val day = islamic.get(android.icu.util.Calendar.DAY_OF_MONTH).toString()
            val monthIndex = islamic.get(android.icu.util.Calendar.MONTH).coerceIn(0, 11)
            val year = islamic.get(android.icu.util.Calendar.YEAR).toString()
            val weekday = SimpleDateFormat("EEEE", Locale("ar")).format(Date(nowMillis))
            HijriDateInfo(
                day = day,
                monthAr = hijriMonthsAr[monthIndex],
                year = year,
                weekdayAr = weekday
            )
        }.getOrElse { HijriDateInfo() }
    }
}

package ly.zadalmuslim.app.util

import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.model.PrayerUiItem
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class PrayerScheduleComputed(
    val items: List<PrayerUiItem>,
    val nextPrayerNameAr: String,
    val nextPrayerRemaining: String
)

object PrayerTimeFormatter {
    fun formatClock(
        nowMillis: Long,
        use24Hour: Boolean,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val pattern = if (use24Hour) "HH:mm:ss" else "hh:mm:ss"
        val base = SimpleDateFormat(pattern, Locale.US).apply {
            this.timeZone = timeZone
        }.format(Date(nowMillis))
        if (use24Hour) return base
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        val suffix = if (cal.get(Calendar.AM_PM) == Calendar.AM) "ص" else "م"
        return "$base $suffix"
    }

    fun formatPrayerTime(time24: String, use24Hour: Boolean): String {
        val clean = time24.substringBefore(" ").trim()
        val parts = clean.split(":")
        if (parts.size < 2) return clean
        val hour = parts[0].toIntOrNull() ?: return clean
        val minute = parts[1].toIntOrNull() ?: return clean
        if (use24Hour) {
            return String.format(Locale.US, "%02d:%02d", hour, minute)
        }
        val suffix = if (hour < 12) "ص" else "م"
        val hour12 = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        return String.format(Locale.US, "%d:%02d %s", hour12, minute, suffix)
    }

    fun applyMinuteOffset(time24: String, offsetMinutes: Int): String {
        val clean = time24.substringBefore(" ").trim()
        if (offsetMinutes == 0) return clean
        val parts = clean.split(":")
        if (parts.size < 2) return clean
        val hour = parts[0].toIntOrNull() ?: return clean
        val minute = parts[1].toIntOrNull() ?: return clean
        val totalMinutes = ((hour * 60 + minute + offsetMinutes) % 1440 + 1440) % 1440
        val newHour = totalMinutes / 60
        val newMinute = totalMinutes % 60
        return String.format(Locale.US, "%02d:%02d", newHour, newMinute)
    }

    fun computeSchedule(
        timings: Map<PrayerKey, String>,
        nowMillis: Long,
        use24Hour: Boolean,
        offsets: Map<PrayerKey, Int> = emptyMap(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): PrayerScheduleComputed {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        val nowSecondsOfDay = cal.get(Calendar.HOUR_OF_DAY) * 3600 +
            cal.get(Calendar.MINUTE) * 60 +
            cal.get(Calendar.SECOND)

        // Identify the next prayer key among all 6 entries
        var nextKey: PrayerKey? = null
        var smallestPositiveDiff = Int.MAX_VALUE

        val adjustedTimesMap = mutableMapOf<PrayerKey, String>()
        val secondsMap = mutableMapOf<PrayerKey, Int>()
        PrayerKey.entries.forEach { key ->
            val raw = timings[key] ?: return@forEach
            val adjusted = applyMinuteOffset(raw, offsets[key] ?: 0)
            adjustedTimesMap[key] = adjusted
            val sec = parseSecondsOfDay(adjusted) ?: return@forEach
            secondsMap[key] = sec
            val diff = sec - nowSecondsOfDay
            if (diff > 0 && diff < smallestPositiveDiff) {
                smallestPositiveDiff = diff
                nextKey = key
            }
        }

        // If all today's prayers passed, next is tomorrow's Fajr
        val effectiveNextKey = nextKey ?: PrayerKey.FAJR

        val uiItems = PrayerKey.entries.mapNotNull { key ->
            val adjusted = adjustedTimesMap[key] ?: return@mapNotNull null
            val sec = secondsMap[key] ?: return@mapNotNull null
            val diffToday = sec - nowSecondsOfDay
            val isPassed = diffToday <= 0
            val secondsRemaining = if (diffToday > 0) diffToday else (86400 + diffToday)
            val prefix = if (isPassed) "غداً بعد " else "متبقي "
            val remainingText = prefix + formatDurationHms(secondsRemaining)

            PrayerUiItem(
                key = key,
                time24 = adjusted,
                displayTime = formatPrayerTime(adjusted, use24Hour),
                remainingText = remainingText,
                isNext = key == effectiveNextKey,
                isPassed = isPassed && key != effectiveNextKey
            )
        }

        val nextItem = uiItems.firstOrNull { it.isNext }
        val nextSec = secondsMap[effectiveNextKey]
        val heroDiff = if (nextSec != null) {
            val d = nextSec - nowSecondsOfDay
            if (d > 0) d else (86400 + d)
        } else 0

        return PrayerScheduleComputed(
            items = uiItems,
            nextPrayerNameAr = nextItem?.key?.nameAr ?: "الفجر",
            nextPrayerRemaining = formatDurationHms(heroDiff)
        )
    }

    private fun parseSecondsOfDay(raw: String): Int? {
        val clean = raw.substringBefore(" ").trim()
        val parts = clean.split(":")
        if (parts.size < 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        return h * 3600 + m * 60
    }

    private fun formatDurationHms(totalSeconds: Int): String {
        val clamped = totalSeconds.coerceAtLeast(0)
        val h = clamped / 3600
        val m = (clamped % 3600) / 60
        val s = clamped % 60
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    }
}

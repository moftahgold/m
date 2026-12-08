package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.AppThemePreset
import com.example.model.IslamicPatternStyle
import com.example.model.MushafEdition
import com.example.model.NusukCatalog
import com.example.model.PrayerKey
import org.json.JSONObject

data class NusukSettingsSnapshot(
    val cityId: String = "tripoli",
    val cityNameAr: String = "طرابلس",
    val latitude: Double = 32.8872,
    val longitude: Double = 13.1913,
    val methodId: Int = 5,
    val isGpsActive: Boolean = false,
    val use24HourFormat: Boolean = false,
    val muezzinId: String = "alafasy",
    val autoAdhanEnabled: Boolean = true,
    val adhanVolumePercent: Int = 85,
    val adhkarBubbleEnabled: Boolean = true,
    val qariId: String = "ar.alafasy",
    val mushafEditionId: String = MushafEdition.MADANI_ADAPTIVE.id,
    val currentPage: Int = 1,
    val bookmarkPage: Int = 1,
    val themePresetId: String = AppThemePreset.EMERALD.id,
    val patternStyleId: String = IslamicPatternStyle.EIGHT_POINT_STAR.id,
    val isDarkMode: Boolean = false,
    val tasbihPhrase: String = NusukCatalog.tasbihPhrases.first(),
    val tasbihCount: Int = 0,
    val firstLaunchPermissionsAsked: Boolean = false
)

class NusukPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("nusuk_prefs", Context.MODE_PRIVATE)

    fun load(): NusukSettingsSnapshot {
        return NusukSettingsSnapshot(
            cityId = prefs.getString("city_id", "tripoli") ?: "tripoli",
            cityNameAr = prefs.getString("city_name_ar", "طرابلس") ?: "طرابلس",
            latitude = Double.fromBits(prefs.getLong("lat_bits", java.lang.Double.doubleToRawLongBits(32.8872))),
            longitude = Double.fromBits(prefs.getLong("lon_bits", java.lang.Double.doubleToRawLongBits(13.1913))),
            methodId = prefs.getInt("method_id", 5),
            isGpsActive = prefs.getBoolean("is_gps_active", false),
            use24HourFormat = prefs.getBoolean("use_24h", false),
            muezzinId = prefs.getString("muezzin_id", "alafasy") ?: "alafasy",
            autoAdhanEnabled = prefs.getBoolean("auto_adhan", true),
            adhanVolumePercent = prefs.getInt("adhan_volume", 85),
            adhkarBubbleEnabled = prefs.getBoolean("adhkar_bubble", true),
            qariId = prefs.getString("qari_id", "ar.alafasy") ?: "ar.alafasy",
            mushafEditionId = prefs.getString("mushaf_edition", MushafEdition.MADANI_ADAPTIVE.id)
                ?: MushafEdition.MADANI_ADAPTIVE.id,
            currentPage = prefs.getInt("current_page", 1).coerceIn(1, 604),
            bookmarkPage = prefs.getInt("bookmark_page", 1).coerceIn(1, 604),
            themePresetId = prefs.getString("theme_preset", AppThemePreset.EMERALD.id)
                ?: AppThemePreset.EMERALD.id,
            patternStyleId = prefs.getString("pattern_style", IslamicPatternStyle.EIGHT_POINT_STAR.id)
                ?: IslamicPatternStyle.EIGHT_POINT_STAR.id,
            isDarkMode = prefs.getBoolean("dark_mode", false),
            tasbihPhrase = prefs.getString("tasbih_phrase", NusukCatalog.tasbihPhrases.first())
                ?: NusukCatalog.tasbihPhrases.first(),
            tasbihCount = prefs.getInt("tasbih_count", 0),
            firstLaunchPermissionsAsked = prefs.getBoolean("first_launch_perms_asked", false)
        )
    }

    fun update(transform: (NusukSettingsSnapshot) -> NusukSettingsSnapshot): NusukSettingsSnapshot {
        val next = transform(load())
        prefs.edit()
            .putString("city_id", next.cityId)
            .putString("city_name_ar", next.cityNameAr)
            .putLong("lat_bits", java.lang.Double.doubleToRawLongBits(next.latitude))
            .putLong("lon_bits", java.lang.Double.doubleToRawLongBits(next.longitude))
            .putInt("method_id", next.methodId)
            .putBoolean("is_gps_active", next.isGpsActive)
            .putBoolean("use_24h", next.use24HourFormat)
            .putString("muezzin_id", next.muezzinId)
            .putBoolean("auto_adhan", next.autoAdhanEnabled)
            .putInt("adhan_volume", next.adhanVolumePercent)
            .putBoolean("adhkar_bubble", next.adhkarBubbleEnabled)
            .putString("qari_id", next.qariId)
            .putString("mushaf_edition", next.mushafEditionId)
            .putInt("current_page", next.currentPage)
            .putInt("bookmark_page", next.bookmarkPage)
            .putString("theme_preset", next.themePresetId)
            .putString("pattern_style", next.patternStyleId)
            .putBoolean("dark_mode", next.isDarkMode)
            .putString("tasbih_phrase", next.tasbihPhrase)
            .putInt("tasbih_count", next.tasbihCount)
            .putBoolean("first_launch_perms_asked", next.firstLaunchPermissionsAsked)
            .apply()
        return next
    }

    fun saveCachedTimings(
        timings: Map<PrayerKey, String>,
        hijriDay: String,
        hijriMonth: String,
        hijriYear: String,
        weekdayAr: String,
        gregorianDate: String
    ) {
        val json = JSONObject().apply {
            timings.forEach { (k, v) -> put(k.apiKey, v) }
            put("hijri_day", hijriDay)
            put("hijri_month", hijriMonth)
            put("hijri_year", hijriYear)
            put("weekday_ar", weekdayAr)
            put("gregorian_date", gregorianDate)
        }
        prefs.edit().putString("cached_timings_json", json.toString()).apply()
    }

    fun loadCachedTimings(): CachedTimings? {
        val raw = prefs.getString("cached_timings_json", null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val map = mutableMapOf<PrayerKey, String>()
            PrayerKey.entries.forEach { key ->
                val t = json.optString(key.apiKey, "")
                if (t.isNotBlank()) map[key] = t
            }
            if (map.size < 5) return null
            CachedTimings(
                timings = map,
                hijriDay = json.optString("hijri_day", ""),
                hijriMonth = json.optString("hijri_month", ""),
                hijriYear = json.optString("hijri_year", ""),
                weekdayAr = json.optString("weekday_ar", ""),
                gregorianDate = json.optString("gregorian_date", "")
            )
        }.getOrNull()
    }
}

data class CachedTimings(
    val timings: Map<PrayerKey, String>,
    val hijriDay: String,
    val hijriMonth: String,
    val hijriYear: String,
    val weekdayAr: String,
    val gregorianDate: String
)

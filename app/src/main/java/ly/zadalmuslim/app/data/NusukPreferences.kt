package ly.zadalmuslim.app.data

import android.content.Context
import android.content.SharedPreferences
import ly.zadalmuslim.app.model.AdhanLogEntry
import ly.zadalmuslim.app.model.AppThemePreset
import ly.zadalmuslim.app.model.IslamicPatternStyle
import ly.zadalmuslim.app.model.MushafEdition
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.model.PrayerKey
import org.json.JSONArray
import org.json.JSONObject

import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class NusukSettingsSnapshot(
    val cityId: String = "tripoli",
    val cityNameAr: String = "طرابلس",
    val latitude: Double = 32.8872,
    val longitude: Double = 13.1913,
    val timeZoneId: String = TimeZone.getDefault().id,
    val methodId: Int = 5,
    val asrSchool: Int = 0,
    val hijriOffsetDays: Int = 0,
    val isGpsActive: Boolean = false,
    val use24HourFormat: Boolean = false,
    val muezzinId: String = "system_alarm",
    val autoAdhanEnabled: Boolean = true,
    val adhanVolumePercent: Int = 85,
    val adhkarBubbleEnabled: Boolean = true,
    val prayerAdhanEnabledMap: Map<PrayerKey, Boolean> = PrayerKey.entries
        .filter { it.hasAdhan }
        .associateWith { true },
    val prayerTimeOffsets: Map<PrayerKey, Int> = PrayerKey.entries.associateWith { 0 },
    val prayerPreReminderMinutes: Int = 10,
    val fridayKahfReminderEnabled: Boolean = true,
    val khatmahTargetDays: Int = 30,
    val khatmahReadTodayPages: Int = 0,
    val khatmahCompletedTotal: Int = 0,
    val completedPrayersToday: Set<PrayerKey> = emptySet(),
    val qariId: String = "ar.alafasy",
    val mushafEditionId: String = MushafEdition.MADANI_ADAPTIVE.id,
    val currentPage: Int = 1,
    val bookmarkPage: Int = 1,
    val themePresetId: String = AppThemePreset.EMERALD.id,
    val patternStyleId: String = IslamicPatternStyle.EIGHT_POINT_STAR.id,
    val isDarkMode: Boolean = false,
    val tasbihPhrase: String = NusukCatalog.tasbihPhrases.first(),
    val tasbihCount: Int = 0,
    val tasbihTotalCount: Long = 0L,
    val tasbihTargetCount: Int = 33,
    val tasbihCyclesCount: Int = 0,
    val tasbihVibrateOnTap: Boolean = true,
    val tasbihVibrateOnTarget: Boolean = true,
    val firstLaunchPermissionsAsked: Boolean = false,
    val downloadOnWifiOnly: Boolean = true,
    val quranFontSizeSp: Int = 22,
    val quranFontFamilyId: String = "amiri"
) {
    fun resolvedTimeZone(): TimeZone = resolveValidTimeZone(timeZoneId)

    fun isPrayerAdhanEnabled(key: PrayerKey): Boolean =
        key.hasAdhan && (prayerAdhanEnabledMap[key] ?: true)

    fun prayerOffsetMinutes(key: PrayerKey): Int =
        (prayerTimeOffsets[key] ?: 0).coerceIn(-60, 60)

    val khatmahDailyTargetPages: Int
        get() = ((604 + khatmahTargetDays - 1) / khatmahTargetDays.coerceAtLeast(1)).coerceAtLeast(1)

    companion object {
        private val VALID_TIME_ZONE_IDS: Set<String> by lazy { TimeZone.getAvailableIDs().toSet() }

        fun isValidTimeZoneId(id: String?): Boolean =
            !id.isNullOrBlank() && VALID_TIME_ZONE_IDS.contains(id.trim())

        fun resolveValidTimeZone(id: String?): TimeZone {
            val trimmed = id?.trim().orEmpty()
            return if (isValidTimeZoneId(trimmed)) TimeZone.getTimeZone(trimmed) else TimeZone.getDefault()
        }
    }
}

class NusukPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("nusuk_prefs", Context.MODE_PRIVATE)

    private fun dateKey(
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        this.timeZone = timeZone
    }.format(Date(nowMillis))

    private fun todayKey(timeZone: TimeZone = TimeZone.getDefault()): String = dateKey(timeZone = timeZone)

    fun load(): NusukSettingsSnapshot {
        val rawTzId = prefs.getString("time_zone_id", null)
        val effectiveTzId = rawTzId
            ?.takeIf { NusukSettingsSnapshot.isValidTimeZoneId(it) }
            ?.trim()
            ?: TimeZone.getDefault().id
        val today = todayKey(TimeZone.getTimeZone(effectiveTzId))
        val perPrayerMap = PrayerKey.entries
            .filter { it.hasAdhan }
            .associateWith { key ->
                prefs.getBoolean("prayer_adhan_${key.name}", true)
            }
        val offsetsMap = PrayerKey.entries.associateWith { key ->
            prefs.getInt("prayer_offset_${key.name}", 0).coerceIn(-60, 60)
        }

        val savedTrackerDate = prefs.getString("prayer_tracker_date", "")
        val completedToday = if (savedTrackerDate == today) {
            val raw = prefs.getString("prayer_tracker_completed", "") ?: ""
            raw.split(",")
                .mapNotNull { name -> PrayerKey.entries.firstOrNull { it.name == name } }
                .toSet()
        } else {
            emptySet()
        }

        val savedKhatmahDate = prefs.getString("khatmah_today_date", "")
        val readTodayPages = if (savedKhatmahDate == today) {
            prefs.getInt("khatmah_read_today", 0).coerceAtLeast(0)
        } else {
            0
        }

        return NusukSettingsSnapshot(
            cityId = prefs.getString("city_id", "tripoli") ?: "tripoli",
            cityNameAr = prefs.getString("city_name_ar", "طرابلس") ?: "طرابلس",
            latitude = Double.fromBits(prefs.getLong("lat_bits", java.lang.Double.doubleToRawLongBits(32.8872))),
            longitude = Double.fromBits(prefs.getLong("lon_bits", java.lang.Double.doubleToRawLongBits(13.1913))),
            timeZoneId = effectiveTzId,
            methodId = prefs.getInt("method_id", 5),
            asrSchool = prefs.getInt("asr_school", 0).coerceIn(0, 1),
            hijriOffsetDays = prefs.getInt("hijri_offset_days", 0).coerceIn(-2, 2),
            isGpsActive = prefs.getBoolean("is_gps_active", false),
            use24HourFormat = prefs.getBoolean("use_24h", false),
            muezzinId = prefs.getString("muezzin_id", "system_alarm") ?: "system_alarm",
            autoAdhanEnabled = prefs.getBoolean("auto_adhan", true),
            adhanVolumePercent = prefs.getInt("adhan_volume", 85),
            adhkarBubbleEnabled = prefs.getBoolean("adhkar_bubble", true),
            prayerAdhanEnabledMap = perPrayerMap,
            prayerTimeOffsets = offsetsMap,
            prayerPreReminderMinutes = prefs.getInt("prayer_pre_reminder_min", 10),
            fridayKahfReminderEnabled = prefs.getBoolean("friday_kahf_reminder", true),
            khatmahTargetDays = prefs.getInt("khatmah_target_days", 30).coerceIn(7, 365),
            khatmahReadTodayPages = readTodayPages,
            khatmahCompletedTotal = prefs.getInt("khatmah_completed_total", 0).coerceIn(0, 604),
            completedPrayersToday = completedToday,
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
            tasbihCount = prefs.getInt("tasbih_count", 0).coerceAtLeast(0),
            tasbihTotalCount = prefs.getLong("tasbih_total_count", 0L).coerceAtLeast(0L),
            tasbihTargetCount = prefs.getInt("tasbih_target_count", 33).coerceIn(0, 100000),
            tasbihCyclesCount = prefs.getInt("tasbih_cycles_count", 0).coerceAtLeast(0),
            tasbihVibrateOnTap = prefs.getBoolean("tasbih_vibrate_tap", true),
            tasbihVibrateOnTarget = prefs.getBoolean("tasbih_vibrate_target", true),
            firstLaunchPermissionsAsked = prefs.getBoolean("first_launch_perms_asked", false),
            downloadOnWifiOnly = prefs.getBoolean("download_on_wifi_only", true),
            quranFontSizeSp = prefs.getInt("quran_font_size_sp", 22).coerceIn(16, 40),
            quranFontFamilyId = prefs.getString("quran_font_family_id", "amiri") ?: "amiri"
        )
    }

    fun update(transform: (NusukSettingsSnapshot) -> NusukSettingsSnapshot): NusukSettingsSnapshot {
        val next = transform(load())
        val effectiveTz = next.resolvedTimeZone()
        val today = todayKey(effectiveTz)
        val editor = prefs.edit()
            .putString("city_id", next.cityId)
            .putString("city_name_ar", next.cityNameAr)
            .putLong("lat_bits", java.lang.Double.doubleToRawLongBits(next.latitude))
            .putLong("lon_bits", java.lang.Double.doubleToRawLongBits(next.longitude))
            .putString("time_zone_id", effectiveTz.id)
            .putInt("method_id", next.methodId)
            .putInt("asr_school", next.asrSchool.coerceIn(0, 1))
            .putInt("hijri_offset_days", next.hijriOffsetDays.coerceIn(-2, 2))
            .putBoolean("is_gps_active", next.isGpsActive)
            .putBoolean("use_24h", next.use24HourFormat)
            .putString("muezzin_id", next.muezzinId)
            .putBoolean("auto_adhan", next.autoAdhanEnabled)
            .putInt("adhan_volume", next.adhanVolumePercent)
            .putBoolean("adhkar_bubble", next.adhkarBubbleEnabled)
            .putInt("prayer_pre_reminder_min", next.prayerPreReminderMinutes)
            .putBoolean("friday_kahf_reminder", next.fridayKahfReminderEnabled)
            .putInt("khatmah_target_days", next.khatmahTargetDays.coerceIn(7, 365))
            .putString("khatmah_today_date", today)
            .putInt("khatmah_read_today", next.khatmahReadTodayPages.coerceAtLeast(0))
            .putInt("khatmah_completed_total", next.khatmahCompletedTotal.coerceIn(0, 604))
            .putString("prayer_tracker_date", today)
            .putString(
                "prayer_tracker_completed",
                next.completedPrayersToday.joinToString(",") { it.name }
            )
            .putString("qari_id", next.qariId)
            .putString("mushaf_edition", next.mushafEditionId)
            .putInt("current_page", next.currentPage)
            .putInt("bookmark_page", next.bookmarkPage)
            .putString("theme_preset", next.themePresetId)
            .putString("pattern_style", next.patternStyleId)
            .putBoolean("dark_mode", next.isDarkMode)
            .putString("tasbih_phrase", next.tasbihPhrase)
            .putInt("tasbih_count", next.tasbihCount.coerceAtLeast(0))
            .putLong("tasbih_total_count", next.tasbihTotalCount.coerceAtLeast(0L))
            .putInt("tasbih_target_count", next.tasbihTargetCount.coerceIn(0, 100000))
            .putInt("tasbih_cycles_count", next.tasbihCyclesCount.coerceAtLeast(0))
            .putBoolean("tasbih_vibrate_tap", next.tasbihVibrateOnTap)
            .putBoolean("tasbih_vibrate_target", next.tasbihVibrateOnTarget)
            .putBoolean("first_launch_perms_asked", next.firstLaunchPermissionsAsked)
            .putBoolean("download_on_wifi_only", next.downloadOnWifiOnly)
            .putInt("quran_font_size_sp", next.quranFontSizeSp.coerceIn(16, 40))
            .putString("quran_font_family_id", next.quranFontFamilyId)

        PrayerKey.entries.filter { it.hasAdhan }.forEach { key ->
            editor.putBoolean("prayer_adhan_${key.name}", next.prayerAdhanEnabledMap[key] ?: true)
        }
        PrayerKey.entries.forEach { key ->
            editor.putInt("prayer_offset_${key.name}", (next.prayerTimeOffsets[key] ?: 0).coerceIn(-60, 60))
        }
        editor.apply()
        return next
    }

    fun saveCachedTimings(
        timings: Map<PrayerKey, String>,
        hijriDay: String,
        hijriMonth: String,
        hijriYear: String,
        weekdayAr: String,
        gregorianDate: String,
        hijriMonthNumber: Int = 0,
        methodId: Int = -1,
        asrSchool: Int = -1,
        latitude: Double = Double.NaN,
        longitude: Double = Double.NaN,
        prayerTimeOffsets: Map<PrayerKey, Int> = PrayerKey.entries.associateWith { 0 },
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ) {
        val today = dateKey(nowMillis, timeZone)
        val offsetsJson = JSONObject().apply {
            PrayerKey.entries.forEach { key ->
                put(key.name, (prayerTimeOffsets[key] ?: 0).coerceIn(-60, 60))
            }
        }
        val json = JSONObject().apply {
            timings.forEach { (k, v) -> put(k.apiKey, v) }
            put("cached_date", today)
            put("timezone_id", timeZone.id)
            put("last_updated_millis", nowMillis)
            put("hijri_day", hijriDay)
            put("hijri_month", hijriMonth)
            put("hijri_month_number", hijriMonthNumber)
            put("hijri_year", hijriYear)
            put("weekday_ar", weekdayAr)
            put("gregorian_date", gregorianDate)
            put("method_id", methodId)
            put("asr_school", asrSchool)
            put("prayer_offsets", offsetsJson)
            if (!latitude.isNaN()) put("latitude", latitude)
            if (!longitude.isNaN()) put("longitude", longitude)
        }
        prefs.edit().putString("cached_timings_json", json.toString()).apply()
    }

    fun loadCachedTimings(
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): CachedTimings? {
        val raw = prefs.getString("cached_timings_json", null) ?: return null
        val today = dateKey(nowMillis, timeZone)
        return runCatching {
            val json = JSONObject(raw)
            val map = mutableMapOf<PrayerKey, String>()
            PrayerKey.entries.forEach { key ->
                val t = json.optString(key.apiKey, "")
                if (t.isNotBlank()) map[key] = t
            }
            if (map.size < 5) return null
            val savedDate = json.optString("cached_date", "")
            val offsetsJson = json.optJSONObject("prayer_offsets")
            val parsedOffsets = PrayerKey.entries.associateWith { key ->
                (offsetsJson?.optInt(key.name, 0) ?: 0).coerceIn(-60, 60)
            }
            CachedTimings(
                timings = map,
                cachedDate = savedDate,
                timeZoneId = json.optString("timezone_id", ""),
                isToday = savedDate.isNotBlank() && savedDate == today,
                lastUpdatedMillis = json.optLong("last_updated_millis", 0L),
                hijriDay = json.optString("hijri_day", ""),
                hijriMonth = json.optString("hijri_month", ""),
                hijriMonthNumber = json.optInt("hijri_month_number", 0),
                hijriYear = json.optString("hijri_year", ""),
                weekdayAr = json.optString("weekday_ar", ""),
                gregorianDate = json.optString("gregorian_date", ""),
                methodId = json.optInt("method_id", -1),
                asrSchool = json.optInt("asr_school", -1),
                latitude = json.optDouble("latitude", Double.NaN),
                longitude = json.optDouble("longitude", Double.NaN),
                prayerTimeOffsets = parsedOffsets
            )
        }.getOrNull()
    }

    fun clearCachedTimings() {
        prefs.edit().remove("cached_timings_json").apply()
    }

    fun setPendingAdhkarBubble(category: String, triggerTimeMillis: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putString("pending_adhkar_bubble_cat", category)
            .putLong("pending_adhkar_bubble_ts", triggerTimeMillis)
            .apply()
    }

    fun getPendingAdhkarBubbleCategory(
        nowMillis: Long = System.currentTimeMillis(),
        maxAgeMillis: Long = 8L * 60L * 60L * 1000L
    ): String? {
        val cat = prefs.getString("pending_adhkar_bubble_cat", null) ?: return null
        val ts = prefs.getLong("pending_adhkar_bubble_ts", 0L)
        if (ts <= 0L || nowMillis - ts > maxAgeMillis) {
            clearPendingAdhkarBubble()
            return null
        }
        return cat
    }

    fun clearPendingAdhkarBubble() {
        prefs.edit()
            .remove("pending_adhkar_bubble_cat")
            .remove("pending_adhkar_bubble_ts")
            .apply()
    }

    fun saveLastAlarmScheduleInfo(summary: String) {
        prefs.edit().putString("diag_last_schedule_info", summary).apply()
    }

    fun loadLastAlarmScheduleInfo(): String =
        prefs.getString("diag_last_schedule_info", "") ?: ""

    fun saveLastAlarmFiredInfo(summary: String) {
        prefs.edit().putString("diag_last_fired_info", summary).apply()
    }

    fun loadLastAlarmFiredInfo(): String =
        prefs.getString("diag_last_fired_info", "") ?: ""

    fun recordAdhanScheduled(entry: AdhanLogEntry) {
        synchronized(LOG_LOCK) {
            val current = loadAdhanLogsInternal().toMutableList()
            val idx = current.indexOfFirst { it.id == entry.id }
            if (idx >= 0) {
                val existing = current[idx]
                current[idx] = existing.copy(
                    scheduledAtMillis = entry.scheduledAtMillis,
                    audioStatus = existing.audioStatus ?: entry.audioStatus
                )
            } else {
                current.add(0, entry)
            }
            saveAdhanLogsInternal(current)
        }
    }

    fun recordAdhanFired(
        id: String,
        prayerKey: String,
        prayerNameAr: String,
        isTest: Boolean,
        scheduledAtMillis: Long,
        firedAtMillis: Long,
        error: String? = null
    ) {
        synchronized(LOG_LOCK) {
            val current = loadAdhanLogsInternal().toMutableList()
            val idx = current.indexOfFirst { it.id == id }
            if (idx >= 0) {
                val existing = current[idx]
                current[idx] = existing.copy(
                    firedAtMillis = firedAtMillis,
                    error = error ?: existing.error
                )
            } else {
                current.add(
                    0,
                    AdhanLogEntry(
                        id = id,
                        prayerKey = prayerKey,
                        prayerNameAr = prayerNameAr,
                        isTest = isTest,
                        scheduledAtMillis = scheduledAtMillis,
                        firedAtMillis = firedAtMillis,
                        error = error
                    )
                )
            }
            saveAdhanLogsInternal(current)
        }
    }

    fun recordAdhanAudioOutcome(
        id: String,
        prayerKey: String,
        prayerNameAr: String,
        isTest: Boolean,
        scheduledAtMillis: Long,
        audioStatus: String?,
        error: String?
    ) {
        synchronized(LOG_LOCK) {
            val current = loadAdhanLogsInternal().toMutableList()
            val idx = current.indexOfFirst { it.id == id }
            if (idx >= 0) {
                val existing = current[idx]
                current[idx] = existing.copy(
                    audioStatus = audioStatus ?: existing.audioStatus,
                    error = error ?: existing.error
                )
            } else {
                current.add(
                    0,
                    AdhanLogEntry(
                        id = id,
                        prayerKey = prayerKey,
                        prayerNameAr = prayerNameAr,
                        isTest = isTest,
                        scheduledAtMillis = scheduledAtMillis,
                        firedAtMillis = System.currentTimeMillis(),
                        audioStatus = audioStatus,
                        error = error
                    )
                )
            }
            saveAdhanLogsInternal(current)
        }
    }

    fun loadAdhanLogs(): List<AdhanLogEntry> = synchronized(LOG_LOCK) {
        loadAdhanLogsInternal()
    }

    fun clearAdhanLogs() {
        synchronized(LOG_LOCK) {
            prefs.edit().remove("adhan_execution_logs_json").apply()
        }
    }

    private fun loadAdhanLogsInternal(): List<AdhanLogEntry> {
        val raw = prefs.getString("adhan_execution_logs_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "")
                    if (id.isBlank()) continue
                    add(
                        AdhanLogEntry(
                            id = id,
                            prayerKey = obj.optString("prayer_key", ""),
                            prayerNameAr = obj.optString("prayer_name_ar", ""),
                            isTest = obj.optBoolean("is_test", false),
                            scheduledAtMillis = obj.optLong("scheduled_at", 0L),
                            firedAtMillis = obj.optLong("fired_at", 0L).takeIf { it > 0L },
                            audioStatus = obj.optString("audio_status", "").takeIf { it.isNotBlank() },
                            error = obj.optString("error", "").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveAdhanLogsInternal(entries: List<AdhanLogEntry>) {
        val trimmed = entries
            .sortedWith(
                compareByDescending<AdhanLogEntry> { it.firedAtMillis ?: 0L }
                    .thenByDescending { it.scheduledAtMillis }
            )
            .take(MAX_ADHAN_LOGS)
        val arr = JSONArray()
        trimmed.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("prayer_key", e.prayerKey)
                    put("prayer_name_ar", e.prayerNameAr)
                    put("is_test", e.isTest)
                    put("scheduled_at", e.scheduledAtMillis)
                    if (e.firedAtMillis != null) put("fired_at", e.firedAtMillis)
                    if (e.audioStatus != null) put("audio_status", e.audioStatus)
                    if (e.error != null) put("error", e.error)
                }
            )
        }
        prefs.edit().putString("adhan_execution_logs_json", arr.toString()).apply()
    }

    /**
     * Persistent deduplication guard to prevent duplicate AlarmReceiver deliveries
     * for the same alarm identifier inside [windowMs].
     * Returns true if this delivery is fresh and was recorded; false if it is a duplicate.
     */
    fun tryClaimAlarmDelivery(
        dedupKey: String,
        nowMillis: Long = System.currentTimeMillis(),
        windowMs: Long = 120_000L
    ): Boolean {
        if (dedupKey.isBlank()) return true
        synchronized(DEDUP_LOCK) {
            val raw = prefs.getString("alarm_dedup_entries_json", null)
            val pruned = JSONObject()
            var alreadyFired = false
            if (!raw.isNullOrBlank()) {
                runCatching {
                    val existing = JSONObject(raw)
                    val keys = existing.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val ts = existing.optLong(k, 0L)
                        if (ts > 0L && nowMillis - ts in 0L..windowMs) {
                            pruned.put(k, ts)
                            if (k == dedupKey) alreadyFired = true
                        }
                    }
                }
            }
            if (alreadyFired) return false
            pruned.put(dedupKey, nowMillis)
            prefs.edit().putString("alarm_dedup_entries_json", pruned.toString()).commit()
            return true
        }
    }

    fun saveDiagnosticAdhanTestState(state: DiagnosticAdhanTestState) {
        prefs.edit()
            .putBoolean("diag_test_enabled", state.testEnabled)
            .putBoolean("diag_test_mode_enabled", state.diagnosticModeEnabled)
            .putLong("diag_test_start_time", state.testStartTime)
            .putInt("diag_test_next_prayer_index", state.nextPrayerIndex.coerceAtLeast(0))
            .putInt("diag_test_remaining_prayers", state.remainingTestPrayers.coerceAtLeast(0))
            .putLong("diag_test_interval_millis", state.testIntervalMillis.coerceAtLeast(0L))
            .commit()
    }

    fun loadDiagnosticAdhanTestState(): DiagnosticAdhanTestState =
        DiagnosticAdhanTestState(
            testEnabled = prefs.getBoolean("diag_test_enabled", false),
            testStartTime = prefs.getLong("diag_test_start_time", 0L),
            nextPrayerIndex = prefs.getInt("diag_test_next_prayer_index", 0),
            remainingTestPrayers = prefs.getInt("diag_test_remaining_prayers", 0),
            testIntervalMillis = prefs.getLong("diag_test_interval_millis", 2L * 60_000L),
            diagnosticModeEnabled = prefs.getBoolean("diag_test_mode_enabled", false)
        )

    fun clearDiagnosticAdhanTestState() {
        prefs.edit()
            .remove("diag_test_enabled")
            .remove("diag_test_mode_enabled")
            .remove("diag_test_start_time")
            .remove("diag_test_next_prayer_index")
            .remove("diag_test_remaining_prayers")
            .remove("diag_test_interval_millis")
            .commit()
    }

    fun diagnosticChangesFlow(): Flow<String> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_ADHAN_LOGS || key == KEY_DIAG_LAST_FIRED || key == KEY_DIAG_LAST_SCHEDULE) {
                trySend(key)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    companion object {
        const val MAX_ADHAN_LOGS = 200
        const val KEY_ADHAN_LOGS = "adhan_execution_logs_json"
        const val KEY_DIAG_LAST_FIRED = "diag_last_fired_info"
        const val KEY_DIAG_LAST_SCHEDULE = "diag_last_schedule_info"
        private val LOG_LOCK = Any()
        private val DEDUP_LOCK = Any()
    }
}

data class DiagnosticAdhanTestState(
    val testEnabled: Boolean = false,
    val testStartTime: Long = 0L,
    val nextPrayerIndex: Int = 0,
    val remainingTestPrayers: Int = 0,
    val testIntervalMillis: Long = 2L * 60_000L,
    val diagnosticModeEnabled: Boolean = false
)

data class CachedTimings(
    val timings: Map<PrayerKey, String>,
    val cachedDate: String = "",
    val timeZoneId: String = "",
    val isToday: Boolean = false,
    val lastUpdatedMillis: Long = 0L,
    val hijriDay: String,
    val hijriMonth: String,
    val hijriMonthNumber: Int = 0,
    val hijriYear: String,
    val weekdayAr: String,
    val gregorianDate: String,
    val methodId: Int = -1,
    val asrSchool: Int = -1,
    val latitude: Double = Double.NaN,
    val longitude: Double = Double.NaN,
    val prayerTimeOffsets: Map<PrayerKey, Int> = PrayerKey.entries.associateWith { 0 }
) {
    fun matches(
        settings: NusukSettingsSnapshot,
        currentTimeZoneId: String = settings.resolvedTimeZone().id,
        expectedDate: String? = null
    ): Boolean {
        if (cachedDate.isBlank() || !isToday) return false
        if (lastUpdatedMillis <= 0L) return false
        if (expectedDate != null && cachedDate != expectedDate) return false
        if (timeZoneId.isBlank() || timeZoneId != currentTimeZoneId) return false
        if (methodId != settings.methodId || asrSchool != settings.asrSchool) return false
        if (latitude.isNaN() || longitude.isNaN()) return false
        if (kotlin.math.abs(latitude - settings.latitude) > 0.01) return false
        if (kotlin.math.abs(longitude - settings.longitude) > 0.01) return false
        PrayerKey.entries.forEach { key ->
            val cachedOffset = (prayerTimeOffsets[key] ?: 0).coerceIn(-60, 60)
            val currentOffset = settings.prayerOffsetMinutes(key)
            if (cachedOffset != currentOffset) return false
        }
        return true
    }
}

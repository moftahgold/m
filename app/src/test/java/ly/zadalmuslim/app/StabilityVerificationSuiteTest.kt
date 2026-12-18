package ly.zadalmuslim.app

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.nativealarm.AlarmReceiver
import ly.zadalmuslim.app.nativealarm.AlarmScheduler
import ly.zadalmuslim.app.nativealarm.BootReceiver
import ly.zadalmuslim.app.network.IslamicRepository
import ly.zadalmuslim.app.util.OfflinePrayerCalculator
import ly.zadalmuslim.app.util.PrayerTimeFormatter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StabilityVerificationSuiteTest {

    private lateinit var appContext: Application
    private lateinit var prefs: NusukPreferences
    private lateinit var originalTimeZone: TimeZone

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        prefs = NusukPreferences(appContext)
        originalTimeZone = TimeZone.getDefault()
        prefs.clearCachedTimings()
        prefs.clearAdhanLogs()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(appContext).grantPermissions(
            android.Manifest.permission.SCHEDULE_EXACT_ALARM,
            android.Manifest.permission.POST_NOTIFICATIONS
        )
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(originalTimeZone)
    }

    private fun parseMinutes(hhMm: String): Int {
        val parts = hhMm.split(":")
        assertEquals("Expected HH:mm format but got $hhMm", 2, parts.size)
        val h = parts[0].toInt()
        val m = parts[1].toInt()
        assertTrue("Hour out of range: $hhMm", h in 0..23)
        assertTrue("Minute out of range: $hhMm", m in 0..59)
        return h * 60 + m
    }

    private fun assertChronologicalOrder(timings: Map<PrayerKey, String>, label: String) {
        assertEquals("$label must contain all 6 entries", 6, timings.size)
        val ordered = PrayerKey.entries.map { parseMinutes(timings.getValue(it)) }
        for (i in 0 until ordered.lastIndex) {
            assertTrue(
                "$label order violated: ${PrayerKey.entries[i]}=${timings[PrayerKey.entries[i]]} >= ${PrayerKey.entries[i + 1]}=${timings[PrayerKey.entries[i + 1]]}",
                ordered[i] < ordered[i + 1]
            )
        }
    }

    @Test
    fun presetCitiesHaveValidIanaTimeZones() {
        val valid = TimeZone.getAvailableIDs().toSet()
        listOf("tripoli", "riyadh", "cairo", "london").forEach { id ->
            val city = NusukCatalog.cities.first { it.id == id }
            assertTrue("City $id must have valid IANA timezone, got '${city.timeZoneId}'", valid.contains(city.timeZoneId))
        }
        assertEquals("Africa/Tripoli", NusukCatalog.cities.first { it.id == "tripoli" }.timeZoneId)
        assertEquals("Asia/Riyadh", NusukCatalog.cities.first { it.id == "riyadh" }.timeZoneId)
        assertEquals("Africa/Cairo", NusukCatalog.cities.first { it.id == "cairo" }.timeZoneId)
        assertEquals("Europe/London", NusukCatalog.cities.first { it.id == "london" }.timeZoneId)
    }

    @Test
    fun timezoneClockAndScheduleUseExplicitLocationTimeZone() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        val utcInstant = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.DECEMBER, 18, 10, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val tripoliClock = PrayerTimeFormatter.formatClock(utcInstant, true, TimeZone.getTimeZone("Africa/Tripoli"))
        val riyadhClock = PrayerTimeFormatter.formatClock(utcInstant, true, TimeZone.getTimeZone("Asia/Riyadh"))
        val cairoClock = PrayerTimeFormatter.formatClock(utcInstant, true, TimeZone.getTimeZone("Africa/Cairo"))
        val londonClock = PrayerTimeFormatter.formatClock(utcInstant, true, TimeZone.getTimeZone("Europe/London"))

        assertEquals("12:30:00", tripoliClock) // UTC+2
        assertEquals("13:30:00", riyadhClock)  // UTC+3
        assertEquals("12:30:00", cairoClock)   // UTC+2 in December
        assertEquals("10:30:00", londonClock)  // UTC+0 in December

        val timings = mapOf(
            PrayerKey.FAJR to "05:15",
            PrayerKey.SUNRISE to "06:45",
            PrayerKey.DHUHR to "12:00",
            PrayerKey.ASR to "15:00",
            PrayerKey.MAGHRIB to "17:15",
            PrayerKey.ISHA to "18:45"
        )
        // At 10:30 UTC -> Riyadh is 13:30 (next = ASR), London is 10:30 (next = DHUHR)
        val riyadhSched = PrayerTimeFormatter.computeSchedule(
            timings = timings,
            nowMillis = utcInstant,
            use24Hour = true,
            timeZone = TimeZone.getTimeZone("Asia/Riyadh")
        )
        val londonSched = PrayerTimeFormatter.computeSchedule(
            timings = timings,
            nowMillis = utcInstant,
            use24Hour = true,
            timeZone = TimeZone.getTimeZone("Europe/London")
        )
        assertEquals(PrayerKey.ASR.nameAr, riyadhSched.nextPrayerNameAr)
        assertEquals(PrayerKey.DHUHR.nameAr, londonSched.nextPrayerNameAr)
    }

    @Test
    fun offlineCalculatorProducesValidTimesForKeyCitiesAndHighLatitude() {
        val cities = listOf(
            Triple("Tripoli", 32.8872 to 13.1913, 5 to "Africa/Tripoli"),
            Triple("Riyadh", 24.7136 to 46.6753, 4 to "Asia/Riyadh"),
            Triple("Cairo", 30.0444 to 31.2357, 5 to "Africa/Cairo"),
            Triple("London-Winter", 51.5072 to -0.1276, 15 to "Europe/London"),
            Triple("Oslo-HighLat", 59.9139 to 10.7522, 3 to "Europe/Oslo")
        )
        cities.forEach { (name, coords, methodAndTz) ->
            val cal = Calendar.getInstance(TimeZone.getTimeZone(methodAndTz.second)).apply {
                set(2026, Calendar.DECEMBER, 21, 12, 0, 0)
            }
            val result = OfflinePrayerCalculator.calculateToday(
                latitude = coords.first,
                longitude = coords.second,
                methodId = methodAndTz.first,
                calendar = cal
            )
            assertChronologicalOrder(result, "$name winter")
        }

        // High latitude summer (June 21) in Oslo — sunset is ~22:44 so Isha legitimately wraps past midnight
        val osloSummerCal = Calendar.getInstance(TimeZone.getTimeZone("Europe/Oslo")).apply {
            set(2026, Calendar.JUNE, 21, 12, 0, 0)
        }
        val osloSummer = OfflinePrayerCalculator.calculateToday(59.9139, 10.7522, 3, osloSummerCal)
        assertEquals(6, osloSummer.size)
        val fajrM = parseMinutes(osloSummer.getValue(PrayerKey.FAJR))
        val sunriseM = parseMinutes(osloSummer.getValue(PrayerKey.SUNRISE))
        val dhuhrM = parseMinutes(osloSummer.getValue(PrayerKey.DHUHR))
        val asrM = parseMinutes(osloSummer.getValue(PrayerKey.ASR))
        val maghribM = parseMinutes(osloSummer.getValue(PrayerKey.MAGHRIB))
        val ishaM = parseMinutes(osloSummer.getValue(PrayerKey.ISHA))
        assertTrue("Oslo summer order Fajr < Sunrise < Dhuhr < Asr < Maghrib",
            fajrM < sunriseM && sunriseM < dhuhrM && dhuhrM < asrM && asrM < maghribM)
        val ishaGap = (ishaM - maghribM + 1440) % 1440
        assertTrue("Oslo summer Maghrib->Isha gap must be 15..240 min, got $ishaGap", ishaGap in 15..240)
    }

    @Test
    fun londonDstAndHanafiVsShafiiAreReflectedCorrectly() {
        val winterCal = Calendar.getInstance(TimeZone.getTimeZone("Europe/London")).apply {
            set(2026, Calendar.MARCH, 28, 12, 0, 0)
        }
        val summerCal = Calendar.getInstance(TimeZone.getTimeZone("Europe/London")).apply {
            set(2026, Calendar.MARCH, 30, 12, 0, 0)
        }
        val winter = OfflinePrayerCalculator.calculateToday(51.5072, -0.1276, 3, winterCal)
        val summer = OfflinePrayerCalculator.calculateToday(51.5072, -0.1276, 3, summerCal)
        assertChronologicalOrder(winter, "London pre-DST")
        assertChronologicalOrder(summer, "London post-DST")
        val dhuhrShift = parseMinutes(summer.getValue(PrayerKey.DHUHR)) - parseMinutes(winter.getValue(PrayerKey.DHUHR))
        assertTrue("Post-DST Dhuhr should jump ~60 min forward, got $dhuhrShift", dhuhrShift in 55..65)

        val shafii = OfflinePrayerCalculator.calculateToday(24.7136, 46.6753, 4, summerCal, asrSchool = 0)
        val hanafi = OfflinePrayerCalculator.calculateToday(24.7136, 46.6753, 4, summerCal, asrSchool = 1)
        assertTrue(
            "Hanafi Asr must be later than Shafi'i Asr",
            parseMinutes(hanafi.getValue(PrayerKey.ASR)) > parseMinutes(shafii.getValue(PrayerKey.ASR))
        )
    }

    @Test
    fun ummAlQuraUses120MinIshaInRamadanAnd90Outside() {
        val riyadhTz = TimeZone.getTimeZone("Asia/Riyadh")
        // 2026-03-01 is inside Ramadan 1447; 2026-12-18 is Jumada II 1448
        val ramadanCal = Calendar.getInstance(riyadhTz).apply { set(2026, Calendar.MARCH, 1, 12, 0, 0) }
        val nonRamadanCal = Calendar.getInstance(riyadhTz).apply { set(2026, Calendar.DECEMBER, 18, 12, 0, 0) }
        val ramadanTimes = OfflinePrayerCalculator.calculateToday(21.4225, 39.8262, 4, ramadanCal)
        val regularTimes = OfflinePrayerCalculator.calculateToday(21.4225, 39.8262, 4, nonRamadanCal)

        val ramadanDiff = (parseMinutes(ramadanTimes.getValue(PrayerKey.ISHA)) -
            parseMinutes(ramadanTimes.getValue(PrayerKey.MAGHRIB)) + 1440) % 1440
        val regularDiff = (parseMinutes(regularTimes.getValue(PrayerKey.ISHA)) -
            parseMinutes(regularTimes.getValue(PrayerKey.MAGHRIB)) + 1440) % 1440

        assertEquals("Umm Al-Qura Ramadan Isha gap", 120, ramadanDiff)
        assertEquals("Umm Al-Qura regular Isha gap", 90, regularDiff)
    }

    @Test
    fun midnightRolloverSelectsTomorrowFajr() {
        val tz = TimeZone.getTimeZone("Africa/Tripoli")
        val afterIsha = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 18, 23, 50, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val timings = mapOf(
            PrayerKey.FAJR to "06:10",
            PrayerKey.SUNRISE to "07:45",
            PrayerKey.DHUHR to "12:55",
            PrayerKey.ASR to "15:30",
            PrayerKey.MAGHRIB to "17:55",
            PrayerKey.ISHA to "19:20"
        )
        val sched = PrayerTimeFormatter.computeSchedule(timings, afterIsha, false, timeZone = tz)
        assertEquals(PrayerKey.FAJR.nameAr, sched.nextPrayerNameAr)
        assertTrue(sched.items.first { it.key == PrayerKey.FAJR }.remainingText.startsWith("غداً بعد"))
    }

    @Test
    fun cacheValidationRejectsTimezoneOffsetsMissingTimestampAndCoords() {
        val tz = TimeZone.getTimeZone("Africa/Tripoli")
        val now = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 18, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val sample = mapOf(
            PrayerKey.FAJR to "06:00",
            PrayerKey.SUNRISE to "07:30",
            PrayerKey.DHUHR to "12:50",
            PrayerKey.ASR to "15:30",
            PrayerKey.MAGHRIB to "17:50",
            PrayerKey.ISHA to "19:15"
        )
        val baseSettings = prefs.update {
            it.copy(
                cityId = "tripoli",
                latitude = 32.8872,
                longitude = 13.1913,
                timeZoneId = "Africa/Tripoli",
                methodId = 5,
                asrSchool = 0,
                prayerTimeOffsets = PrayerKey.entries.associateWith { 0 }
            )
        }
        prefs.saveCachedTimings(
            timings = sample,
            hijriDay = "9",
            hijriMonth = "جمادى الآخرة",
            hijriYear = "1448",
            weekdayAr = "الجمعة",
            gregorianDate = "2026-12-18",
            hijriMonthNumber = 6,
            methodId = 5,
            asrSchool = 0,
            latitude = 32.8872,
            longitude = 13.1913,
            prayerTimeOffsets = baseSettings.prayerTimeOffsets,
            nowMillis = now,
            timeZone = tz
        )

        val loaded = prefs.loadCachedTimings(nowMillis = now, timeZone = tz)
        assertNotNull(loaded)
        assertEquals(now, loaded!!.lastUpdatedMillis)
        assertTrue("Exact cache match should succeed", loaded.matches(baseSettings, "Africa/Tripoli"))

        // Timezone mismatch rejected
        assertFalse("Wrong timezone must fail", loaded.matches(baseSettings, "Asia/Riyadh"))
        // Blank timezone rejected
        assertFalse("Blank cached timezone must fail", loaded.copy(timeZoneId = "").matches(baseSettings, "Africa/Tripoli"))
        // NaN coordinates rejected
        assertFalse("NaN latitude must fail", loaded.copy(latitude = Double.NaN).matches(baseSettings, "Africa/Tripoli"))
        // Missing timestamp rejected
        assertFalse("Missing lastUpdatedMillis must fail", loaded.copy(lastUpdatedMillis = 0L).matches(baseSettings, "Africa/Tripoli"))
        // Offset change rejected
        val offsetSettings = baseSettings.copy(
            prayerTimeOffsets = baseSettings.prayerTimeOffsets.toMutableMap().apply { put(PrayerKey.FAJR, 5) }
        )
        assertFalse("Changed prayerTimeOffsets must invalidate cache", loaded.matches(offsetSettings, "Africa/Tripoli"))
        // Stale next day rejected
        val tomorrow = now + 86_400_000L
        val tomorrowLoaded = prefs.loadCachedTimings(nowMillis = tomorrow, timeZone = tz)!!
        assertFalse("Stale next-day cache must fail", tomorrowLoaded.matches(baseSettings, "Africa/Tripoli"))
    }

    @Test
    fun alarmDeduplicationBlocksDuplicateDeliveryAndAllowsDistinctAlarms() {
        val base = 1_766_000_000_000L
        assertTrue(prefs.tryClaimAlarmDelivery("real_MAGHRIB_2026-12-18_adhan", nowMillis = base))
        assertFalse(
            "Duplicate delivery inside window must be blocked",
            prefs.tryClaimAlarmDelivery("real_MAGHRIB_2026-12-18_adhan", nowMillis = base + 15_000L)
        )
        assertTrue(
            "Distinct alarm ID must be allowed",
            prefs.tryClaimAlarmDelivery("real_ISHA_2026-12-18_adhan", nowMillis = base + 15_000L)
        )
        assertTrue(
            "Same alarm ID after window expires must be allowed",
            prefs.tryClaimAlarmDelivery("real_MAGHRIB_2026-12-18_adhan", nowMillis = base + 130_000L)
        )
    }

    @Test
    fun rescheduleAllWithSystemClockUsesConfiguredTimeZoneAndNeverSchedulesSunrise() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        prefs.update {
            it.copy(
                cityId = "riyadh",
                cityNameAr = "الرياض",
                latitude = 24.7136,
                longitude = 46.6753,
                timeZoneId = "Asia/Riyadh",
                methodId = 4,
                autoAdhanEnabled = true,
                prayerAdhanEnabledMap = PrayerKey.entries.filter { k -> k.hasAdhan }.associateWith { true }
            )
        }
        AlarmScheduler.rescheduleAll(appContext)
        AlarmScheduler.rescheduleAll(appContext) // idempotency check

        val am = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val adhanAlarms = shadowOf(am).scheduledAlarms.mapNotNull { alarm ->
            val pi = alarm.operation ?: return@mapNotNull null
            val intent = shadowOf(pi).savedIntent
            if (intent.action != AlarmScheduler.ACTION_PRAYER_ADHAN) return@mapNotNull null
            Triple(
                intent.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY),
                intent.getStringExtra(AlarmScheduler.EXTRA_LOG_ID),
                shadowOf(pi).requestCode
            )
        }

        assertEquals("Idempotent reschedule must keep exactly 35 prayer alarms (5 x 7)", 35, adhanAlarms.size)
        assertTrue("Sunrise must never be scheduled", adhanAlarms.none { it.first == PrayerKey.SUNRISE.name })
        assertEquals("All 35 requestCodes must be unique", 35, adhanAlarms.map { it.third }.toSet().size)
        assertTrue(
            "All real logIds must include date and _adhan suffix",
            adhanAlarms.all { it.second?.matches(Regex("^real_[A-Z]+_\\d{4}-\\d{2}-\\d{2}_adhan$")) == true }
        )
    }

    @Test
    fun bootReceiverTimezoneChangeUpdatesGpsTimeZoneOnly() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/London"))
        // Manual city keeps its chosen timezone
        prefs.update { it.copy(cityId = "riyadh", timeZoneId = "Asia/Riyadh", isGpsActive = false) }
        BootReceiver().onReceive(appContext, Intent(Intent.ACTION_TIMEZONE_CHANGED))
        assertTrue(BootReceiver.awaitPendingWork())
        assertEquals("Asia/Riyadh", prefs.load().timeZoneId)

        // GPS mode follows new device timezone
        prefs.update { it.copy(cityId = "gps", timeZoneId = "Africa/Tripoli", isGpsActive = true) }
        BootReceiver().onReceive(appContext, Intent(Intent.ACTION_TIMEZONE_CHANGED))
        assertTrue(BootReceiver.awaitPendingWork())
        assertEquals("Europe/London", prefs.load().timeZoneId)
    }

    @Test
    fun parseCoordinatesValidatesBounds() {
        val valid = IslamicRepository.parseCoordinates("32.8872, 13.1913")
        assertNotNull(valid)
        assertEquals(32.8872, valid!!.first, 1e-4)
        assertEquals(13.1913, valid.second, 1e-4)
        assertNull(IslamicRepository.parseCoordinates("95.0, 13.0"))
        assertNull(IslamicRepository.parseCoordinates("32.0, 190.0"))
        assertNull(IslamicRepository.parseCoordinates("invalid"))
    }

    @Test
    fun alarmReceiverSuppressesDuplicateAdhanBroadcast() {
        val intent = Intent(appContext, AlarmReceiver::class.java).apply {
            action = AlarmScheduler.ACTION_PRAYER_ADHAN
            putExtra(AlarmScheduler.EXTRA_PRAYER_KEY, PrayerKey.MAGHRIB.name)
            putExtra(AlarmScheduler.EXTRA_IS_TEST, true)
            putExtra(AlarmScheduler.EXTRA_SCHEDULED_AT_MILLIS, System.currentTimeMillis())
            putExtra(AlarmScheduler.EXTRA_LOG_ID, "dup_test_maghrib_1")
        }
        val receiver = AlarmReceiver()
        receiver.onReceive(appContext, intent)
        val firstService = shadowOf(appContext).nextStartedService
        assertNotNull("First broadcast must start AdhanAlarmService", firstService)

        receiver.onReceive(appContext, intent)
        val secondService = shadowOf(appContext).nextStartedService
        assertNull("Duplicate broadcast with same logId must be ignored", secondService)
    }
}

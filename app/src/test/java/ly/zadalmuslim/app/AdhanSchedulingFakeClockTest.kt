package ly.zadalmuslim.app

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import androidx.test.core.app.ApplicationProvider
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.nativealarm.AdhanAlarmService
import ly.zadalmuslim.app.nativealarm.AlarmReceiver
import ly.zadalmuslim.app.nativealarm.AlarmScheduler
import ly.zadalmuslim.app.nativealarm.BootReceiver
import ly.zadalmuslim.app.nativealarm.SchedulerClock
import ly.zadalmuslim.app.util.AdhanAudioCache
import ly.zadalmuslim.app.util.OfflinePrayerCalculator
import ly.zadalmuslim.app.viewmodel.NusukViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdhanSchedulingFakeClockTest {

    private class FakeClock(
        var millis: Long,
        var zone: TimeZone
    ) : SchedulerClock {
        override fun nowMillis(): Long = millis
        override fun timeZone(): TimeZone = zone
    }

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
        prefs.update {
            it.copy(
                cityId = "tripoli",
                cityNameAr = "طرابلس",
                latitude = 32.8872,
                longitude = 13.1913,
                methodId = 5,
                asrSchool = 0,
                hijriOffsetDays = 0,
                autoAdhanEnabled = true,
                muezzinId = "system_alarm",
                prayerAdhanEnabledMap = PrayerKey.entries.filter { p -> p.hasAdhan }.associateWith { true },
                prayerTimeOffsets = PrayerKey.entries.associateWith { 0 }
            )
        }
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

    private fun calMillis(
        tz: TimeZone,
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int = 0
    ): Long = Calendar.getInstance(tz).apply {
        set(year, month, day, hour, minute, second)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun dateStr(millis: Long, tz: TimeZone): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = tz }.format(Date(millis))

    private fun scheduledAdhanAlarms(): List<Triple<PrayerKey, Int, Long>> {
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return shadowOf(alarmManager).scheduledAlarms.mapNotNull { alarm ->
            val pi = alarm.operation ?: return@mapNotNull null
            val shadowPi = shadowOf(pi)
            val intent = shadowPi.savedIntent
            if (intent.action != AlarmScheduler.ACTION_PRAYER_ADHAN) return@mapNotNull null
            val keyName = intent.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY) ?: return@mapNotNull null
            val key = PrayerKey.entries.firstOrNull { it.name == keyName } ?: return@mapNotNull null
            Triple(key, shadowPi.requestCode, alarm.triggerAtMs)
        }
    }

    @Test
    fun `all 5 prayers scheduled for 7 days with unique requestCodes`() {
        val tz = TimeZone.getTimeZone("Africa/Tripoli")
        val clock = FakeClock(calMillis(tz, 2026, Calendar.DECEMBER, 13, 0, 10), tz)

        AlarmScheduler.rescheduleAll(appContext, clock = clock)

        val adhans = scheduledAdhanAlarms()
        assertEquals("Must schedule 5 prayers x 7 days = 35 Adhan alarms", 35, adhans.size)

        val requestCodes = adhans.map { it.second }
        assertEquals("Every scheduled Adhan alarm must have a unique requestCode", 35, requestCodes.toSet().size)

        val expectedDates = (0 until 7).map { offset ->
            dateStr(clock.nowMillis() + offset * 86_400_000L, tz)
        }.toSet()

        PrayerKey.entries.filter { it.hasAdhan }.forEach { prayer ->
            val forPrayer = adhans.filter { it.first == prayer }.sortedBy { it.third }
            assertEquals("Prayer ${prayer.name} must have 7 alarms", 7, forPrayer.size)
            val prayerDates = forPrayer.map { dateStr(it.third, tz) }.toSet()
            assertEquals("Prayer ${prayer.name} must cover all 7 days", expectedDates, prayerDates)
        }

        assertTrue("SUNRISE must never have an Adhan alarm", adhans.none { it.first == PrayerKey.SUNRISE })
    }

    @Test
    fun `past times on current day are skipped while keeping 7 upcoming days`() {
        val tz = TimeZone.getTimeZone("Africa/Tripoli")
        // 16:00 is after Fajr, Dhuhr, Asr in Tripoli in December, and before Maghrib & Isha
        val clock = FakeClock(calMillis(tz, 2026, Calendar.DECEMBER, 13, 16, 0), tz)

        AlarmScheduler.rescheduleAll(appContext, clock = clock)

        val adhans = scheduledAdhanAlarms()
        assertEquals(35, adhans.size)
        assertTrue(
            "Every scheduled alarm must be strictly in the future relative to fake clock",
            adhans.all { it.third > clock.nowMillis() }
        )

        val today = "2026-12-13"
        val todayPrayers = adhans.filter { dateStr(it.third, tz) == today }.map { it.first }.toSet()
        assertEquals(
            "Only Maghrib and Isha remain today; Fajr/Dhuhr/Asr must be skipped on 2026-12-13",
            setOf(PrayerKey.MAGHRIB, PrayerKey.ISHA),
            todayPrayers
        )
    }

    @Test
    fun `schedule updates accurately after midnight rollover`() {
        val tz = TimeZone.getTimeZone("Africa/Tripoli")
        val clock = FakeClock(calMillis(tz, 2026, Calendar.DECEMBER, 13, 23, 58), tz)

        AlarmScheduler.rescheduleAll(appContext, clock = clock)

        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val preMidnightRefresh = shadowOf(alarmManager).scheduledAlarms.firstOrNull {
            shadowOf(it.operation).savedIntent.action == AlarmScheduler.ACTION_DAILY_REFRESH
        }
        assertNotNull(preMidnightRefresh)
        assertEquals(
            "Daily refresh before midnight must target 2026-12-14 00:05",
            calMillis(tz, 2026, Calendar.DECEMBER, 14, 0, 5),
            preMidnightRefresh!!.triggerAtMs
        )

        val beforeMidnightAdhans = scheduledAdhanAlarms()
        assertEquals(35, beforeMidnightAdhans.size)
        assertTrue(
            "No alarms should remain on 2026-12-13 at 23:58",
            beforeMidnightAdhans.none { dateStr(it.third, tz) == "2026-12-13" }
        )

        // Cross midnight to 00:05 AM on Dec 14 and fire daily refresh
        clock.millis = calMillis(tz, 2026, Calendar.DECEMBER, 14, 0, 5)
        AlarmScheduler.rescheduleAll(appContext, justFiredDailyRefresh = true, clock = clock)

        val afterMidnightRefresh = shadowOf(alarmManager).scheduledAlarms.firstOrNull {
            shadowOf(it.operation).savedIntent.action == AlarmScheduler.ACTION_DAILY_REFRESH
        }
        assertNotNull(afterMidnightRefresh)
        assertEquals(
            "Daily refresh at 00:05 must advance to 2026-12-15 00:05",
            calMillis(tz, 2026, Calendar.DECEMBER, 15, 0, 5),
            afterMidnightRefresh!!.triggerAtMs
        )

        val afterMidnightAdhans = scheduledAdhanAlarms()
        assertEquals(35, afterMidnightAdhans.size)
        val dec14Fajr = afterMidnightAdhans.first {
            it.first == PrayerKey.FAJR && dateStr(it.third, tz) == "2026-12-14"
        }.third
        assertTrue("Dec 14 Fajr must be scheduled in the future after 00:05", dec14Fajr > clock.nowMillis())
        val expectedWindow = (0 until 7).map { d ->
            dateStr(clock.nowMillis() + d * 86_400_000L, tz)
        }.toSet()
        assertEquals(expectedWindow, afterMidnightAdhans.map { dateStr(it.third, tz) }.toSet())
    }

    @Test
    fun `timezone change invalidates stale cache and reschedules prayers in new timezone`() {
        val tripoliTz = TimeZone.getTimeZone("Africa/Tripoli")
        val riyadhTz = TimeZone.getTimeZone("Asia/Riyadh")
        TimeZone.setDefault(tripoliTz)

        val clock = FakeClock(calMillis(tripoliTz, 2026, Calendar.DECEMBER, 13, 1, 0), tripoliTz)
        val tripoliTimings = OfflinePrayerCalculator.calculateToday(
            latitude = 32.8872,
            longitude = 13.1913,
            methodId = 5,
            calendar = Calendar.getInstance(tripoliTz).apply { timeInMillis = clock.nowMillis() }
        )
        prefs.saveCachedTimings(
            timings = tripoliTimings,
            hijriDay = "3",
            hijriMonth = "رجب",
            hijriYear = "1448",
            weekdayAr = "الأحد",
            gregorianDate = "2026-12-13",
            methodId = 5,
            asrSchool = 0,
            latitude = 32.8872,
            longitude = 13.1913,
            nowMillis = clock.nowMillis(),
            timeZone = tripoliTz
        )

        AlarmScheduler.rescheduleAll(appContext, clock = clock)
        val tripoliMaghrib = scheduledAdhanAlarms()
            .filter { it.first == PrayerKey.MAGHRIB }
            .minOf { it.third }

        // User's phone timezone changes from Africa/Tripoli (+02) to Asia/Riyadh (+03) on the same day
        TimeZone.setDefault(riyadhTz)
        clock.zone = riyadhTz
        clock.millis = calMillis(riyadhTz, 2026, Calendar.DECEMBER, 13, 1, 0)

        // Cached timings from Tripoli must be rejected under Riyadh timezone
        val cachedUnderRiyadh = prefs.loadCachedTimings(clock.nowMillis(), riyadhTz)
        assertNotNull(cachedUnderRiyadh)
        assertFalse(
            "Cached timings from Africa/Tripoli must not match Asia/Riyadh",
            cachedUnderRiyadh!!.matches(prefs.load(), riyadhTz.id)
        )

        // Simulate BootReceiver receiving ACTION_TIMEZONE_CHANGED + reschedule with new clock
        BootReceiver().onReceive(appContext, Intent(Intent.ACTION_TIMEZONE_CHANGED))
        assertTrue(BootReceiver.awaitPendingWork())
        AlarmScheduler.rescheduleAll(appContext, clock = clock)

        val riyadhAdhans = scheduledAdhanAlarms()
        assertEquals(35, riyadhAdhans.size)
        val riyadhMaghrib = riyadhAdhans.filter { it.first == PrayerKey.MAGHRIB }.minOf { it.third }

        // Notice in Riyadh (+3) vs Tripoli (+2) for the same lat/lon, solar noon shifts +60 mins in local HH:mm,
        // meaning the UTC epoch of Maghrib wall-clock recalculates to match Riyadh's offset cleanly.
        val expectedRiyadhTimes = OfflinePrayerCalculator.calculateToday(
            latitude = 32.8872,
            longitude = 13.1913,
            methodId = 5,
            calendar = Calendar.getInstance(riyadhTz).apply { timeInMillis = clock.nowMillis() }
        )
        val expectedRiyadhMaghribMillis = AlarmScheduler.computeTriggerMillisOnDay(
            baseNowMillis = clock.nowMillis(),
            timeZone = riyadhTz,
            dayOffset = 0,
            rawTime = expectedRiyadhTimes.getValue(PrayerKey.MAGHRIB),
            offsetMinutes = 0
        )!!
        assertEquals(expectedRiyadhMaghribMillis, riyadhMaghrib)
        assertTrue("Rescheduled Maghrib epoch or timezone representation updated", tripoliMaghrib != riyadhMaghrib || expectedRiyadhTimes[PrayerKey.MAGHRIB] != tripoliTimings[PrayerKey.MAGHRIB])
    }

    @Test
    fun `test all adhans schedules 5 prayers 2 minutes apart via real path and logs scheduled fired and audio status`() {
        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        if (alarmUri != null) {
            ShadowMediaPlayer.addMediaInfo(
                DataSource.toDataSource(appContext, alarmUri),
                ShadowMediaPlayer.MediaInfo(10_000, 0)
            )
        }

        val tz = TimeZone.getTimeZone("Africa/Tripoli")
        val clock = FakeClock(calMillis(tz, 2026, Calendar.DECEMBER, 13, 10, 0), tz)

        val scheduledEntries = AlarmScheduler.scheduleTestAllAdhans(appContext, clock = clock)
        assertEquals(5, scheduledEntries.size)
        assertEquals(
            listOf("FAJR", "DHUHR", "ASR", "MAGHRIB", "ISHA"),
            scheduledEntries.map { it.prayerKey }
        )

        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val batchAlarms = shadowOf(alarmManager).scheduledAlarms.mapNotNull { alarm ->
            val pi = alarm.operation ?: return@mapNotNull null
            val intent = shadowOf(pi).savedIntent
            if (intent.action == AlarmScheduler.ACTION_PRAYER_ADHAN &&
                intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_TEST, false)
            ) {
                intent to alarm.triggerAtMs
            } else {
                null
            }
        }.sortedBy { it.second }

        assertEquals("5 batch test alarms must use real ACTION_PRAYER_ADHAN", 5, batchAlarms.size)
        for (i in 0 until 5) {
            assertEquals(
                "Alarm #$i must be scheduled at (i+1)*2 minutes from now",
                clock.nowMillis() + (i + 1) * 120_000L,
                batchAlarms[i].second
            )
        }

        // Fire each scheduled alarm through real AlarmReceiver -> AdhanAlarmService
        val receiver = AlarmReceiver()
        batchAlarms.forEach { (intent, _) ->
            receiver.onReceive(appContext, intent)
            val svcIntent = shadowOf(appContext).nextStartedService
            assertNotNull("AlarmReceiver must start AdhanAlarmService via real code path", svcIntent)

            val controller = Robolectric.buildService(AdhanAlarmService::class.java, svcIntent)
            val service = controller.create().startCommand(0, 1).get()
            service.onStartCommand(
                Intent(appContext, AdhanAlarmService::class.java).setAction(AdhanAlarmService.ACTION_STOP_ADHAN),
                0,
                2
            )
            controller.destroy()
        }

        // Also test ViewModel integration exposes the logs cleanly
        val vm = NusukViewModel(appContext)
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        val batchLogs = vm.uiState.value.adhanLogs.filter { it.isTest && it.id.startsWith("batch_") }
        assertEquals("All 5 batch test logs must be visible in ViewModel", 5, batchLogs.size)
        batchLogs.forEach { entry ->
            assertTrue("Scheduled time must be recorded", entry.scheduledAtMillis > 0L)
            assertNotNull("Fired time must be recorded for ${entry.prayerKey}", entry.firedAtMillis)
            assertTrue(
                "Audio outcome must be logged for ${entry.prayerKey}, got=${entry.audioStatus} err=${entry.error}",
                !entry.audioStatus.isNullOrBlank() || !entry.error.isNullOrBlank()
            )
        }
        assertNotNull(AdhanAudioCache)
    }

    @Test
    fun `computeNextTriggerMillis uses tomorrow OfflinePrayerCalculator timing when today passed`() {
        val tz = TimeZone.getTimeZone("Africa/Tripoli")
        val settings = prefs.load()
        // Mid-May near solstice transition where Fajr changes daily; pick 21:00 after Fajr has passed
        val now = calMillis(tz, 2026, Calendar.MAY, 15, 21, 0)

        val todayCal = Calendar.getInstance(tz).apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 12)
        }
        val tomorrowCal = Calendar.getInstance(tz).apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 12)
            add(Calendar.DAY_OF_YEAR, 1)
        }
        val todayFajr = OfflinePrayerCalculator.calculateToday(
            latitude = settings.latitude,
            longitude = settings.longitude,
            methodId = settings.methodId,
            calendar = todayCal,
            asrSchool = settings.asrSchool
        ).getValue(PrayerKey.FAJR)
        val tomorrowFajr = OfflinePrayerCalculator.calculateToday(
            latitude = settings.latitude,
            longitude = settings.longitude,
            methodId = settings.methodId,
            calendar = tomorrowCal,
            asrSchool = settings.asrSchool
        ).getValue(PrayerKey.FAJR)

        val computed = AlarmScheduler.computeNextTriggerMillis(
            rawTime = todayFajr,
            offsetMinutes = 0,
            nowMillis = now,
            timeZone = tz,
            settings = settings,
            prayerKey = PrayerKey.FAJR
        )
        assertNotNull(computed)
        val expectedTomorrow = AlarmScheduler.computeTriggerMillisOnDay(
            baseNowMillis = now,
            timeZone = tz,
            dayOffset = 1,
            rawTime = tomorrowFajr,
            offsetMinutes = 0
        )!!
        assertEquals(
            "When today's prayer has passed, computeNextTriggerMillis must use tomorrow's OfflinePrayerCalculator time",
            expectedTomorrow,
            computed
        )
    }

    @Test
    fun `computeNextTriggerMillis handles midnight crossing and negative offsets`() {
        val tz = TimeZone.getTimeZone("Africa/Tripoli")

        // Positive offset crosses midnight: 23:50 + 20m = 00:10 next day when now is 23:40
        val nowBeforeMidnight = calMillis(tz, 2026, Calendar.DECEMBER, 13, 23, 40)
        val positiveCrossing = AlarmScheduler.computeNextTriggerMillis(
            rawTime = "23:50",
            offsetMinutes = 20,
            nowMillis = nowBeforeMidnight,
            timeZone = tz
        )
        assertEquals(calMillis(tz, 2026, Calendar.DECEMBER, 14, 0, 10), positiveCrossing)

        // Negative offset on early time: 00:10 - 20m at 23:45 today -> day0 is yesterday 23:50 (passed), day1 is today 23:50
        val nowLate = calMillis(tz, 2026, Calendar.DECEMBER, 13, 23, 45)
        val negativeMidnightBack = AlarmScheduler.computeNextTriggerMillis(
            rawTime = "00:10",
            offsetMinutes = -20,
            nowMillis = nowLate,
            timeZone = tz
        )
        assertEquals(calMillis(tz, 2026, Calendar.DECEMBER, 13, 23, 50), negativeMidnightBack)

        // Standard pre-prayer negative offset before prayer time: 05:30 - 15m = 05:15 same morning
        val earlyMorning = calMillis(tz, 2026, Calendar.DECEMBER, 13, 5, 0)
        val preFajr = AlarmScheduler.computeNextTriggerMillis(
            rawTime = "05:30",
            offsetMinutes = -15,
            nowMillis = earlyMorning,
            timeZone = tz
        )
        assertEquals(calMillis(tz, 2026, Calendar.DECEMBER, 13, 5, 15), preFajr)

        // Past pre-prayer reminder (05:15 <= 05:20) advances to tomorrow's pre-prayer time
        val afterPreFajr = calMillis(tz, 2026, Calendar.DECEMBER, 13, 5, 20)
        val tomorrowPreFajr = AlarmScheduler.computeNextTriggerMillis(
            rawTime = "05:30",
            tomorrowRawTime = "05:31",
            offsetMinutes = -15,
            nowMillis = afterPreFajr,
            timeZone = tz
        )
        assertEquals(calMillis(tz, 2026, Calendar.DECEMBER, 14, 5, 16), tomorrowPreFajr)
    }

    @Test
    fun `computeNextTriggerMillis respects timezone changes including DST transition`() {
        val riyadhTz = TimeZone.getTimeZone("Asia/Riyadh")
        val nowRiyadh = calMillis(riyadhTz, 2026, Calendar.DECEMBER, 13, 12, 0)
        val maghribRiyadh = AlarmScheduler.computeNextTriggerMillis(
            rawTime = "17:05",
            offsetMinutes = -5,
            nowMillis = nowRiyadh,
            timeZone = riyadhTz
        )
        assertEquals(calMillis(riyadhTz, 2026, Calendar.DECEMBER, 13, 17, 0), maghribRiyadh)

        // Timezone with DST (Europe/London springs forward on last Sunday of March: 2026-03-29 at 01:00 -> 02:00)
        val londonTz = TimeZone.getTimeZone("Europe/London")
        val beforeDst = calMillis(londonTz, 2026, Calendar.MARCH, 28, 22, 0)
        val fajrDstSunday = AlarmScheduler.computeNextTriggerMillis(
            rawTime = "04:50",
            tomorrowRawTime = "05:48",
            offsetMinutes = -10,
            nowMillis = beforeDst,
            timeZone = londonTz
        )
        assertEquals(calMillis(londonTz, 2026, Calendar.MARCH, 29, 5, 38), fajrDstSunday)
    }

    @Test
    fun `computeNextFridayMillis handles before same-day Friday after Friday and year rollover`() {
        val tripoliTz = TimeZone.getTimeZone("Africa/Tripoli")

        // Thursday Dec 17, 2026 14:00 -> Friday Dec 18, 2026 10:00
        val thursday = calMillis(tripoliTz, 2026, Calendar.DECEMBER, 17, 14, 0)
        assertEquals(
            calMillis(tripoliTz, 2026, Calendar.DECEMBER, 18, 10, 0),
            AlarmScheduler.computeNextFridayMillis(10, 0, nowMillis = thursday, timeZone = tripoliTz)
        )

        // Friday Dec 18, 2026 09:30 -> same day 10:00
        val fridayMorning = calMillis(tripoliTz, 2026, Calendar.DECEMBER, 18, 9, 30)
        assertEquals(
            calMillis(tripoliTz, 2026, Calendar.DECEMBER, 18, 10, 0),
            AlarmScheduler.computeNextFridayMillis(10, 0, nowMillis = fridayMorning, timeZone = tripoliTz)
        )

        // Friday Dec 18, 2026 10:00 -> skips to Friday Dec 25, 2026 10:00
        val fridayExact = calMillis(tripoliTz, 2026, Calendar.DECEMBER, 18, 10, 0)
        assertEquals(
            calMillis(tripoliTz, 2026, Calendar.DECEMBER, 25, 10, 0),
            AlarmScheduler.computeNextFridayMillis(10, 0, nowMillis = fridayExact, timeZone = tripoliTz)
        )

        // Year rollover: Tuesday Dec 29, 2026 -> Friday Jan 1, 2027 10:00 in Asia/Riyadh
        val riyadhTz = TimeZone.getTimeZone("Asia/Riyadh")
        val lateDec = calMillis(riyadhTz, 2026, Calendar.DECEMBER, 29, 20, 0)
        assertEquals(
            calMillis(riyadhTz, 2027, Calendar.JANUARY, 1, 10, 0),
            AlarmScheduler.computeNextFridayMillis(10, 0, nowMillis = lateDec, timeZone = riyadhTz)
        )
    }

    @Test
    fun `cached timings rejects blank or stale cachedDate`() {
        val tz = TimeZone.getTimeZone("Africa/Tripoli")
        val dec13 = calMillis(tz, 2026, Calendar.DECEMBER, 13, 10, 0)
        val dec14 = calMillis(tz, 2026, Calendar.DECEMBER, 14, 10, 0)
        val sample = mapOf(
            PrayerKey.FAJR to "05:40",
            PrayerKey.SUNRISE to "07:10",
            PrayerKey.DHUHR to "12:20",
            PrayerKey.ASR to "15:30",
            PrayerKey.MAGHRIB to "17:50",
            PrayerKey.ISHA to "19:15"
        )
        prefs.saveCachedTimings(
            timings = sample,
            hijriDay = "3",
            hijriMonth = "رجب",
            hijriYear = "1448",
            weekdayAr = "الأحد",
            gregorianDate = "2026-12-13",
            methodId = 5,
            asrSchool = 0,
            latitude = 32.8872,
            longitude = 13.1913,
            nowMillis = dec13,
            timeZone = tz
        )

        val todayLoaded = prefs.loadCachedTimings(nowMillis = dec13, timeZone = tz)!!
        assertTrue(todayLoaded.matches(prefs.load(), tz.id, expectedDate = "2026-12-13"))
        assertFalse(todayLoaded.matches(prefs.load(), tz.id, expectedDate = "2026-12-14"))
        assertFalse(todayLoaded.copy(cachedDate = "").matches(prefs.load(), tz.id))

        val nextDayLoaded = prefs.loadCachedTimings(nowMillis = dec14, timeZone = tz)!!
        assertFalse(nextDayLoaded.matches(prefs.load(), tz.id))
    }

    @Test
    fun `ensureDailyRefreshScheduled always reschedules even if PendingIntent exists`() {
        val tz = TimeZone.getTimeZone("Africa/Tripoli")
        val clock = FakeClock(calMillis(tz, 2026, Calendar.DECEMBER, 13, 8, 0), tz)

        AlarmScheduler.rescheduleAll(appContext, clock = clock)
        assertEquals(35, scheduledAdhanAlarms().size)

        // Cancel existing Adhan alarms directly while keeping the daily refresh PendingIntent alive
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        shadowOf(alarmManager).scheduledAlarms
            .filter {
                val pi = it.operation ?: return@filter false
                shadowOf(pi).savedIntent.action == AlarmScheduler.ACTION_PRAYER_ADHAN
            }
            .forEach { alarm ->
                alarm.operation?.let { alarmManager.cancel(it) }
            }
        assertEquals(0, scheduledAdhanAlarms().size)

        // ensureDailyRefreshScheduled must still invoke rescheduleAll and restore all 35 Adhan alarms
        AlarmScheduler.ensureDailyRefreshScheduled(appContext, clock = clock)
        assertEquals(35, scheduledAdhanAlarms().size)
    }
}

package ly.zadalmuslim.app

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.UserManager
import androidx.test.core.app.ApplicationProvider
import ly.zadalmuslim.app.data.DiagnosticAdhanTestState
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.nativealarm.AlarmReceiver
import ly.zadalmuslim.app.nativealarm.AlarmScheduler
import ly.zadalmuslim.app.nativealarm.BootReceiver
import ly.zadalmuslim.app.nativealarm.SchedulerClock
import ly.zadalmuslim.app.util.OfflinePrayerCalculator
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import android.media.RingtoneManager
import ly.zadalmuslim.app.nativealarm.AdhanAlarmActivity
import ly.zadalmuslim.app.nativealarm.AdhanAlarmService
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BootAndDiagnosticRecoveryTest {

    private class FakeClock(
        var millis: Long,
        var zone: TimeZone
    ) : SchedulerClock {
        override fun nowMillis(): Long = millis
        override fun timeZone(): TimeZone = zone
    }

    private lateinit var appContext: Application
    private lateinit var prefs: NusukPreferences
    private lateinit var alarmManager: AlarmManager
    private lateinit var originalTimeZone: TimeZone

    @Before
    fun setUp() {
        BootReceiver.resetHooksForTests()
        appContext = ApplicationProvider.getApplicationContext()
        prefs = NusukPreferences(appContext)
        alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        originalTimeZone = TimeZone.getDefault()

        prefs.clearCachedTimings()
        prefs.clearAdhanLogs()
        prefs.clearDiagnosticAdhanTestState()
        prefs.update {
            it.copy(
                cityId = "tripoli",
                cityNameAr = "طرابلس",
                latitude = 32.8872,
                longitude = 13.1913,
                timeZoneId = "Africa/Tripoli",
                isGpsActive = false,
                methodId = 5,
                asrSchool = 0,
                hijriOffsetDays = 0,
                autoAdhanEnabled = true,
                muezzinId = "system_alarm",
                adhkarBubbleEnabled = true,
                fridayKahfReminderEnabled = true,
                prayerPreReminderMinutes = 10,
                prayerAdhanEnabledMap = PrayerKey.entries.filter { p -> p.hasAdhan }.associateWith { true },
                prayerTimeOffsets = PrayerKey.entries.associateWith { 0 }
            )
        }
        clearScheduledAlarms()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(appContext).grantPermissions(
            android.Manifest.permission.SCHEDULE_EXACT_ALARM,
            android.Manifest.permission.POST_NOTIFICATIONS,
            android.Manifest.permission.RECEIVE_BOOT_COMPLETED
        )
        val userManager = appContext.getSystemService(Context.USER_SERVICE) as UserManager
        shadowOf(userManager).setUserUnlocked(true)
        TimeZone.setDefault(TimeZone.getTimeZone("Africa/Tripoli"))
    }

    @After
    fun tearDown() {
        BootReceiver.resetHooksForTests()
        TimeZone.setDefault(originalTimeZone)
        prefs.clearDiagnosticAdhanTestState()
        clearScheduledAlarms()
    }

    private fun clearScheduledAlarms() {
        val shadowAm = shadowOf(alarmManager)
        val snapshot = shadowAm.scheduledAlarms.toList()
        snapshot.forEach { alarm ->
            alarm.operation?.let { alarmManager.cancel(it) }
        }
        shadowAm.scheduledAlarms.clear()
    }

    private fun scheduledRealAdhans(): List<Triple<PrayerKey, Int, Long>> {
        return shadowOf(alarmManager).scheduledAlarms.mapNotNull { alarm ->
            val pi = alarm.operation ?: return@mapNotNull null
            val shadowPi = shadowOf(pi)
            val intent = shadowPi.savedIntent
            if (intent.action != AlarmScheduler.ACTION_PRAYER_ADHAN) return@mapNotNull null
            if (intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_TEST, false)) return@mapNotNull null
            val keyName = intent.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY) ?: return@mapNotNull null
            val key = PrayerKey.entries.firstOrNull { it.name == keyName } ?: return@mapNotNull null
            Triple(key, shadowPi.requestCode, alarm.triggerAtMs)
        }
    }

    private fun scheduledBatchTestAlarms(): List<Triple<PrayerKey, Int, Long>> {
        return shadowOf(alarmManager).scheduledAlarms.mapNotNull { alarm ->
            val pi = alarm.operation ?: return@mapNotNull null
            val shadowPi = shadowOf(pi)
            val intent = shadowPi.savedIntent
            if (intent.action != AlarmScheduler.ACTION_PRAYER_ADHAN) return@mapNotNull null
            if (!intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_TEST, false)) return@mapNotNull null
            val logId = intent.getStringExtra(AlarmScheduler.EXTRA_LOG_ID) ?: return@mapNotNull null
            if (!logId.startsWith("batch_")) return@mapNotNull null
            val keyName = intent.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY) ?: return@mapNotNull null
            val key = PrayerKey.entries.firstOrNull { it.name == keyName } ?: return@mapNotNull null
            Triple(key, shadowPi.requestCode, alarm.triggerAtMs)
        }.sortedBy { it.third }
    }

    private fun scheduledActionCount(action: String): Int {
        return shadowOf(alarmManager).scheduledAlarms.count { alarm ->
            alarm.operation?.let { shadowOf(it).savedIntent.action == action } == true
        }
    }

    private fun todayDateStr(nowMillis: Long, tz: TimeZone): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = tz }.format(Date(nowMillis))

    private fun sendBootBroadcast(action: String) {
        BootReceiver().onReceive(appContext, Intent(action))
        assertTrue("BootReceiver goAsync() work must finish for $action", BootReceiver.awaitPendingWork())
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

    @Test
    fun `1 BOOT_COMPLETED reschedules all 35 real prayer alarms without opening MainActivity`() {
        // Simulate Android wiping AlarmManager on reboot
        clearScheduledAlarms()
        assertEquals(0, shadowOf(alarmManager).scheduledAlarms.size)

        sendBootBroadcast(Intent.ACTION_BOOT_COMPLETED)

        val realAdhans = scheduledRealAdhans()
        assertEquals("BOOT_COMPLETED must reschedule 5 prayers x 7 days = 35 real alarms", 35, realAdhans.size)
        assertEquals("All 35 real alarms must have unique requestCodes", 35, realAdhans.map { it.second }.toSet().size)
        assertTrue("Every rescheduled alarm must be in the future", realAdhans.all { it.third > System.currentTimeMillis() })
        assertTrue("SUNRISE must never have an Adhan alarm", realAdhans.none { it.first == PrayerKey.SUNRISE })
        assertEquals("Daily refresh must be rescheduled after boot", 1, scheduledActionCount(AlarmScheduler.ACTION_DAILY_REFRESH))
        assertEquals("Friday Kahf reminder must be rescheduled after boot", 1, scheduledActionCount(AlarmScheduler.ACTION_FRIDAY_KAHF))
        assertTrue("Adhkar bubble alarm must be rescheduled after boot", scheduledActionCount(AlarmScheduler.ACTION_ADHKAR_BUBBLE) >= 1)
    }

    @Test
    fun `2 Direct Boot defers safely while locked and USER_UNLOCKED reschedules real alarms`() {
        val userManager = appContext.getSystemService(Context.USER_SERVICE) as UserManager
        shadowOf(userManager).setUserUnlocked(false)

        clearScheduledAlarms()
        // Must not crash or touch CE prefs while locked
        sendBootBroadcast(Intent.ACTION_BOOT_COMPLETED)
        assertEquals("Locked Direct Boot must defer scheduling until USER_UNLOCKED", 0, scheduledRealAdhans().size)

        // Now user unlocks phone and system sends ACTION_USER_UNLOCKED
        shadowOf(userManager).setUserUnlocked(true)
        sendBootBroadcast(Intent.ACTION_USER_UNLOCKED)

        val realAdhans = scheduledRealAdhans()
        assertEquals("USER_UNLOCKED must reschedule all 35 real prayer alarms", 35, realAdhans.size)
        assertEquals(35, realAdhans.map { it.second }.toSet().size)
    }

    @Test
    fun `3 repeated reboot and unlock broadcasts do not create duplicate alarms`() {
        sendBootBroadcast(Intent.ACTION_BOOT_COMPLETED)
        sendBootBroadcast(Intent.ACTION_USER_UNLOCKED)
        sendBootBroadcast("android.intent.action.QUICKBOOT_POWERON")

        val realAdhans = scheduledRealAdhans()
        assertEquals("Repeated boot broadcasts must never duplicate real prayer alarms", 35, realAdhans.size)
        assertEquals("All 35 requestCodes must remain unique", 35, realAdhans.map { it.second }.toSet().size)
        assertEquals("Daily refresh must remain single", 1, scheduledActionCount(AlarmScheduler.ACTION_DAILY_REFRESH))
        assertEquals("Friday Kahf must remain single", 1, scheduledActionCount(AlarmScheduler.ACTION_FRIDAY_KAHF))
    }

    @Test
    fun `4 temporary 2-minute test batch does NOT continue after reboot when diagnostic mode is disabled`() {
        // Default call matches Release / normal user button behavior (enableDiagnosticRestore = false)
        val entries = AlarmScheduler.scheduleTestAllAdhans(appContext)
        assertEquals(5, entries.size)
        assertEquals(5, scheduledBatchTestAlarms().size)

        val savedState = prefs.loadDiagnosticAdhanTestState()
        assertFalse("testEnabled must be false in normal Release usage", savedState.testEnabled)
        assertFalse("diagnosticModeEnabled must be false in normal Release usage", savedState.diagnosticModeEnabled)

        // Simulate phone restart wiping AlarmManager
        clearScheduledAlarms()
        assertEquals(0, scheduledBatchTestAlarms().size)

        sendBootBroadcast(Intent.ACTION_BOOT_COMPLETED)

        assertEquals("Real alarms must still be restored on reboot", 35, scheduledRealAdhans().size)
        assertEquals("Temporary test batch must NOT auto-restore after reboot in Release mode", 0, scheduledBatchTestAlarms().size)
        assertFalse(prefs.loadDiagnosticAdhanTestState().testEnabled)
    }

    @Test
    fun `5 diagnostic test batch restores only remaining future prayers and clears on expiry or completion`() {
        val tz = TimeZone.getTimeZone("Africa/Tripoli")
        val t0 = calMillis(tz, 2026, Calendar.DECEMBER, 18, 12, 0)
        val clock = FakeClock(t0, tz)
        val interval = 2L * 60_000L

        AlarmScheduler.scheduleTestAllAdhans(
            context = appContext,
            clock = clock,
            intervalMillis = interval,
            enableDiagnosticRestore = true
        )
        val initialBatch = scheduledBatchTestAlarms()
        assertEquals(5, initialBatch.size)

        val savedInitial = prefs.loadDiagnosticAdhanTestState()
        assertTrue(savedInitial.testEnabled)
        assertTrue(savedInitial.diagnosticModeEnabled)
        assertEquals(t0, savedInitial.testStartTime)
        assertEquals(0, savedInitial.nextPrayerIndex)
        assertEquals(5, savedInitial.remainingTestPrayers)
        assertEquals(interval, savedInitial.testIntervalMillis)

        // Simulate Fajr (index 0) and Dhuhr (index 1) firing via AlarmReceiver before reboot
        val receiver = AlarmReceiver()
        for (idx in 0..1) {
            val pi = shadowOf(alarmManager).scheduledAlarms.first { alarm ->
                val intent = alarm.operation?.let { shadowOf(it).savedIntent }
                intent?.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY) == initialBatch[idx].first.name &&
                    intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_TEST, false)
            }.operation!!
            receiver.onReceive(appContext, shadowOf(pi).savedIntent)
        }

        val afterTwoFired = prefs.loadDiagnosticAdhanTestState()
        assertEquals(2, afterTwoFired.nextPrayerIndex)
        assertEquals(3, afterTwoFired.remainingTestPrayers)

        // Simulate reboot after 4m30s (Asr is at t0+6m, Maghrib t0+8m, Isha t0+10m)
        clearScheduledAlarms()
        clock.millis = t0 + 4L * 60_000L + 30_000L
        val restored = AlarmScheduler.restoreDiagnosticAdhanTestIfValid(appContext, clock = clock)
        assertEquals(
            "Only Asr, Maghrib, and Isha should be restored",
            listOf("ASR", "MAGHRIB", "ISHA"),
            restored.map { it.prayerKey }
        )
        val restoredAlarms = scheduledBatchTestAlarms()
        assertEquals(3, restoredAlarms.size)
        assertEquals(t0 + 3 * interval, restoredAlarms[0].third)
        assertEquals(t0 + 4 * interval, restoredAlarms[1].third)
        assertEquals(t0 + 5 * interval, restoredAlarms[2].third)

        // Also verify BOOT_COMPLETED path restores valid diagnostic state with live clock
        clearScheduledAlarms()
        val liveStart = System.currentTimeMillis()
        prefs.saveDiagnosticAdhanTestState(
            DiagnosticAdhanTestState(
                testEnabled = true,
                testStartTime = liveStart,
                nextPrayerIndex = 3,
                remainingTestPrayers = 2,
                testIntervalMillis = interval,
                diagnosticModeEnabled = true
            )
        )
        sendBootBroadcast(Intent.ACTION_BOOT_COMPLETED)
        assertEquals(
            "BOOT_COMPLETED must restore remaining Maghrib & Isha when diagnostic mode is enabled",
            listOf(PrayerKey.MAGHRIB, PrayerKey.ISHA),
            scheduledBatchTestAlarms().map { it.first }
        )

        // Verify completion clears state once last prayer (Isha) fires
        val maghribIntent = shadowOf(alarmManager).scheduledAlarms.first { alarm ->
            val intent = alarm.operation?.let { shadowOf(it).savedIntent }
            intent?.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY) == PrayerKey.MAGHRIB.name &&
                intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_TEST, false)
        }.operation!!.let { shadowOf(it).savedIntent }
        val ishaIntent = shadowOf(alarmManager).scheduledAlarms.first { alarm ->
            val intent = alarm.operation?.let { shadowOf(it).savedIntent }
            intent?.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY) == PrayerKey.ISHA.name &&
                intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_TEST, false)
        }.operation!!.let { shadowOf(it).savedIntent }
        receiver.onReceive(appContext, maghribIntent)
        receiver.onReceive(appContext, ishaIntent)
        assertFalse("State must be cleared after all 5 prayers complete", prefs.loadDiagnosticAdhanTestState().testEnabled)

        // Verify expiration clears state and schedules 0 test alarms
        prefs.saveDiagnosticAdhanTestState(
            DiagnosticAdhanTestState(
                testEnabled = true,
                testStartTime = t0,
                nextPrayerIndex = 2,
                remainingTestPrayers = 3,
                testIntervalMillis = interval,
                diagnosticModeEnabled = true
            )
        )
        clearScheduledAlarms()
        clock.millis = t0 + 30L * 60_000L
        val expiredResult = AlarmScheduler.restoreDiagnosticAdhanTestIfValid(appContext, clock = clock)
        assertTrue(expiredResult.isEmpty())
        assertEquals(0, scheduledBatchTestAlarms().size)
        assertFalse("Expired diagnostic test state must be cleared", prefs.loadDiagnosticAdhanTestState().testEnabled)
    }

    @Test
    fun `6 timezone change after reboot invalidates stale cache updates GPS zone and reschedules`() {
        val tripoliTz = TimeZone.getTimeZone("Africa/Tripoli")
        val riyadhTz = TimeZone.getTimeZone("Asia/Riyadh")
        TimeZone.setDefault(tripoliTz)
        prefs.update { it.copy(isGpsActive = true, timeZoneId = tripoliTz.id) }

        val now = System.currentTimeMillis()
        val oldTimings = OfflinePrayerCalculator.calculateToday(
            latitude = 32.8872,
            longitude = 13.1913,
            methodId = 5,
            calendar = Calendar.getInstance(tripoliTz).apply { timeInMillis = now }
        )
        prefs.saveCachedTimings(
            timings = oldTimings,
            hijriDay = "8",
            hijriMonth = "رجب",
            hijriYear = "1448",
            weekdayAr = "الجمعة",
            gregorianDate = todayDateStr(now, tripoliTz),
            methodId = 5,
            asrSchool = 0,
            latitude = 32.8872,
            longitude = 13.1913,
            nowMillis = now,
            timeZone = tripoliTz
        )

        sendBootBroadcast(Intent.ACTION_BOOT_COMPLETED)
        assertEquals(35, scheduledRealAdhans().size)

        // Device timezone changes after boot
        TimeZone.setDefault(riyadhTz)
        sendBootBroadcast(Intent.ACTION_TIMEZONE_CHANGED)

        assertNull("Stale cache must be cleared on TIMEZONE_CHANGED", prefs.loadCachedTimings(now, riyadhTz))
        assertEquals("GPS timeZoneId must update to Asia/Riyadh", riyadhTz.id, prefs.load().timeZoneId)
        val updatedAdhans = scheduledRealAdhans()
        assertEquals("All 35 real alarms must remain scheduled after timezone change", 35, updatedAdhans.size)
        assertEquals(35, updatedAdhans.map { it.second }.toSet().size)
    }

    @Test
    fun `7 valid cached prayer timings are available and used during BOOT_COMPLETED`() {
        val tz = TimeZone.getTimeZone("Africa/Tripoli")
        TimeZone.setDefault(tz)
        val now = System.currentTimeMillis()
        val customMaghrib = "23:57" // Distinct valid future minute marker unlikely to collide with solar calc
        val baseTimings = OfflinePrayerCalculator.calculateToday(
            latitude = 32.8872,
            longitude = 13.1913,
            methodId = 5,
            calendar = Calendar.getInstance(tz).apply { timeInMillis = now }
        ).toMutableMap().apply {
            put(PrayerKey.MAGHRIB, customMaghrib)
        }
        prefs.saveCachedTimings(
            timings = baseTimings,
            hijriDay = "8",
            hijriMonth = "رجب",
            hijriYear = "1448",
            weekdayAr = "الجمعة",
            gregorianDate = todayDateStr(now, tz),
            methodId = 5,
            asrSchool = 0,
            latitude = 32.8872,
            longitude = 13.1913,
            nowMillis = now,
            timeZone = tz
        )

        val loaded = prefs.loadCachedTimings(now, tz)
        assertNotNull("Valid cache must be present before boot", loaded)
        assertTrue(loaded!!.matches(prefs.load(), tz.id, expectedDate = todayDateStr(now, tz)))

        clearScheduledAlarms()
        sendBootBroadcast(Intent.ACTION_BOOT_COMPLETED)

        val expectedMaghribTrigger = AlarmScheduler.computeTriggerMillisOnDay(
            baseNowMillis = now,
            timeZone = tz,
            dayOffset = 0,
            rawTime = customMaghrib,
            offsetMinutes = 0
        )!!
        val scheduledMaghrib = scheduledRealAdhans()
            .filter { it.first == PrayerKey.MAGHRIB }
            .map { it.third }
        assertTrue(
            "BOOT_COMPLETED must use the valid cached Maghrib timing ($customMaghrib)",
            scheduledMaghrib.any { kotlin.math.abs(it - expectedMaghribTrigger) < 1_000L }
        )
    }

    @Test
    fun `8 boot without internet still schedules all 35 real alarms using OfflinePrayerCalculator`() {
        // Simulate Airplane Mode / no internet and empty cache
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = shadowOf(cm)
        shadowCm.setDefaultNetworkActive(false)
        shadowCm.setActiveNetworkInfo(null)
        prefs.clearCachedTimings()
        clearScheduledAlarms()

        sendBootBroadcast(Intent.ACTION_BOOT_COMPLETED)

        val realAdhans = scheduledRealAdhans()
        assertEquals("Offline boot with empty cache must still schedule 35 real alarms", 35, realAdhans.size)
        assertEquals(35, realAdhans.map { it.second }.toSet().size)
        assertTrue("Every scheduled offline alarm must be in the future", realAdhans.all { it.third > System.currentTimeMillis() })
        val tz = prefs.load().resolvedTimeZone()
        val offlineToday = OfflinePrayerCalculator.calculateToday(
            latitude = prefs.load().latitude,
            longitude = prefs.load().longitude,
            methodId = prefs.load().methodId,
            calendar = Calendar.getInstance(tz).apply { timeInMillis = System.currentTimeMillis() }
        )
        val tomorrow = OfflinePrayerCalculator.calculateToday(
            latitude = prefs.load().latitude,
            longitude = prefs.load().longitude,
            methodId = prefs.load().methodId,
            calendar = Calendar.getInstance(tz).apply {
                timeInMillis = System.currentTimeMillis()
                add(Calendar.DAY_OF_YEAR, 1)
            }
        )
        val fajrTodayTrigger = AlarmScheduler.computeTriggerMillisOnDay(System.currentTimeMillis(), tz, 0, offlineToday.getValue(PrayerKey.FAJR), 0)!!
        val fajrTomorrowTrigger = AlarmScheduler.computeTriggerMillisOnDay(System.currentTimeMillis(), tz, 1, tomorrow.getValue(PrayerKey.FAJR), 0)!!
        val scheduledFajr = realAdhans.filter { it.first == PrayerKey.FAJR }.map { it.third }
        assertTrue(
            "Offline boot must schedule Fajr matching OfflinePrayerCalculator",
            scheduledFajr.any { kotlin.math.abs(it - fajrTodayTrigger) < 1_000L || kotlin.math.abs(it - fajrTomorrowTrigger) < 1_000L }
        )
    }

    @Test
    fun `9 MY_PACKAGE_REPLACED reschedules all real alarms without duplicates or past times`() {
        clearScheduledAlarms()
        sendBootBroadcast(Intent.ACTION_MY_PACKAGE_REPLACED)

        val realAdhans = scheduledRealAdhans()
        assertEquals("MY_PACKAGE_REPLACED must reschedule 35 real prayer alarms", 35, realAdhans.size)
        assertEquals("All 35 requestCodes must be unique", 35, realAdhans.map { it.second }.toSet().size)
        assertTrue("No Sunrise alarm allowed", realAdhans.none { it.first == PrayerKey.SUNRISE })
        assertTrue("No alarm may be scheduled in the past", realAdhans.all { it.third > System.currentTimeMillis() })
    }

    @Test
    fun `10 exact alarm permission denied falls back safely and re-grant reschedules exact alarms`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        clearScheduledAlarms()

        sendBootBroadcast(Intent.ACTION_BOOT_COMPLETED)
        val inexactAdhans = scheduledRealAdhans()
        assertEquals("Denied exact alarm permission must still schedule 35 fallback alarms without crashing", 35, inexactAdhans.size)
        assertFalse(AlarmScheduler.canUseExactAlarms(appContext))

        // User later re-enables SCHEDULE_EXACT_ALARM in system settings
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        sendBootBroadcast(AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)
        val exactAdhans = scheduledRealAdhans()
        assertEquals("Re-granting exact alarm permission must reschedule 35 exact alarms", 35, exactAdhans.size)
        assertTrue(AlarmScheduler.canUseExactAlarms(appContext))
        assertTrue("All alarms must remain in the future", exactAdhans.all { it.third > System.currentTimeMillis() })
    }

    @Test
    fun `11 corrupted or future-timestamp diagnostic state clears cleanly without affecting 35 real prayer alarms`() {
        clearScheduledAlarms()
        sendBootBroadcast(Intent.ACTION_BOOT_COMPLETED)
        val initialReal = scheduledRealAdhans()
        assertEquals(35, initialReal.size)

        // Case A: corrupted state with only diagnosticModeEnabled = true
        prefs.saveDiagnosticAdhanTestState(
            DiagnosticAdhanTestState(
                testEnabled = false,
                testStartTime = 0L,
                nextPrayerIndex = 0,
                remainingTestPrayers = 0,
                testIntervalMillis = 0L,
                diagnosticModeEnabled = true
            )
        )
        val corruptedRestored = AlarmScheduler.restoreDiagnosticAdhanTestIfValid(appContext)
        assertTrue(corruptedRestored.isEmpty())
        assertFalse("diagnosticModeEnabled must be cleared on invalid state", prefs.loadDiagnosticAdhanTestState().diagnosticModeEnabled)
        assertEquals("Real prayer alarms must remain untouched", 35, scheduledRealAdhans().size)

        // Case B: clock rolled back so testStartTime is far in the future
        val tz = TimeZone.getTimeZone("Africa/Tripoli")
        val now = calMillis(tz, 2026, Calendar.DECEMBER, 19, 10, 0)
        val clock = FakeClock(now, tz)
        prefs.saveDiagnosticAdhanTestState(
            DiagnosticAdhanTestState(
                testEnabled = true,
                testStartTime = now + 10L * 60_000L,
                nextPrayerIndex = 0,
                remainingTestPrayers = 5,
                testIntervalMillis = 2L * 60_000L,
                diagnosticModeEnabled = true
            )
        )
        val futureRestored = AlarmScheduler.restoreDiagnosticAdhanTestIfValid(appContext, clock = clock)
        assertTrue(futureRestored.isEmpty())
        assertFalse("Future testStartTime must clear testEnabled", prefs.loadDiagnosticAdhanTestState().testEnabled)
        assertFalse("Future testStartTime must clear diagnosticModeEnabled", prefs.loadDiagnosticAdhanTestState().diagnosticModeEnabled)
        assertEquals("Clearing diagnostic test must leave all 35 real alarms intact", 35, scheduledRealAdhans().size)
    }

    @Test
    fun `12 AdhanAlarmService still runs playback path without crashing when POST_NOTIFICATIONS is denied`() {
        shadowOf(appContext).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        if (alarmUri != null) {
            ShadowMediaPlayer.addMediaInfo(
                DataSource.toDataSource(appContext, alarmUri),
                ShadowMediaPlayer.MediaInfo(10_000, 0)
            )
        }

        val intent = Intent(appContext, AdhanAlarmService::class.java).apply {
            action = AdhanAlarmService.ACTION_START_ADHAN
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, PrayerKey.FAJR.nameAr)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, "system_alarm")
            putExtra(AdhanAlarmActivity.EXTRA_CITY_NAME, "طرابلس")
            putExtra(AdhanAlarmActivity.EXTRA_IS_TEST, false)
            putExtra(AlarmScheduler.EXTRA_PRAYER_KEY, PrayerKey.FAJR.name)
            putExtra(AlarmScheduler.EXTRA_SCHEDULED_AT_MILLIS, System.currentTimeMillis())
            putExtra(AlarmScheduler.EXTRA_LOG_ID, "no_notif_perm_test")
        }

        val controller = Robolectric.buildService(AdhanAlarmService::class.java, intent)
        val service = controller.create().startCommand(0, 1).get()
        val entry = prefs.loadAdhanLogs().firstOrNull { it.id == "no_notif_perm_test" }
        assertNotNull("Service must still record audio playback attempt when POST_NOTIFICATIONS is denied", entry)
        assertTrue(
            "Audio must still attempt/start playback without notification permission, got status=${entry?.audioStatus}",
            entry?.audioStatus?.contains("بدأ الصوت") == true
        )

        service.onStartCommand(
            Intent(appContext, AdhanAlarmService::class.java).setAction(AdhanAlarmService.ACTION_STOP_ADHAN),
            0,
            2
        )
        controller.destroy()
    }

    @Test
    fun `13 secondary failures in WorkManager audio prefetch and widget do not prevent 35 real prayer alarms`() {
        clearScheduledAlarms()
        prefs.update { it.copy(muezzinId = "alafasy") }
        BootReceiver.ensurePeriodicWork = { throw IllegalStateException("WorkManager boom") }
        BootReceiver.enqueueAudioPrefetchAction = { _, _ -> throw RuntimeException("Prefetch boom") }
        BootReceiver.requestWidgetUpdate = { throw IllegalStateException("Widget boom") }

        sendBootBroadcast(Intent.ACTION_BOOT_COMPLETED)

        val realAdhans = scheduledRealAdhans()
        assertEquals("Secondary failures must never block keeping all 35 real prayer alarms", 35, realAdhans.size)
        assertEquals(35, realAdhans.map { it.second }.toSet().size)
    }

    @Test
    fun `14 BOOT_COMPLETED invokes rescheduleAll directly logs failures and schedules 35 alarms without POST_NOTIFICATIONS`() {
        // Part A: verify rescheduleAll is invoked directly on BOOT_COMPLETED even with POST_NOTIFICATIONS denied
        shadowOf(appContext).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        clearScheduledAlarms()
        var rescheduleCallCount = 0
        var lastReturnedCount = -1
        BootReceiver.rescheduleAllAction = { ctx ->
            rescheduleCallCount++
            val count = AlarmScheduler.rescheduleAll(ctx)
            lastReturnedCount = count
            count
        }

        sendBootBroadcast(Intent.ACTION_BOOT_COMPLETED)
        assertEquals("BOOT_COMPLETED must invoke rescheduleAll directly once", 1, rescheduleCallCount)
        assertEquals("rescheduleAll must return 35 scheduled Adhan alarms", 35, lastReturnedCount)
        assertEquals("Denying POST_NOTIFICATIONS must never delete or skip prayer alarms", 35, scheduledRealAdhans().size)

        // Part B: verify rescheduleAll failure is explicitly recorded in app preferences and app Adhan log
        prefs.clearAdhanLogs()
        BootReceiver.rescheduleAllAction = { throw SecurityException("simulated alarm failure") }
        sendBootBroadcast(Intent.ACTION_BOOT_COMPLETED)

        val scheduleInfo = prefs.loadLastAlarmScheduleInfo()
        assertTrue(
            "Failure must be written into last alarm schedule info, got: $scheduleInfo",
            scheduleInfo.contains("فشل إعادة جدولة الأذان") && scheduleInfo.contains("SecurityException")
        )
        val errorLog = prefs.loadAdhanLogs().firstOrNull { it.prayerKey == "BOOT" }
        assertNotNull("Failure must be recorded in app Adhan log", errorLog)
        assertTrue(errorLog?.error?.contains("simulated alarm failure") == true)
    }
}

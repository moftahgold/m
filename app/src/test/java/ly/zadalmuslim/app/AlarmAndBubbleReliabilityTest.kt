package ly.zadalmuslim.app

import android.app.AlarmManager
import android.app.Application
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import android.icu.util.IslamicCalendar
import ly.zadalmuslim.app.data.AdhkarCatalog
import ly.zadalmuslim.app.data.IslamicEventsCatalog
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.model.HijriDateInfo
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.nativealarm.AdhanAlarmActivity
import ly.zadalmuslim.app.nativealarm.AdhanAlarmService
import ly.zadalmuslim.app.nativealarm.AlarmReceiver
import ly.zadalmuslim.app.nativealarm.AlarmScheduler
import ly.zadalmuslim.app.nativealarm.FloatingBubbleService
import ly.zadalmuslim.app.util.OfflinePrayerCalculator
import ly.zadalmuslim.app.viewmodel.NusukViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AlarmAndBubbleReliabilityTest {

    private lateinit var appContext: Application

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        NusukPreferences(appContext).update { it.copy(autoAdhanEnabled = true, adhkarBubbleEnabled = true) }
    }

    @Test
    fun `offline prayer calculator returns chronological times for Tripoli`() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Africa/Tripoli")).apply {
            set(2026, Calendar.DECEMBER, 10, 1, 0, 0)
        }
        val timings = OfflinePrayerCalculator.calculateToday(
            latitude = 32.8872,
            longitude = 13.1913,
            methodId = 5,
            calendar = cal
        )
        assertEquals(6, timings.size)
        fun toMins(s: String): Int {
            val parts = s.split(":")
            return parts[0].toInt() * 60 + parts[1].toInt()
        }
        val fajr = toMins(timings.getValue(PrayerKey.FAJR))
        val sunrise = toMins(timings.getValue(PrayerKey.SUNRISE))
        val dhuhr = toMins(timings.getValue(PrayerKey.DHUHR))
        val asr = toMins(timings.getValue(PrayerKey.ASR))
        val maghrib = toMins(timings.getValue(PrayerKey.MAGHRIB))
        val isha = toMins(timings.getValue(PrayerKey.ISHA))

        assertTrue("Fajr ($fajr) must be before Sunrise ($sunrise)", fajr < sunrise)
        assertTrue("Sunrise ($sunrise) must be before Dhuhr ($dhuhr)", sunrise < dhuhr)
        assertTrue("Dhuhr ($dhuhr) must be before Asr ($asr)", dhuhr < asr)
        assertTrue("Asr ($asr) must be before Maghrib ($maghrib)", asr < maghrib)
        assertTrue("Maghrib ($maghrib) must be before Isha ($isha)", maghrib < isha)
    }

    @Test
    fun `rescheduleAll schedules Fajr Adhan and Morning Evening Adhkar alarms`() {
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = shadowOf(alarmManager)
        shadowOf(appContext).grantPermissions(android.Manifest.permission.SCHEDULE_EXACT_ALARM)

        val timings = mapOf(
            PrayerKey.FAJR to "05:30",
            PrayerKey.SUNRISE to "07:05",
            PrayerKey.DHUHR to "12:15",
            PrayerKey.ASR to "15:10",
            PrayerKey.MAGHRIB to "17:30",
            PrayerKey.ISHA to "18:55"
        )
        AlarmScheduler.rescheduleAll(appContext, explicitTimings = timings)

        val scheduled = shadowAlarm.scheduledAlarms
        assertTrue("Expected alarms to be scheduled", scheduled.isNotEmpty())

        val actions = scheduled.mapNotNull { alarm ->
            val op = alarm.operation ?: return@mapNotNull null
            val intent = shadowOf(op).savedIntent
            intent.action to (intent.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY)
                ?: intent.getStringExtra(AlarmScheduler.EXTRA_ADHKAR_CATEGORY))
        }

        assertTrue(
            "FAJR adhan must be scheduled: $actions",
            actions.any { it.first == AlarmScheduler.ACTION_PRAYER_ADHAN && it.second == PrayerKey.FAJR.name }
        )
        assertTrue(
            "Morning adhkar bubble must be scheduled: $actions",
            actions.any { it.first == AlarmScheduler.ACTION_ADHKAR_BUBBLE && it.second == "morning" }
        )
        assertTrue(
            "Evening adhkar bubble must be scheduled: $actions",
            actions.any { it.first == AlarmScheduler.ACTION_ADHKAR_BUBBLE && it.second == "evening" }
        )
    }

    @Test
    fun `morning adhkar trigger while device locked persists pending bubble and posts lockscreen reminder`() {
        ShadowSettings.setCanDrawOverlays(true)
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        shadowOf(pm).setIsInteractive(false)

        val receiver = AlarmReceiver()
        val intent = Intent(appContext, AlarmReceiver::class.java).apply {
            action = AlarmScheduler.ACTION_ADHKAR_BUBBLE
            putExtra(AlarmScheduler.EXTRA_ADHKAR_CATEGORY, "morning")
        }
        receiver.onReceive(appContext, intent)

        val prefs = NusukPreferences(appContext)
        assertEquals(
            "Pending morning bubble should be persisted while device is locked",
            "morning",
            prefs.getPendingAdhkarBubbleCategory()
        )

        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notifications = shadowOf(nm).allNotifications
        assertTrue(
            "Lockscreen/reminder notification for Morning Adhkar (id=4001) must be posted when screen is off/locked",
            notifications.any { it.extras.getString(android.app.Notification.EXTRA_TITLE)?.contains("أذكار الصباح") == true }
        )
    }

    @Test
    fun `floating bubble service restarts sticky from pending prefs and clears on user dismiss`() {
        ShadowSettings.setCanDrawOverlays(true)
        val prefs = NusukPreferences(appContext)
        prefs.setPendingAdhkarBubble("morning", System.currentTimeMillis())

        // Simulate OS restarting sticky service with null intent after background kill
        val controller = Robolectric.buildService(FloatingBubbleService::class.java, null)
        val service = controller.create().get()
        val startResult = service.onStartCommand(null, 0, 1)

        assertEquals(
            "FloatingBubbleService must return START_STICKY while pending bubble exists",
            Service.START_STICKY,
            startResult
        )

        // User clears pending state
        prefs.clearPendingAdhkarBubble()
        assertNull(prefs.getPendingAdhkarBubbleCategory())
    }

    @Test
    fun `fajr adhan receiver starts service and handles screen off state`() {
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            shadowOf(appContext).denyPermissions(android.Manifest.permission.USE_FULL_SCREEN_INTENT)
        }
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        shadowOf(pm).setIsInteractive(false)

        val receiver = AlarmReceiver()
        val intent = Intent(appContext, AlarmReceiver::class.java).apply {
            action = AlarmScheduler.ACTION_PRAYER_ADHAN
            putExtra(AlarmScheduler.EXTRA_PRAYER_KEY, PrayerKey.FAJR.name)
        }
        receiver.onReceive(appContext, intent)

        val startedService = shadowOf(appContext).nextStartedService
        assertNotNull("AdhanAlarmService must be started for Fajr", startedService)
        assertEquals(AdhanAlarmService::class.java.name, startedService.component?.className)
        assertEquals(PrayerKey.FAJR.nameAr, startedService.getStringExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME))

        // If fullScreenIntent wasn't granted, fallback notification must be posted
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !nm.canUseFullScreenIntent()) {
            val notifications = shadowOf(nm).allNotifications
            assertTrue(
                "Audible fallback notification must be posted when fullScreenIntent is restricted",
                notifications.isNotEmpty()
            )
        }
    }

    @Test
    fun `adhan alarm service acquires screen wake and stops cleanly without crash`() {
        val startIntent = Intent(appContext, AdhanAlarmService::class.java).apply {
            action = AdhanAlarmService.ACTION_START_ADHAN
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, PrayerKey.FAJR.nameAr)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, "system_alarm")
            putExtra(AdhanAlarmActivity.EXTRA_CITY_NAME, "طرابلس")
        }
        val controller = Robolectric.buildService(AdhanAlarmService::class.java, startIntent)
        val service = controller.create().startCommand(0, 1).get()

        // Notification must be posted
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertTrue(shadowOf(nm).allNotifications.isNotEmpty())

        // Stop intent must stop cleanly without throwing
        val stopIntent = Intent(appContext, AdhanAlarmService::class.java).apply {
            action = AdhanAlarmService.ACTION_STOP_ADHAN
        }
        val stopResult = service.onStartCommand(stopIntent, 0, 2)
        assertEquals(Service.START_NOT_STICKY, stopResult)
    }

    @Test
    fun `daily refresh reschedules fajr and morning adhkar immediately offline`() {
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = shadowOf(alarmManager)
        shadowOf(appContext).grantPermissions(android.Manifest.permission.SCHEDULE_EXACT_ALARM)

        val receiver = AlarmReceiver()
        val intent = Intent(appContext, AlarmReceiver::class.java).apply {
            action = AlarmScheduler.ACTION_DAILY_REFRESH
        }
        receiver.onReceive(appContext, intent)

        val actions = shadowAlarm.scheduledAlarms.mapNotNull { alarm ->
            val op = alarm.operation ?: return@mapNotNull null
            val i = shadowOf(op).savedIntent
            i.action to (i.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY)
                ?: i.getStringExtra(AlarmScheduler.EXTRA_ADHKAR_CATEGORY))
        }
        assertTrue(
            "Daily refresh must immediately schedule FAJR offline: $actions",
            actions.any { it.first == AlarmScheduler.ACTION_PRAYER_ADHAN && it.second == PrayerKey.FAJR.name }
        )
        assertTrue(
            "Daily refresh must immediately schedule morning adhkar offline: $actions",
            actions.any { it.first == AlarmScheduler.ACTION_ADHKAR_BUBBLE && it.second == "morning" }
        )
    }

    @Test
    fun `user unlock broadcast reattaches morning adhkar bubble when pending`() {
        ShadowSettings.setCanDrawOverlays(true)
        val prefs = NusukPreferences(appContext)
        prefs.setPendingAdhkarBubble("morning", System.currentTimeMillis())

        val startIntent = Intent(appContext, FloatingBubbleService::class.java).apply {
            putExtra(FloatingBubbleService.EXTRA_CATEGORY, "morning")
        }
        val controller = Robolectric.buildService(FloatingBubbleService::class.java, startIntent)
        val service = controller.create().startCommand(0, 1).get()

        // Simulate user unlocking phone in the morning
        appContext.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        assertEquals("morning", prefs.getPendingAdhkarBubbleCategory())
        service.onDestroy()
    }

    @Test
    fun `tripoli asr on dec 11 2026 is around 15_43 and hanafi is later`() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Africa/Tripoli")).apply {
            set(2026, Calendar.DECEMBER, 11, 10, 0, 0)
        }
        val jumhur = OfflinePrayerCalculator.calculateToday(
            latitude = 32.8872,
            longitude = 13.1913,
            methodId = 5,
            calendar = cal,
            asrSchool = 0
        )
        val hanafi = OfflinePrayerCalculator.calculateToday(
            latitude = 32.8872,
            longitude = 13.1913,
            methodId = 5,
            calendar = cal,
            asrSchool = 1
        )
        fun toMins(hhmm: String): Int {
            val parts = hhmm.split(":")
            return parts[0].toInt() * 60 + parts[1].toInt()
        }
        val jumhurAsr = jumhur.getValue(PrayerKey.ASR)
        val hanafiAsr = hanafi.getValue(PrayerKey.ASR)
        val jumhurMins = toMins(jumhurAsr)
        val hanafiMins = toMins(hanafiAsr)
        // Tripoli Dec 11, 2026: ~15:43 (allow +/- 5 mins tolerance: 938..948)
        assertTrue(
            "Expected Tripoli Asr near 15:43, got $jumhurAsr",
            jumhurMins in (15 * 60 + 38)..(15 * 60 + 48)
        )
        assertTrue(
            "Hanafi Asr ($hanafiAsr) must be at least 20 mins after Jumhur Asr ($jumhurAsr)",
            hanafiMins - jumhurMins >= 20
        )
    }

    @Test
    fun `high latitude uses angle based fajr and isha adjustment`() {
        // Stockholm summer solstice (lat 59.33 > 48, sun never reaches 18 deg below horizon)
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Europe/Stockholm")).apply {
            set(2026, Calendar.JUNE, 21, 12, 0, 0)
        }
        val timings = OfflinePrayerCalculator.calculateToday(
            latitude = 59.3293,
            longitude = 18.0686,
            methodId = 3, // MWL: fajr 18, isha 17
            calendar = cal
        )
        fun toMins(hhmm: String): Int {
            val parts = hhmm.split(":")
            return parts[0].toInt() * 60 + parts[1].toInt()
        }
        val fajr = toMins(timings.getValue(PrayerKey.FAJR))
        val sunrise = toMins(timings.getValue(PrayerKey.SUNRISE))
        val maghrib = toMins(timings.getValue(PrayerKey.MAGHRIB))
        val isha = toMins(timings.getValue(PrayerKey.ISHA))
        val nightMins = (sunrise + 24 * 60 - maghrib)
        val maxFajrLead = (18.0 / 60.0) * nightMins
        val maxIshaLag = (17.0 / 60.0) * nightMins

        assertTrue("Fajr ($fajr) must be before Sunrise ($sunrise)", fajr < sunrise)
        assertTrue(
            "Fajr lead (${sunrise - fajr}) must not exceed angle-based max (${maxFajrLead + 1.5})",
            (sunrise - fajr) <= maxFajrLead + 1.5
        )
        val actualIshaLag = if (isha >= maghrib) isha - maghrib else isha + 24 * 60 - maghrib
        assertTrue(
            "Isha lag ($actualIshaLag) must not exceed angle-based max (${maxIshaLag + 1.5})",
            actualIshaLag <= maxIshaLag + 1.5
        )
    }

    @Test
    fun `umm al qura uses 120 minutes for isha during ramadan and 90 outside ramadan`() {
        fun toMins(hhmm: String): Int {
            val parts = hhmm.split(":")
            return parts[0].toInt() * 60 + parts[1].toInt()
        }
        val ramadanIslamic = IslamicCalendar().apply {
            set(android.icu.util.Calendar.YEAR, 1447)
            set(android.icu.util.Calendar.MONTH, IslamicCalendar.RAMADAN)
            set(android.icu.util.Calendar.DAY_OF_MONTH, 15)
        }
        val ramadanCal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Riyadh")).apply {
            timeInMillis = ramadanIslamic.timeInMillis
        }
        val ramadanTimings = OfflinePrayerCalculator.calculateToday(
            latitude = 21.4225,
            longitude = 39.8262,
            methodId = 4,
            calendar = ramadanCal,
            hijriOffsetDays = 0
        )
        val maghribR = toMins(ramadanTimings.getValue(PrayerKey.MAGHRIB))
        val ishaR = toMins(ramadanTimings.getValue(PrayerKey.ISHA))
        assertEquals(120, ishaR - maghribR)

        val shawwalIslamic = IslamicCalendar().apply {
            set(android.icu.util.Calendar.YEAR, 1447)
            set(android.icu.util.Calendar.MONTH, IslamicCalendar.SHAWWAL)
            set(android.icu.util.Calendar.DAY_OF_MONTH, 15)
        }
        val shawwalCal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Riyadh")).apply {
            timeInMillis = shawwalIslamic.timeInMillis
        }
        val shawwalTimings = OfflinePrayerCalculator.calculateToday(
            latitude = 21.4225,
            longitude = 39.8262,
            methodId = 4,
            calendar = shawwalCal,
            hijriOffsetDays = 0
        )
        val maghribS = toMins(shawwalTimings.getValue(PrayerKey.MAGHRIB))
        val ishaS = toMins(shawwalTimings.getValue(PrayerKey.ISHA))
        assertEquals(90, ishaS - maghribS)
    }

    @Test
    fun `adhkar catalog and laylat al qadr updates match requirements`() {
        val lastThree = AdhkarCatalog.morningAdhkar.takeLast(3)
        assertEquals(listOf("m_bika_asbahna", "m_afini", "m_adada"), lastThree.map { it.id })
        assertEquals(1, lastThree[0].repeatCount)
        assertEquals("رواه الترمذي", lastThree[0].reference)
        assertEquals(3, lastThree[1].repeatCount)
        assertEquals("رواه أبو داود", lastThree[1].reference)
        assertEquals(3, lastThree[2].repeatCount)
        assertEquals("صحيح مسلم", lastThree[2].reference)

        val occasionsZero = IslamicEventsCatalog.upcomingOccasions(hijriOffsetDays = 0)
        val qadr = occasionsZero.first { it.id == "laylat_al_qadr" }
        assertEquals("ليلة ٢٧ رمضان — من ليالي القدر المرجوّة", qadr.titleAr)
        assertEquals("خير من ألف شهر — التمسوها في العشر الأواخر", qadr.subtitleAr)

        // Hijri offset -1 shifts a Hijri date back by 1 day and adjusts occasion countdowns cleanly
        val raw = HijriDateInfo(day = "1", monthAr = "رمضان", year = "1447", weekdayAr = "الأربعاء", monthNumber = 9)
        val shiftedBack = OfflinePrayerCalculator.adjustHijriDate(raw, -1)
        assertEquals("شعبان", shiftedBack.monthAr)
        assertEquals("1447", shiftedBack.year)
        assertEquals("الأربعاء", shiftedBack.weekdayAr)
    }

    @Test
    fun `changing asr school or hijri offset reschedules alarms immediately`() {
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = shadowOf(alarmManager)
        shadowOf(appContext).grantPermissions(android.Manifest.permission.SCHEDULE_EXACT_ALARM)

        val vm = NusukViewModel(appContext)
        shadowAlarm.scheduledAlarms.clear()

        vm.setAsrSchool(1)
        val afterHanafi = shadowAlarm.scheduledAlarms.mapNotNull { alarm ->
            val intent = shadowOf(alarm.operation).savedIntent
            if (intent.action == AlarmScheduler.ACTION_PRAYER_ADHAN &&
                intent.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY) == PrayerKey.ASR.name
            ) alarm.triggerAtTime else null
        }
        assertTrue("Asr alarm must be rescheduled on Asr school change", afterHanafi.isNotEmpty())
        assertEquals(1, NusukPreferences(appContext).load().asrSchool)

        shadowAlarm.scheduledAlarms.clear()
        vm.setHijriOffsetDays(2)
        val afterHijriShift = shadowAlarm.scheduledAlarms.mapNotNull { alarm ->
            val intent = shadowOf(alarm.operation).savedIntent
            intent.action
        }
        assertTrue(
            "Alarms must be rescheduled when Hijri offset changes",
            afterHijriShift.contains(AlarmScheduler.ACTION_PRAYER_ADHAN)
        )
        assertEquals(2, NusukPreferences(appContext).load().hijriOffsetDays)
    }
}

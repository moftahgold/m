package ly.zadalmuslim.app

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import kotlinx.coroutines.runBlocking
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.data.SettingsRepository
import ly.zadalmuslim.app.nativealarm.AlarmSafetyCheckWorker
import ly.zadalmuslim.app.nativealarm.AlarmScheduler
import ly.zadalmuslim.app.nativealarm.BootReceiver
import ly.zadalmuslim.app.viewmodel.SettingsViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BootRecoveryAndSafetyStage4Test {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        BootReceiver.resetHooksForTests()
        AlarmSafetyCheckWorker.resetHookForTests()
        NusukPreferences(app).update {
            it.copy(
                autoAdhanEnabled = true,
                oemGuideShown = false
            )
        }
    }

    @After
    fun tearDown() {
        BootReceiver.resetHooksForTests()
        AlarmSafetyCheckWorker.resetHookForTests()
    }

    @Test
    fun `boot receiver persists successful boot receipt with scheduled alarm count`() {
        val safetyCalled = AtomicInteger(0)
        BootReceiver.rescheduleAllAction = { 35 }
        BootReceiver.ensurePeriodicWork = {}
        BootReceiver.ensureSafetyCheckWork = { safetyCalled.incrementAndGet() }
        BootReceiver.requestWidgetUpdate = {}

        val receiver = BootReceiver()
        receiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertTrue(BootReceiver.awaitPendingWork(5_000L))

        val prefs = NusukPreferences(app)
        val receipt = runBlocking { prefs.diagnosticsRepository.getBootReceiptFromDb() }
        assertNotNull(receipt)
        assertTrue(receipt!!.rescheduleSucceeded)
        assertEquals(35, receipt.scheduledAlarmCount)
        assertEquals(Intent.ACTION_BOOT_COMPLETED, receipt.lastBootAction)
        assertEquals(1, safetyCalled.get())
    }

    @Test
    fun `boot receiver persists failed boot receipt when reschedule throws`() {
        BootReceiver.rescheduleAllAction = { throw IllegalStateException("alarm failure") }
        BootReceiver.ensurePeriodicWork = {}
        BootReceiver.ensureSafetyCheckWork = {}
        BootReceiver.requestWidgetUpdate = {}

        val receiver = BootReceiver()
        receiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertTrue(BootReceiver.awaitPendingWork(5_000L))

        val prefs = NusukPreferences(app)
        val receipt = runBlocking { prefs.diagnosticsRepository.getBootReceiptFromDb() }
        assertNotNull(receipt)
        assertFalse(receipt!!.rescheduleSucceeded)
        assertEquals(0, receipt.scheduledAlarmCount)
        assertEquals(Intent.ACTION_BOOT_COMPLETED, receipt.lastBootAction)
    }

    @Test
    fun `safety worker reschedules when scheduled alarms are missing`() = runBlocking {
        // Clear existing prayer alarms via production path, then re-enable autoAdhan
        NusukPreferences(app).update { it.copy(autoAdhanEnabled = false) }
        AlarmScheduler.rescheduleAll(app)
        NusukPreferences(app).update { it.copy(autoAdhanEnabled = true) }

        val rescheduled = AtomicInteger(0)
        AlarmSafetyCheckWorker.rescheduleAction = {
            rescheduled.incrementAndGet()
            35
        }

        val worker = TestListenableWorkerBuilder<AlarmSafetyCheckWorker>(app).build()
        val result = worker.doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(1, rescheduled.get())
    }

    @Test
    fun `safety worker skips rescheduling when all expected alarms exist`() = runBlocking {
        AlarmScheduler.rescheduleAll(app)
        val rescheduled = AtomicInteger(0)
        AlarmSafetyCheckWorker.rescheduleAction = {
            rescheduled.incrementAndGet()
            0
        }

        val worker = TestListenableWorkerBuilder<AlarmSafetyCheckWorker>(app).build()
        val result = worker.doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(0, rescheduled.get())
    }

    @Test
    fun `safety worker skips rescheduling when auto adhan is disabled`() = runBlocking {
        NusukPreferences(app).update { it.copy(autoAdhanEnabled = false) }
        AlarmScheduler.rescheduleAll(app)
        val rescheduled = AtomicInteger(0)
        AlarmSafetyCheckWorker.rescheduleAction = {
            rescheduled.incrementAndGet()
            0
        }

        val worker = TestListenableWorkerBuilder<AlarmSafetyCheckWorker>(app).build()
        val result = worker.doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(0, rescheduled.get())
    }

    @Test
    fun `oem guide dialog displays only once and persists shown flag`() {
        val prefs = NusukPreferences(app)
        prefs.update { it.copy(oemGuideShown = false) }
        val settingsRepo = SettingsRepository(prefs)
        val vm = SettingsViewModel(app, settingsRepo)

        vm.maybeShowOemGuideOnce()
        assertTrue(vm.uiState.value.showOemGuideDialog)
        assertTrue(prefs.load().oemGuideShown)

        vm.dismissOemGuideDialog()
        assertFalse(vm.uiState.value.showOemGuideDialog)

        vm.maybeShowOemGuideOnce()
        assertFalse(vm.uiState.value.showOemGuideDialog)
    }

    @Test
    fun `boot receiver posts silent missed prayer notification once with dedup guard`() {
        val prefs = NusukPreferences(app)
        val tz = java.util.TimeZone.getTimeZone("Africa/Tripoli")
        val dayFmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply { timeZone = tz }
        val cal = java.util.Calendar.getInstance(tz).apply {
            set(2026, java.util.Calendar.JUNE, 15, 13, 30, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val bootNowMillis = cal.timeInMillis
        val twoHoursEarlier = bootNowMillis - 2L * 60L * 60L * 1000L // 11:30 (before Dhuhr 13:00)

        prefs.update {
            it.copy(
                autoAdhanEnabled = true,
                timeZoneId = tz.id,
                use24HourFormat = true
            )
        }
        prefs.saveCachedTimings(
            timings = mapOf(
                ly.zadalmuslim.app.model.PrayerKey.FAJR to "04:15",
                ly.zadalmuslim.app.model.PrayerKey.SUNRISE to "05:55",
                ly.zadalmuslim.app.model.PrayerKey.DHUHR to "13:00",
                ly.zadalmuslim.app.model.PrayerKey.ASR to "16:40",
                ly.zadalmuslim.app.model.PrayerKey.MAGHRIB to "20:15",
                ly.zadalmuslim.app.model.PrayerKey.ISHA to "21:45"
            ),
            hijriDay = "1",
            hijriMonth = "محرم",
            hijriYear = "1448",
            weekdayAr = "الإثنين",
            gregorianDate = dayFmt.format(java.util.Date(bootNowMillis)),
            nowMillis = twoHoursEarlier,
            timeZone = tz
        )

        BootReceiver.nowMillisProvider = { bootNowMillis }
        BootReceiver.rescheduleAllAction = { 35 }
        BootReceiver.ensurePeriodicWork = {}
        BootReceiver.ensureSafetyCheckWork = {}
        BootReceiver.requestWidgetUpdate = {}

        val nm = app.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        nm.cancelAll()

        val receiver = BootReceiver()
        receiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertTrue(BootReceiver.awaitPendingWork(5_000L))

        val expectedTitle = app.getString(
            R.string.missed_prayer_notif_title,
            app.getString(ly.zadalmuslim.app.model.PrayerKey.DHUHR.labelResId)
        )
        val firstPass = org.robolectric.Shadows.shadowOf(nm).allNotifications.filter {
            it.extras.getCharSequence("android.title")?.toString() == expectedTitle
        }
        assertEquals("Expected exactly one missed-prayer notification", 1, firstPass.size)
        val body = firstPass.first().extras.getCharSequence("android.text")?.toString().orEmpty()
        assertTrue("Expected scheduled time in body: $body", body.contains("13:00"))
        assertFalse("Did not expect long-gap note for 2h gap: $body", body.contains(app.getString(R.string.missed_prayer_notif_long_gap_note)))

        // Second boot should be suppressed by tryClaimAlarmDelivery dedup guard
        nm.cancelAll()
        receiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertTrue(BootReceiver.awaitPendingWork(5_000L))
        val secondPass = org.robolectric.Shadows.shadowOf(nm).allNotifications.filter {
            it.extras.getCharSequence("android.title")?.toString() == expectedTitle
        }
        assertEquals("Expected duplicate missed-prayer notification to be suppressed", 0, secondPass.size)
    }

    @Test
    fun `boot receiver appends long-gap warning when device was off over 4 hours`() {
        val prefs = NusukPreferences(app)
        val tz = java.util.TimeZone.getTimeZone("Africa/Tripoli")
        val dayFmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply { timeZone = tz }
        val cal = java.util.Calendar.getInstance(tz).apply {
            set(2026, java.util.Calendar.JUNE, 16, 17, 30, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val bootNowMillis = cal.timeInMillis
        val sixHoursEarlier = bootNowMillis - 6L * 60L * 60L * 1000L // 11:30 (crosses Dhuhr & Asr)

        prefs.update {
            it.copy(
                autoAdhanEnabled = true,
                timeZoneId = tz.id,
                use24HourFormat = true
            )
        }
        prefs.saveCachedTimings(
            timings = mapOf(
                ly.zadalmuslim.app.model.PrayerKey.FAJR to "04:15",
                ly.zadalmuslim.app.model.PrayerKey.SUNRISE to "05:55",
                ly.zadalmuslim.app.model.PrayerKey.DHUHR to "13:00",
                ly.zadalmuslim.app.model.PrayerKey.ASR to "16:40",
                ly.zadalmuslim.app.model.PrayerKey.MAGHRIB to "20:15",
                ly.zadalmuslim.app.model.PrayerKey.ISHA to "21:45"
            ),
            hijriDay = "2",
            hijriMonth = "محرم",
            hijriYear = "1448",
            weekdayAr = "الثلاثاء",
            gregorianDate = dayFmt.format(java.util.Date(bootNowMillis)),
            nowMillis = sixHoursEarlier,
            timeZone = tz
        )

        BootReceiver.nowMillisProvider = { bootNowMillis }
        BootReceiver.rescheduleAllAction = { 35 }
        BootReceiver.ensurePeriodicWork = {}
        BootReceiver.ensureSafetyCheckWork = {}
        BootReceiver.requestWidgetUpdate = {}

        val nm = app.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        nm.cancelAll()

        BootReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertTrue(BootReceiver.awaitPendingWork(5_000L))

        val expectedTitle = app.getString(
            R.string.missed_prayer_notif_title,
            app.getString(ly.zadalmuslim.app.model.PrayerKey.ASR.labelResId)
        )
        val matched = org.robolectric.Shadows.shadowOf(nm).allNotifications.firstOrNull {
            it.extras.getCharSequence("android.title")?.toString() == expectedTitle
        }
        assertNotNull("Expected missed Asr notification", matched)
        val body = matched!!.extras.getCharSequence("android.text")?.toString().orEmpty()
        assertTrue(
            "Expected long-gap warning in body: $body",
            body.contains(app.getString(R.string.missed_prayer_notif_long_gap_note))
        )
    }
}

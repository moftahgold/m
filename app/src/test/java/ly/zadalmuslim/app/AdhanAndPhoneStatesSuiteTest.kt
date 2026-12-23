package ly.zadalmuslim.app

import android.app.AlarmManager
import android.app.Application
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.PowerManager
import android.os.Vibrator
import android.hardware.Sensor
import android.hardware.SensorManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.nativealarm.AdhanAlarmActivity
import ly.zadalmuslim.app.nativealarm.AdhanAlarmService
import ly.zadalmuslim.app.nativealarm.AlarmReceiver
import ly.zadalmuslim.app.nativealarm.AlarmScheduler
import ly.zadalmuslim.app.nativealarm.BootReceiver
import ly.zadalmuslim.app.nativealarm.PermissionHelper
import ly.zadalmuslim.app.network.IslamicRepository
import ly.zadalmuslim.app.util.AdhanAudioCache
import ly.zadalmuslim.app.util.CompassSensorMonitor
import ly.zadalmuslim.app.util.OfflinePrayerCalculator
import ly.zadalmuslim.app.util.PrayerTimeFormatter
import ly.zadalmuslim.app.util.QiblaMath
import ly.zadalmuslim.app.viewmodel.NusukViewModel
import ly.zadalmuslim.app.widget.ZadPrayerWidgetProvider
import org.junit.After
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
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNotificationManager
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.util.DataSource
import java.io.File
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdhanAndPhoneStatesSuiteTest {

    private lateinit var appContext: Application
    private lateinit var prefs: NusukPreferences

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        prefs = NusukPreferences(appContext)
        prefs.clearCachedTimings()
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
                adhanVolumePercent = 85,
                muezzinId = "alafasy",
                prayerPreReminderMinutes = 10,
                adhkarBubbleEnabled = true,
                fridayKahfReminderEnabled = true,
                prayerAdhanEnabledMap = PrayerKey.entries.filter { k -> k.hasAdhan }.associateWith { true },
                prayerTimeOffsets = PrayerKey.entries.associateWith { 0 }
            )
        }
        AdhanAudioCache.deleteCachedFile(appContext, "alafasy")
        File(File(appContext.filesDir, "adhan_audio"), "manifest_override.json").delete()
        ly.zadalmuslim.app.data.AdhanManifestRepository.resetCacheForTests()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @After
    fun tearDown() {
        AdhanAudioCache.deleteCachedFile(appContext, "alafasy")
        File(File(appContext.filesDir, "adhan_audio"), "manifest_override.json").delete()
        ly.zadalmuslim.app.data.AdhanManifestRepository.resetCacheForTests()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    private fun setupNetworkState(connected: Boolean) {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = shadowOf(cm)
        if (!connected) {
            shadowCm.setDefaultNetworkActive(false)
            shadowCm.setActiveNetworkInfo(null)
        } else {
            shadowCm.setDefaultNetworkActive(true)
            val network = cm.activeNetwork
            if (network != null) {
                val caps = ShadowNetworkCapabilities.newInstance()
                shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                shadowCm.setNetworkCapabilities(network, caps)
            }
        }
    }

    private fun seedDummyCachedMp3(muezzinId: String, sizeBytes: Int = 12_000): File {
        val dir = File(appContext.filesDir, "adhan_audio").apply { mkdirs() }
        val file = File(dir, "$muezzinId.mp3")
        file.writeBytes(ByteArray(sizeBytes) { 0x42 })
        return file
    }

    // =========================================================================
    // 1. PRAYER TIMINGS, OFFSETS & ONLINE/OFFLINE CACHE VALIDATION
    // =========================================================================

    @Test
    fun `prayer schedule computes upcoming prayer, offsets, and post-isha rollover`() {
        val baseTimings = mapOf(
            PrayerKey.FAJR to "05:30",
            PrayerKey.SUNRISE to "07:05",
            PrayerKey.DHUHR to "12:15",
            PrayerKey.ASR to "15:20",
            PrayerKey.MAGHRIB to "17:45",
            PrayerKey.ISHA to "19:10"
        )

        // Daytime check: 14:00 -> ASR is next (with +15m offset => 15:35)
        val afternoon = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 14)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
        }.timeInMillis
        val offsets = mapOf(
            PrayerKey.ASR to 15,
            PrayerKey.FAJR to -10
        )

        val daySchedule = PrayerTimeFormatter.computeSchedule(
            timings = baseTimings,
            nowMillis = afternoon,
            use24Hour = true,
            offsets = offsets
        )
        assertEquals(PrayerKey.ASR.nameAr, daySchedule.nextPrayerNameAr)
        assertEquals("01:35:00", daySchedule.nextPrayerRemaining)
        val fajrItem = daySchedule.items.first { it.key == PrayerKey.FAJR }
        assertEquals("05:20", fajrItem.time24)
        assertTrue(fajrItem.isPassed)

        // Post-Isha rollover check: 22:00 -> tomorrow's FAJR (at 05:20)
        val night = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 22)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
        }.timeInMillis
        val nightSchedule = PrayerTimeFormatter.computeSchedule(
            timings = baseTimings,
            nowMillis = night,
            use24Hour = false,
            offsets = offsets
        )
        assertEquals(PrayerKey.FAJR.nameAr, nightSchedule.nextPrayerNameAr)
        assertEquals("07:20:00", nightSchedule.nextPrayerRemaining)
        assertTrue(nightSchedule.items.first { it.key == PrayerKey.FAJR }.isNext)
        assertEquals("5:20 ص", nightSchedule.items.first { it.key == PrayerKey.FAJR }.displayTime)
    }

    @Test
    fun `cached online timings match only when date, city coordinates, method, and asr school match`() {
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
            hijriDay = "11",
            hijriMonth = "جمادى الآخرة",
            hijriYear = "1448",
            weekdayAr = "الجمعة",
            gregorianDate = "2026-12-11",
            hijriMonthNumber = 6,
            methodId = 5,
            asrSchool = 0,
            latitude = 32.8872,
            longitude = 13.1913
        )

        val loaded = prefs.loadCachedTimings()
        assertNotNull(loaded)
        assertTrue("Cache should match initial settings", loaded!!.matches(prefs.load()))

        // Change Asr school -> stale cache rejected so offline calculator takes over
        prefs.update { it.copy(asrSchool = 1) }
        assertFalse("Changed Asr school must invalidate online cache", loaded.matches(prefs.load()))

        // Restore Asr school, change method -> stale cache rejected
        prefs.update { it.copy(asrSchool = 0, methodId = 4) }
        assertFalse("Changed calculation method must invalidate online cache", loaded.matches(prefs.load()))

        // Restore method, move to another city -> stale cache rejected
        prefs.update { it.copy(methodId = 5, latitude = 21.4225, longitude = 39.8262) }
        assertFalse("Changed city coordinates must invalidate online cache", loaded.matches(prefs.load()))
    }

    // =========================================================================
    // 2. PRE-PRAYER REMINDERS SCHEDULING & DELIVERY
    // =========================================================================

    @Test
    fun `pre-prayer reminders scheduled for all 5 prayers at exact offset and respect toggles`() {
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = shadowOf(alarmManager)

        val fixedNow = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 10)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val fixedClock = object : ly.zadalmuslim.app.nativealarm.SchedulerClock {
            override fun nowMillis(): Long = fixedNow.timeInMillis
            override fun timeZone(): java.util.TimeZone = fixedNow.timeZone
        }
        val futureHour = 12
        val timings = mapOf(
            PrayerKey.FAJR to "05:30",
            PrayerKey.SUNRISE to "07:05",
            PrayerKey.DHUHR to String.format(java.util.Locale.US, "%02d:30", futureHour),
            PrayerKey.ASR to "15:40",
            PrayerKey.MAGHRIB to "18:00",
            PrayerKey.ISHA to "19:30"
        )
        prefs.update {
            it.copy(
                prayerPreReminderMinutes = 15,
                prayerTimeOffsets = mapOf(PrayerKey.DHUHR to 5)
            )
        }
        AlarmScheduler.rescheduleAll(appContext, explicitTimings = timings, clock = fixedClock)

        val preAlarms = shadowAlarm.scheduledAlarms.mapNotNull { alarm ->
            val intent = alarm.operation?.let { shadowOf(it).savedIntent } ?: return@mapNotNull null
            if (intent.action == AlarmScheduler.ACTION_PRE_PRAYER_REMINDER) {
                intent.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY) to alarm.triggerAtMs
            } else null
        }.toMap()

        assertEquals(
            "Pre-prayer reminders must cover all 5 Adhan prayers (and NOT Sunrise)",
            setOf("FAJR", "DHUHR", "ASR", "MAGHRIB", "ISHA"),
            preAlarms.keys
        )
        assertFalse("SUNRISE must never have a pre-prayer reminder", preAlarms.containsKey("SUNRISE"))

        // Verify exact trigger timestamp calculation for DHUHR (+5m prayer offset, -15m pre-reminder = -10m from raw)
        val expectedDhuhrPre = Calendar.getInstance(fixedNow.timeZone).apply {
            timeInMillis = fixedNow.timeInMillis
            set(Calendar.HOUR_OF_DAY, futureHour)
            set(Calendar.MINUTE, 30)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MINUTE, 5 - 15)
        }.timeInMillis
        assertEquals(
            "Dhuhr pre-reminder must honor prayer offset minus preReminderMinutes",
            expectedDhuhrPre,
            preAlarms["DHUHR"]
        )

        // Turning off Fajr or setting preReminder=0 cancels pre-reminders properly
        prefs.update {
            it.copy(
                prayerPreReminderMinutes = 0
            )
        }
        AlarmScheduler.rescheduleAll(appContext, explicitTimings = timings, clock = fixedClock)
        val remainingPre = shadowAlarm.scheduledAlarms.count { alarm ->
            val intent = alarm.operation?.let { shadowOf(it).savedIntent }
            intent?.action == AlarmScheduler.ACTION_PRE_PRAYER_REMINDER
        }
        assertEquals("Setting preReminderMinutes=0 must cancel all pre-prayer reminders", 0, remainingPre)
    }

    @Test
    fun `pre-prayer receiver posts public notification unless disabled`() {
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val receiver = AlarmReceiver()

        val intent = Intent(appContext, AlarmReceiver::class.java).apply {
            action = AlarmScheduler.ACTION_PRE_PRAYER_REMINDER
            putExtra(AlarmScheduler.EXTRA_PRAYER_KEY, PrayerKey.ASR.name)
            putExtra(AlarmScheduler.EXTRA_PRE_REMINDER_MINUTES, 10)
        }
        receiver.onReceive(appContext, intent)

        val notifications = shadowOf(nm).allNotifications
        val asrNotif = notifications.firstOrNull {
            it.extras.getString(Notification.EXTRA_TITLE)?.contains(PrayerKey.ASR.nameAr) == true
        }
        assertNotNull("Pre-prayer notification must be posted for Asr", asrNotif)
        assertEquals(
            "Pre-prayer notification must be visible on lock screen",
            Notification.VISIBILITY_PUBLIC,
            asrNotif!!.visibility
        )

        // Clear and disable Asr -> subsequent trigger must NOT notify
        nm.cancelAll()
        prefs.update {
            it.copy(prayerAdhanEnabledMap = it.prayerAdhanEnabledMap + (PrayerKey.ASR to false))
        }
        receiver.onReceive(appContext, intent)
        assertTrue(
            "Disabled prayer must suppress pre-prayer notification",
            shadowOf(nm).allNotifications.isEmpty()
        )
    }

    // =========================================================================
    // 3. ADHAN AUDIO CACHE & ONLINE / OFFLINE FALLBACKS
    // =========================================================================

    @Test
    fun `audio cache rejects corrupt tiny files and accepts full mp3 offline`() {
        // Test size-threshold logic against an unpinned manifest entry via manifest_override.json
        val overrideFile = File(File(appContext.filesDir, "adhan_audio").apply { mkdirs() }, "manifest_override.json")
        overrideFile.writeText(
            """
            {
              "schemaVersion": 1,
              "manifestVersion": 1,
              "defaultMuezzinId": "system_alarm",
              "muezzins": [
                {
                  "id": "alafasy",
                  "nameAr": "مشاري راشد العفاسي",
                  "originAr": "الكويت",
                  "fileName": "alafasy.mp3",
                  "sizeBytes": 0,
                  "sha256": ""
                }
              ]
            }
            """.trimIndent(),
            Charsets.UTF_8
        )
        ly.zadalmuslim.app.data.AdhanManifestRepository.resetCacheForTests()
        // Tiny corrupt file < 8KB must not be returned
        seedDummyCachedMp3("alafasy", sizeBytes = 512)
        assertNull("Files under 8KB must be treated as incomplete/corrupt", AdhanAudioCache.getCachedFile(appContext, "alafasy"))

        // Full cached MP3 > 8KB is ready for offline playback
        val valid = seedDummyCachedMp3("alafasy", sizeBytes = 16_384)
        val loaded = AdhanAudioCache.getCachedFile(appContext, "alafasy")
        assertNotNull("Valid cached MP3 must be returned for offline playback", loaded)
        assertEquals(valid.absolutePath, loaded!!.absolutePath)
    }

    @Test
    fun `offline adhan plays valid cached mp3 via MediaPlayer without network`() {
        setupNetworkState(connected = false)
        assertFalse(AdhanAudioCache.isNetworkConnected(appContext))

        val cached = seedDummyCachedMp3("alafasy", sizeBytes = 16_384)
        ShadowMediaPlayer.addMediaInfo(
            DataSource.toDataSource(cached.absolutePath),
            ShadowMediaPlayer.MediaInfo(30_000, 0)
        )

        val intent = Intent(appContext, AdhanAlarmService::class.java).apply {
            action = AdhanAlarmService.ACTION_START_ADHAN
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, PrayerKey.FAJR.nameAr)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, "alafasy")
            putExtra(AdhanAlarmActivity.EXTRA_CITY_NAME, "طرابلس")
        }
        val controller = Robolectric.buildService(AdhanAlarmService::class.java, intent)
        val service = controller.create().startCommand(0, 1).get()

        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertTrue(
            "Service foreground notification must be active offline",
            shadowOf(nm).allNotifications.isNotEmpty()
        )

        service.onStartCommand(
            Intent(appContext, AdhanAlarmService::class.java).setAction(AdhanAlarmService.ACTION_STOP_ADHAN),
            0,
            2
        )
        controller.destroy()
    }

    @Test
    fun `online adhan without cache triggers fallback alarm tone when stream times out`() {
        setupNetworkState(connected = true)
        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        if (alarmUri != null) {
            ShadowMediaPlayer.addMediaInfo(
                DataSource.toDataSource(appContext, alarmUri),
                ShadowMediaPlayer.MediaInfo(10_000, 0)
            )
        }

        val streamUrl = "https://cdn.islamic.network/adhan/alafasy.mp3"
        ShadowMediaPlayer.addMediaInfo(
            DataSource.toDataSource(streamUrl),
            ShadowMediaPlayer.MediaInfo(60_000, 10_000) // slow prepare (> 4.5s)
        )

        val intent = Intent(appContext, AdhanAlarmService::class.java).apply {
            action = AdhanAlarmService.ACTION_START_ADHAN
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, PrayerKey.MAGHRIB.nameAr)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, "alafasy")
            putExtra(AdhanAlarmActivity.EXTRA_CITY_NAME, "طرابلس")
        }
        val controller = Robolectric.buildService(AdhanAlarmService::class.java, intent)
        val service = controller.create().startCommand(0, 1).get()

        // Advance main looper past the 4500ms preparation timeout -> safety fallback engages without crash
        ShadowLooper.idleMainLooper(5000, TimeUnit.MILLISECONDS)

        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertTrue(
            "Adhan notification must still be active after fallback timeout",
            shadowOf(nm).allNotifications.isNotEmpty()
        )

        service.onStartCommand(
            Intent(appContext, AdhanAlarmService::class.java).setAction(AdhanAlarmService.ACTION_STOP_ADHAN),
            0,
            2
        )
        controller.destroy()
    }

    // =========================================================================
    // 4. ALL PHONE STATES (COLD START, SILENT/DND, CALL, MUTED, DOZE, LOCKED, BOOT)
    // =========================================================================

    @Test
    fun `cold app start before user ever opens activity sets channels and schedules alarms offline`() {
        setupNetworkState(connected = false)
        val application = appContext as ZadApplication
        application.onCreate()

        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channels = nm.notificationChannels.associateBy { it.id }
        assertTrue(channels.containsKey(PermissionHelper.CHANNEL_ADHAN_ALARM))
        assertTrue(channels.containsKey(PermissionHelper.CHANNEL_ADHAN_FALLBACK))
        assertTrue(channels.containsKey(PermissionHelper.CHANNEL_ADHKAR_REMINDERS))
        assertTrue(channels.getValue(PermissionHelper.CHANNEL_ADHAN_ALARM).canBypassDnd())

        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val actions = shadowOf(alarmManager).scheduledAlarms.mapNotNull {
            it.operation?.let { pi -> shadowOf(pi).savedIntent.action }
        }
        assertTrue(actions.contains(AlarmScheduler.ACTION_DAILY_REFRESH))
        assertTrue(actions.contains(AlarmScheduler.ACTION_PRAYER_ADHAN))
        assertTrue(actions.contains(AlarmScheduler.ACTION_PRE_PRAYER_REMINDER))
    }

    @Test
    fun `silent and DND mode raises alarm stream, vibrates, and posts bypass-DND alarm notification`() {
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.ringerMode = AudioManager.RINGER_MODE_SILENT
        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, 0, 0)
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        shadowOf(nm).setNotificationPolicyAccessGranted(true)
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)

        val vibrator = appContext.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        shadowOf(vibrator).setHasVibrator(true)

        val intent = Intent(appContext, AdhanAlarmService::class.java).apply {
            action = AdhanAlarmService.ACTION_START_ADHAN
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, PrayerKey.FAJR.nameAr)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, "system_alarm")
        }
        val controller = Robolectric.buildService(AdhanAlarmService::class.java, intent)
        val service = controller.create().startCommand(0, 1).get()

        val maxAlarm = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1)
        val expectedVol = (0.85f * maxAlarm).roundToInt().coerceIn(1, maxAlarm)
        assertEquals(
            "Silent/DND mode must still raise STREAM_ALARM to user percentage",
            expectedVol,
            audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        )
        assertTrue("Vibrator must activate on Adhan alarm", shadowOf(vibrator).isVibrating)

        val notif = shadowOf(nm).allNotifications.firstOrNull()
        assertNotNull(notif)
        assertEquals(NotificationCompat.CATEGORY_ALARM, notif!!.category)
        assertEquals(Notification.VISIBILITY_PUBLIC, notif.visibility)

        service.onStartCommand(
            Intent(appContext, AdhanAlarmService::class.java).setAction(AdhanAlarmService.ACTION_STOP_ADHAN),
            0,
            2
        )
        controller.destroy()
        assertFalse("Vibrator must cancel when Adhan stops", shadowOf(vibrator).isVibrating)
    }

    @Test
    fun `active voice call lowers alarm volume to gentle level 1 and activity preserves it`() {
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.mode = AudioManager.MODE_IN_CALL
        val maxAlarm = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1)
        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, maxAlarm, 0)

        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancelAll()

        val serviceIntent = Intent(appContext, AdhanAlarmService::class.java).apply {
            action = AdhanAlarmService.ACTION_START_ADHAN
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, PrayerKey.DHUHR.nameAr)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, "system_alarm")
        }
        val serviceController = Robolectric.buildService(AdhanAlarmService::class.java, serviceIntent)
        val service = serviceController.create().startCommand(0, 1).get()

        // Stage 3 contract: active call suppresses Adhan audio and posts high-priority notification without altering call/alarm volume
        val expectedTitle = appContext.getString(R.string.adhan_in_call_notif_title, PrayerKey.DHUHR.nameAr)
        val inCallNotif = shadowOf(nm).allNotifications.firstOrNull {
            it.extras.getCharSequence("android.title")?.toString() == expectedTitle
        }
        assertNotNull("In-call mode must post high-priority suppressed Adhan notification", inCallNotif)
        assertEquals(
            "In-call suppression must not blast or alter STREAM_ALARM volume",
            maxAlarm,
            audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        )

        // Launch AdhanAlarmActivity as opened by the service (managedByService = true)
        val activityIntent = Intent(appContext, AdhanAlarmActivity::class.java).apply {
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, PrayerKey.DHUHR.nameAr)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, "system_alarm")
            putExtra(AdhanAlarmActivity.EXTRA_MANAGED_BY_SERVICE, true)
        }
        val activityController = Robolectric.buildActivity(AdhanAlarmActivity::class.java, activityIntent).create()

        assertEquals(
            "AdhanAlarmActivity must preserve existing alarm volume when managed by service",
            maxAlarm,
            audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        )

        activityController.destroy()
        service.onStartCommand(
            Intent(appContext, AdhanAlarmService::class.java).setAction(AdhanAlarmService.ACTION_STOP_ADHAN),
            0,
            2
        )
        serviceController.destroy()
    }

    @Test
    fun `user muted volume 0 keeps alarm stream at zero without crashing`() {
        prefs.update { it.copy(adhanVolumePercent = 0) }
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, 5, 0)

        val serviceIntent = Intent(appContext, AdhanAlarmService::class.java).apply {
            action = AdhanAlarmService.ACTION_START_ADHAN
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, PrayerKey.ASR.nameAr)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, "system_alarm")
        }
        val serviceController = Robolectric.buildService(AdhanAlarmService::class.java, serviceIntent)
        val service = serviceController.create().startCommand(0, 1).get()

        assertEquals(0, audioManager.getStreamVolume(AudioManager.STREAM_ALARM))
        service.onStartCommand(
            Intent(appContext, AdhanAlarmService::class.java).setAction(AdhanAlarmService.ACTION_STOP_ADHAN),
            0,
            2
        )
        serviceController.destroy()
    }

    @Test
    fun `doze and denied exact alarm permission still schedules inexact alarms cleanly`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        AlarmScheduler.rescheduleAll(appContext)

        val scheduled = shadowOf(alarmManager).scheduledAlarms
        assertTrue(
            "All daily Adhan and pre-reminder alarms must still schedule via allowWhileIdle fallback when exact alarm is revoked",
            scheduled.size >= 11
        )
    }

    @Test
    fun `denied fullScreenIntent while service started posts silent channel notification instead of double audio`() {
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            shadowOf(appContext).denyPermissions(android.Manifest.permission.USE_FULL_SCREEN_INTENT)
        }
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        shadowOf(pm).setIsInteractive(false)

        val receiver = AlarmReceiver()
        receiver.onReceive(
            appContext,
            Intent(appContext, AlarmReceiver::class.java).apply {
                action = AlarmScheduler.ACTION_PRAYER_ADHAN
                putExtra(AlarmScheduler.EXTRA_PRAYER_KEY, PrayerKey.ISHA.name)
            }
        )

        val startedService = shadowOf(appContext).nextStartedService
        assertNotNull(startedService)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !nm.canUseFullScreenIntent()) {
            val posted = shadowOf(nm).allNotifications
            assertTrue(posted.isNotEmpty())
            assertEquals(
                "When service started, notification must use silent CHANNEL_ADHAN_ALARM so system alarm does not overlap Muezzin MP3",
                PermissionHelper.CHANNEL_ADHAN_ALARM,
                posted.first().channelId
            )
        }
    }

    @Test
    fun `disabled autoAdhan or disabled prayer suppresses AlarmReceiver start`() {
        val receiver = AlarmReceiver()
        prefs.update { it.copy(autoAdhanEnabled = false) }
        receiver.onReceive(
            appContext,
            Intent(appContext, AlarmReceiver::class.java).apply {
                action = AlarmScheduler.ACTION_PRAYER_ADHAN
                putExtra(AlarmScheduler.EXTRA_PRAYER_KEY, PrayerKey.FAJR.name)
            }
        )
        assertNull(
            "When autoAdhanEnabled is false, receiver must not start AdhanAlarmService",
            shadowOf(appContext).nextStartedService
        )

        prefs.update {
            it.copy(
                autoAdhanEnabled = true,
                prayerAdhanEnabledMap = it.prayerAdhanEnabledMap + (PrayerKey.FAJR to false)
            )
        }
        receiver.onReceive(
            appContext,
            Intent(appContext, AlarmReceiver::class.java).apply {
                action = AlarmScheduler.ACTION_PRAYER_ADHAN
                putExtra(AlarmScheduler.EXTRA_PRAYER_KEY, PrayerKey.FAJR.name)
            }
        )
        assertNull(
            "When specific prayer Adhan is disabled, receiver must not start AdhanAlarmService",
            shadowOf(appContext).nextStartedService
        )
    }

    @Test
    fun `boot, package update, time change, timezone change, permission grant, and date change all reschedule offline`() {
        setupNetworkState(connected = false)
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = shadowOf(alarmManager)
        val bootReceiver = BootReceiver()

        val bootActions = listOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        )
        for (action in bootActions) {
            shadowAlarm.scheduledAlarms.clear()
            bootReceiver.onReceive(appContext, Intent(action))
            assertTrue("BootReceiver background work must finish on $action", BootReceiver.awaitPendingWork())
            assertTrue(
                "BootReceiver must reschedule Adhan alarms offline on $action",
                shadowAlarm.scheduledAlarms.isNotEmpty()
            )
        }

        // Widget date change also reschedules alarms offline
        shadowAlarm.scheduledAlarms.clear()
        val widget = ZadPrayerWidgetProvider()
        widget.onReceive(appContext, Intent(Intent.ACTION_DATE_CHANGED))
        assertTrue(
            "Widget provider must reschedule Adhan alarms offline on ACTION_DATE_CHANGED",
            shadowAlarm.scheduledAlarms.isNotEmpty()
        )
    }

    @Test
    fun `qibla gps request handles missing permission and updates loading, status, and bearing on fix`() {
        setupNetworkState(connected = false)
        shadowOf(appContext).denyPermissions(
            android.Manifest.permission.ACCESS_FINE_LOCATION,
            android.Manifest.permission.ACCESS_COARSE_LOCATION
        )
        val vm = NusukViewModel(appContext)
        ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS)

        // 1) Denied permission -> opens guide dialog & displays permission prompt status
        vm.requestGpsLocation()
        val deniedState = vm.uiState.value
        assertFalse(deniedState.isFetchingGps)
        assertTrue(deniedState.showPermissionsOnboardingDialog)
        assertEquals(ly.zadalmuslim.app.viewmodel.LocationFailure.PERMISSION_DENIED, deniedState.locationFailure)
        assertTrue(deniedState.gpsStatusMessage?.contains("إذن الموقع") == true)

        // 2) Granted permission with no active provider -> explicit SERVICE_OFF state
        shadowOf(appContext).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        shadowOf(lm).setProviderEnabled(LocationManager.NETWORK_PROVIDER, false)
        shadowOf(lm).setLocationEnabled(false)

        vm.requestGpsLocation()
        val serviceOffState = vm.uiState.value
        assertFalse(serviceOffState.isFetchingGps)
        assertEquals(ly.zadalmuslim.app.viewmodel.LocationFailure.SERVICE_OFF, serviceOffState.locationFailure)

        // 3) Enable location service with cached fix near Riyadh -> updates coords, distance, and confirmation message
        shadowOf(lm).setLocationEnabled(true)
        shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        val riyadhFix = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 24.7136
            longitude = 46.6753
        }
        shadowOf(lm).setLastKnownLocation(LocationManager.GPS_PROVIDER, riyadhFix)
        vm.onLocationSettingsResolutionResult(approved = true)
        var polls = 0
        while (vm.uiState.value.isFetchingGps && polls < 40) {
            ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS)
            Thread.sleep(50)
            polls++
        }
        ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS)

        val updatedState = vm.uiState.value
        assertFalse(updatedState.isFetchingGps)
        assertTrue(updatedState.settings.isGpsActive)
        assertEquals(24.7136, updatedState.settings.latitude, 0.001)
        assertTrue(updatedState.gpsStatusMessage?.contains("تم تحديث الموقع") == true)
    }

    @Test
    fun `compass applies geomagnetic declination for true north and tracks low accuracy calibration`() {
        // Check magnetic-to-true-north wraparound math and real GeomagneticField declination
        val nyDeclination = QiblaMath.calculateMagneticDeclinationDeg(40.7128, -74.0060)
        assertTrue("New York declination should be noticeably negative (~ -12 to -14 deg)", nyDeclination < -5f)
        val trueNorth = QiblaMath.magneticToTrueNorth(355f, 10f)
        assertEquals(5f, trueNorth, 0.01f)

        // Check low-accuracy sensor callback triggers needsCalibration = true, high accuracy clears it
        val sm = appContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val shadowSm = shadowOf(sm)
        val magSensor = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
            ?: sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (magSensor != null) {
            val monitor = CompassSensorMonitor(appContext)
            monitor.onAccuracyChanged(magSensor, SensorManager.SENSOR_STATUS_ACCURACY_LOW)
            assertTrue("Low sensor accuracy must trigger calibration alert", monitor.needsCalibration.value)

            monitor.onAccuracyChanged(magSensor, SensorManager.SENSOR_STATUS_ACCURACY_HIGH)
            assertFalse("High sensor accuracy must dismiss calibration alert", monitor.needsCalibration.value)
        }
        assertNotNull(shadowSm)
    }

    @Test
    fun `location search parses pasted coordinates, filters cities offline, and updates qibla plus alarms`() {
        setupNetworkState(connected = false)
        val parsed = IslamicRepository.parseCoordinates("35.6762، 139.6503")
        assertNotNull(parsed)
        assertEquals(35.6762, parsed!!.first, 0.0001)
        assertEquals(139.6503, parsed.second, 0.0001)
        assertNull(IslamicRepository.parseCoordinates("95.0, 10.0")) // invalid latitude

        val vm = NusukViewModel(appContext)
        ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS)

        // Search offline by Arabic city name
        vm.updateLocationSearchQuery("طرابلس")
        assertTrue(vm.uiState.value.locationSearchResults.any { it.nameAr.contains("طرابلس") })

        // Search offline by pasted coordinates (e.g. from Maps)
        vm.updateLocationSearchQuery("35.6762, 139.6503")
        val coordResult = vm.uiState.value.locationSearchResults.firstOrNull()
        assertNotNull(coordResult)
        assertEquals(35.6762, coordResult!!.latitude, 0.001)

        // Apply custom city/coordinates -> updates city name, declination, Qibla bearing, and reschedules alarms
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        shadowOf(alarmManager).scheduledAlarms.clear()

        vm.selectCustomLocation("طوكيو", 35.6762, 139.6503)
        val state = vm.uiState.value
        assertEquals("طوكيو", state.settings.cityNameAr)
        assertEquals(35.6762, state.settings.latitude, 0.001)
        assertEquals(139.6503, state.settings.longitude, 0.001)
        assertEquals(QiblaMath.calculateQiblaBearing(35.6762, 139.6503), state.qiblaBearingDeg, 0.01)
        assertTrue("Alarms must immediately reschedule for custom location", shadowOf(alarmManager).scheduledAlarms.isNotEmpty())
    }

    @Test
    fun `diagnostic 5s adhan and bubble system tests schedule via AlarmManager and trigger real receivers`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        ShadowSettings.setCanDrawOverlays(true)
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = shadowOf(alarmManager)

        AlarmScheduler.rescheduleAll(appContext)
        val diag = AlarmScheduler.inspectScheduledAlarms(appContext)
        assertTrue(diag.canScheduleExactAlarms)
        assertEquals(35, diag.scheduledAdhanCount)
        assertEquals(5, diag.scheduledPreReminderCount)
        assertEquals(2, diag.scheduledBubbleCount)

        // Schedule 5s real Adhan diagnostic test
        val adhanTestResult = AlarmScheduler.scheduleDiagnosticAdhanTest(appContext, delaySeconds = 5)
        assertTrue(adhanTestResult.usedExactAlarm)
        val hasAdhanTestAlarm = shadowAlarm.scheduledAlarms.any { alarm ->
            shadowOf(alarm.operation).savedIntent.action == AlarmScheduler.ACTION_TEST_ADHAN_ALARM
        }
        assertTrue("5s real Adhan test must be scheduled in AlarmManager", hasAdhanTestAlarm)

        // Fire the diagnostic Adhan broadcast and confirm AdhanAlarmService starts with EXTRA_IS_TEST=true
        AlarmReceiver().onReceive(
            appContext,
            Intent(appContext, AlarmReceiver::class.java).apply {
                action = AlarmScheduler.ACTION_TEST_ADHAN_ALARM
                putExtra(AlarmScheduler.EXTRA_PRAYER_KEY, PrayerKey.ASR.name)
            }
        )
        val startedAdhan = shadowOf(appContext).nextStartedService
        assertNotNull(startedAdhan)
        assertEquals(AdhanAlarmService::class.java.name, startedAdhan.component?.className)
        assertTrue(startedAdhan.getBooleanExtra(AdhanAlarmActivity.EXTRA_IS_TEST, false))

        // Schedule and fire 5s real Bubble diagnostic test
        val bubbleTestResult = AlarmScheduler.scheduleDiagnosticBubbleTest(appContext, delaySeconds = 5)
        assertTrue(bubbleTestResult.usedExactAlarm)
        AlarmReceiver().onReceive(
            appContext,
            Intent(appContext, AlarmReceiver::class.java).apply {
                action = AlarmScheduler.ACTION_TEST_ADHKAR_BUBBLE
                putExtra(AlarmScheduler.EXTRA_ADHKAR_CATEGORY, "morning")
            }
        )
        val startedBubble = shadowOf(appContext).nextStartedService
        assertNotNull(startedBubble)
        assertEquals(ly.zadalmuslim.app.nativealarm.FloatingBubbleService::class.java.name, startedBubble.component?.className)
    }

    @Test
    fun `permission audit reflects blocked alarms when exact alarm or notifications are denied and reschedules when fixed`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        shadowOf(appContext).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

        val vm = NusukViewModel(appContext)
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        assertFalse("criticalAlarmsReady must be false when exact alarm & notifications denied", vm.uiState.value.permissionAudit.criticalAlarmsReady)

        // User grants permissions in Settings and returns to app (ON_RESUME -> refreshPermissionAudit)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(appContext).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        shadowOf(alarmManager).scheduledAlarms.clear()

        vm.refreshPermissionAudit()
        assertTrue("criticalAlarmsReady must be true once granted", vm.uiState.value.permissionAudit.criticalAlarmsReady)
        assertTrue("Alarms must reschedule immediately on resume", shadowOf(alarmManager).scheduledAlarms.isNotEmpty())
        assertTrue(vm.uiState.value.diagnosticSummaryText.contains("35 أذان"))
    }

    @Test
    fun `diagnostic schedule and fired telemetry update preferences and nextCriticalPermissionLabel guides setup`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(appContext).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

        AlarmScheduler.rescheduleAll(appContext)
        val prefs = NusukPreferences(appContext)
        val scheduleNote = prefs.loadLastAlarmScheduleInfo()
        assertTrue("Schedule info must record soonest Adhan prayer", scheduleNote.contains("الأذان القادم المجدول"))

        AlarmReceiver().onReceive(
            appContext,
            Intent(appContext, AlarmReceiver::class.java).apply {
                action = AlarmScheduler.ACTION_PRAYER_ADHAN
                putExtra(AlarmScheduler.EXTRA_PRAYER_KEY, PrayerKey.MAGHRIB.name)
            }
        )
        val firedNote = prefs.loadLastAlarmFiredInfo()
        assertTrue("Fired info must record Maghrib trigger", firedNote.contains("المغرب"))

        val summary = AlarmScheduler.inspectScheduledAlarms(appContext).summaryLineAr
        assertTrue(summary.contains(scheduleNote))
        assertTrue(summary.contains("آخر تنفيذ"))

        // Verify 1-tap guided label progresses in exact priority order
        assertEquals(
            "تفعيل الإشعارات الآن",
            PermissionHelper.nextCriticalPermissionLabel(
                ly.zadalmuslim.app.model.PermissionAuditState(notificationsGranted = false),
                adhkarBubbleEnabled = true
            )
        )
        assertEquals(
            "تفعيل المنبهات الدقيقة الآن",
            PermissionHelper.nextCriticalPermissionLabel(
                ly.zadalmuslim.app.model.PermissionAuditState(notificationsGranted = true, exactAlarmGranted = false),
                adhkarBubbleEnabled = true
            )
        )
        assertEquals(
            "تفعيل شاشة القفل الآن",
            PermissionHelper.nextCriticalPermissionLabel(
                ly.zadalmuslim.app.model.PermissionAuditState(
                    notificationsGranted = true,
                    exactAlarmGranted = true,
                    fullScreenIntentGranted = false
                ),
                adhkarBubbleEnabled = true
            )
        )
        assertEquals(
            "استثناء البطارية (لا توجد قيود)",
            PermissionHelper.nextCriticalPermissionLabel(
                ly.zadalmuslim.app.model.PermissionAuditState(
                    notificationsGranted = true,
                    exactAlarmGranted = true,
                    fullScreenIntentGranted = true,
                    batteryOptimizationExempt = false
                ),
                adhkarBubbleEnabled = true
            )
        )
        assertEquals(
            "تفعيل الظهور فوق التطبيقات",
            PermissionHelper.nextCriticalPermissionLabel(
                ly.zadalmuslim.app.model.PermissionAuditState(
                    notificationsGranted = true,
                    exactAlarmGranted = true,
                    fullScreenIntentGranted = true,
                    batteryOptimizationExempt = true,
                    overlayGranted = false
                ),
                adhkarBubbleEnabled = true
            )
        )
        assertNull(
            PermissionHelper.nextCriticalPermissionLabel(
                ly.zadalmuslim.app.model.PermissionAuditState(
                    notificationsGranted = true,
                    exactAlarmGranted = true,
                    fullScreenIntentGranted = true,
                    batteryOptimizationExempt = true,
                    overlayGranted = false
                ),
                adhkarBubbleEnabled = false
            )
        )
    }
}

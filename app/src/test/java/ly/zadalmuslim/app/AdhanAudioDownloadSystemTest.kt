package ly.zadalmuslim.app

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import ly.zadalmuslim.app.data.AdhanAudioRepository
import ly.zadalmuslim.app.data.AdhanDownloadResult
import ly.zadalmuslim.app.data.AdhanManifest
import ly.zadalmuslim.app.data.AdhanManifestRepository
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.model.MuezzinDownloadInfo
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.nativealarm.AdhanAlarmActivity
import ly.zadalmuslim.app.nativealarm.AdhanAlarmService
import ly.zadalmuslim.app.nativealarm.AdhanDownloadWorker
import ly.zadalmuslim.app.nativealarm.AdhanWorkScheduler
import ly.zadalmuslim.app.nativealarm.AlarmScheduler
import ly.zadalmuslim.app.nativealarm.BootReceiver
import ly.zadalmuslim.app.nativealarm.PermissionHelper
import ly.zadalmuslim.app.util.AdhanAudioCache
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertArrayEquals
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
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.util.DataSource
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE], application = Application::class)
class AdhanAudioDownloadSystemTest {

    private lateinit var appContext: Context
    private lateinit var prefs: NusukPreferences

    private val defaultTimings = mapOf(
        PrayerKey.FAJR to "05:30",
        PrayerKey.SUNRISE to "06:55",
        PrayerKey.DHUHR to "12:30",
        PrayerKey.ASR to "15:40",
        PrayerKey.MAGHRIB to "18:10",
        PrayerKey.ISHA to "19:35"
    )

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        AdhanAudioRepository.resetForTests()
        AdhanManifestRepository.resetCacheForTests()
        BootReceiver.resetHooksForTests()
        ShadowMediaPlayer.resetStaticState()

        val config = Configuration.Builder()
            .setMinimumLoggingLevel(android.util.Log.DEBUG)
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(appContext, config)

        prefs = NusukPreferences(appContext)
        prefs.clearAdhanLogs()
        prefs.update {
            it.copy(
                cityId = "tripoli",
                cityNameAr = "طرابلس",
                timeZoneId = "Africa/Tripoli",
                autoAdhanEnabled = true,
                muezzinId = "alafasy",
                adhanVolumePercent = 85,
                downloadOnWifiOnly = true
            )
        }
        prefs.saveCachedTimings(
            timings = defaultTimings,
            hijriDay = "10",
            hijriMonth = "جمادى الآخرة",
            hijriYear = "1448",
            weekdayAr = "السبت",
            gregorianDate = "2026-12-19",
            hijriMonthNumber = 6,
            methodId = 5,
            asrSchool = 0,
            latitude = 32.8872,
            longitude = 13.1913,
            nowMillis = System.currentTimeMillis(),
            timeZone = TimeZone.getTimeZone("Africa/Tripoli")
        )
        PermissionHelper.ensureNotificationChannels(appContext)
        shadowOf(appContext as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        clearAudioDir()
        clearScheduledAlarms()
    }

    @After
    fun tearDown() {
        AdhanAudioRepository.resetForTests()
        AdhanManifestRepository.resetCacheForTests()
        BootReceiver.resetHooksForTests()
        ShadowMediaPlayer.resetStaticState()
        clearAudioDir()
    }

    private fun clearAudioDir() {
        AdhanAudioCache.audioDir(appContext).deleteRecursively()
    }

    private fun clearScheduledAlarms() {
        val am = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        shadowOf(am).scheduledAlarms.forEach { alarm ->
            alarm.operation?.let { am.cancel(it) }
        }
    }

    private fun scheduledRealAdhans(): List<Pair<Long, Int>> {
        val am = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return shadowOf(am).scheduledAlarms.mapNotNull { alarm ->
            val pi = alarm.operation ?: return@mapNotNull null
            val shadowPi = shadowOf(pi)
            val intent = shadowPi.savedIntent ?: return@mapNotNull null
            if (intent.action == AlarmScheduler.ACTION_PRAYER_ADHAN &&
                !intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_TEST, false)
            ) {
                alarm.triggerAtMs to shadowPi.requestCode
            } else {
                null
            }
        }
    }

    private fun setupNetworkState(connected: Boolean) {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork
        if (activeNetwork != null) {
            val caps = ShadowNetworkCapabilities.newInstance()
            if (connected) {
                shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }
            shadowOf(cm).setNetworkCapabilities(activeNetwork, caps)
        }
        AdhanAudioRepository.networkCheckOverride = { connected }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun makeAudioBytes(size: Int, seed: Byte = 0x33): ByteArray =
        ByteArray(size) { idx -> (seed.toInt() + (idx % 17)).toByte() }

    private fun registerFallbackAlarmMedia() {
        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        if (alarmUri != null) {
            ShadowMediaPlayer.addMediaInfo(
                DataSource.toDataSource(appContext, alarmUri),
                ShadowMediaPlayer.MediaInfo(10_000, 0)
            )
        }
    }

    private fun fakeClient(handler: (Request) -> Response): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()

    private fun writeManifestOverride(rawJson: String) {
        val dir = File(appContext.filesDir, "adhan_audio").apply { mkdirs() }
        File(dir, "manifest_override.json").writeText(rawJson, Charsets.UTF_8)
        AdhanManifestRepository.resetCacheForTests()
    }

    private fun writeSingleMuezzinOverride(info: MuezzinDownloadInfo) {
        val urlJson = info.audioUrl?.let { "\"$it\"" } ?: "null"
        writeManifestOverride(
            """
            {
              "schemaVersion": 1,
              "manifestVersion": 1,
              "defaultMuezzinId": "system_alarm",
              "muezzins": [
                {
                  "id": "${info.id}",
                  "nameAr": "${info.nameAr}",
                  "originAr": "${info.originAr}",
                  "audioUrl": $urlJson,
                  "fileName": "${info.fileName}",
                  "sizeBytes": ${info.sizeBytes},
                  "sha256": "${info.sha256}",
                  "version": ${info.version}
                }
              ]
            }
            """.trimIndent()
        )
    }

    private fun workerFactoryWithClient(client: OkHttpClient) = object : androidx.work.WorkerFactory() {
        override fun createWorker(
            appContext: Context,
            workerClassName: String,
            workerParameters: androidx.work.WorkerParameters
        ): ListenableWorker? {
            return if (workerClassName == AdhanDownloadWorker::class.java.name) {
                AdhanDownloadWorker(appContext, workerParameters, client)
            } else {
                null
            }
        }
    }

    // 1. العثور على الملف المحلي الصحيح
    @Test
    fun `01 finds valid local cached audio file matching size and sha256`() {
        val data = makeAudioBytes(12_000, 0x21)
        val sha = sha256Hex(data)
        val target = AdhanAudioCache.getTargetFile(appContext, "alafasy")
        target.parentFile?.mkdirs()
        target.writeBytes(data)

        val found = AdhanAudioCache.getCachedFile(
            context = appContext,
            muezzinId = "alafasy",
            expectedSizeBytes = data.size.toLong(),
            expectedSha256 = sha
        )
        assertNotNull("Valid local file matching size & SHA-256 must be returned", found)
        assertEquals(target.absolutePath, found!!.absolutePath)
    }

    // 2. استخدام الملف المحلي دون إنترنت
    @Test
    fun `02 plays valid local audio file offline without network`() {
        setupNetworkState(connected = false)
        val data = makeAudioBytes(14_000, 0x44)
        val sha = sha256Hex(data)
        writeSingleMuezzinOverride(
            MuezzinDownloadInfo(
                id = "alafasy",
                nameAr = "مشاري راشد العفاسي",
                originAr = "الكويت",
                audioUrl = null,
                fileName = "alafasy.mp3",
                sizeBytes = data.size.toLong(),
                sha256 = sha
            )
        )
        val target = AdhanAudioCache.getTargetFile(appContext, "alafasy")
        target.parentFile?.mkdirs()
        target.writeBytes(data)
        ShadowMediaPlayer.addMediaInfo(
            DataSource.toDataSource(target.absolutePath),
            ShadowMediaPlayer.MediaInfo(30_000, 0)
        )

        val intent = Intent(appContext, AdhanAlarmService::class.java).apply {
            action = AdhanAlarmService.ACTION_START_ADHAN
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, PrayerKey.FAJR.nameAr)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, "alafasy")
        }
        val controller = Robolectric.buildService(AdhanAlarmService::class.java, intent)
        val service = controller.create().startCommand(0, 1).get()

        val logs = prefs.loadAdhanLogs()
        assertTrue(
            "Log should confirm offline local playback",
            logs.any { it.audioStatus?.contains("محلي دون إنترنت") == true }
        )

        service.onStartCommand(Intent(appContext, AdhanAlarmService::class.java).setAction(AdhanAlarmService.ACTION_STOP_ADHAN), 0, 2)
        controller.destroy()
    }

    // 3. عدم بدء التحميل وقت الأذان
    @Test
    fun `03 does not start any download or HTTP request at Adhan time`() {
        setupNetworkState(connected = true)
        writeSingleMuezzinOverride(
            MuezzinDownloadInfo(
                id = "alafasy",
                nameAr = "مشاري راشد العفاسي",
                originAr = "الكويت",
                audioUrl = "https://audio.example.com/alafasy.mp3",
                fileName = "alafasy.mp3"
            )
        )
        registerFallbackAlarmMedia()

        val intent = Intent(appContext, AdhanAlarmService::class.java).apply {
            action = AdhanAlarmService.ACTION_START_ADHAN
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, PrayerKey.DHUHR.nameAr)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, "alafasy")
        }
        val controller = Robolectric.buildService(AdhanAlarmService::class.java, intent)
        val service = controller.create().startCommand(0, 1).get()

        val queuedOrRunningWork = WorkManager.getInstance(appContext)
            .getWorkInfosForUniqueWork(AdhanWorkScheduler.uniqueDownloadWorkName("alafasy"))
            .get()
        assertTrue("No download work may be enqueued at Adhan time", queuedOrRunningWork.isEmpty())
        assertFalse(
            "Adhan time must never leave a .part download file",
            AdhanAudioCache.getPartFile(appContext, "alafasy").exists()
        )
        val dlStatus = AdhanAudioRepository.downloadStates.value["alafasy"]?.status
        assertTrue(
            "Adhan time must not enter DOWNLOADING/QUEUED state",
            dlStatus == null || (dlStatus != ly.zadalmuslim.app.data.AdhanDownloadStatus.DOWNLOADING &&
                dlStatus != ly.zadalmuslim.app.data.AdhanDownloadStatus.QUEUED)
        )
        val logs = prefs.loadAdhanLogs()
        assertTrue(
            "Should fall back immediately to default alarm tone without waiting for network",
            logs.any { it.audioStatus?.contains("نغمة المنبه الاحتياطية") == true || it.audioStatus?.contains("أذان افتراضي محلي") == true }
        )

        service.onStartCommand(Intent(appContext, AdhanAlarmService::class.java).setAction(AdhanAlarmService.ACTION_STOP_ADHAN), 0, 2)
        controller.destroy()
    }

    // 4. فشل التحميل لا يمنع الصوت الافتراضي
    @Test
    fun `04 download failure never blocks default fallback Adhan sound`() {
        runBlocking {
        setupNetworkState(connected = true)
        val failingClient = fakeClient { req ->
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(500)
                .message("Server Error")
                .body("error".toResponseBody("text/plain".toMediaType()))
                .build()
        }
        val info = MuezzinDownloadInfo(
            id = "makkah",
            nameAr = "أذان الحرم المكي الشريف",
            originAr = "مكة المكرمة",
            audioUrl = "https://audio.example.com/makkah.mp3",
            fileName = "makkah.mp3"
        )
        val dlResult = AdhanAudioRepository.downloadMuezzin(appContext, info, httpClient = failingClient)
        assertTrue(dlResult is AdhanDownloadResult.Failure)

        registerFallbackAlarmMedia()
        val intent = Intent(appContext, AdhanAlarmService::class.java).apply {
            action = AdhanAlarmService.ACTION_START_ADHAN
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, PrayerKey.ASR.nameAr)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, "makkah")
        }
        val controller = Robolectric.buildService(AdhanAlarmService::class.java, intent)
        val service = controller.create().startCommand(0, 1).get()

        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertTrue("Fallback Adhan notification must still fire after download failure", shadowOf(nm).allNotifications.isNotEmpty())

        service.onStartCommand(Intent(appContext, AdhanAlarmService::class.java).setAction(AdhanAlarmService.ACTION_STOP_ADHAN), 0, 2)
        controller.destroy()
        }
    }

    // 5. رفض الملف غير المكتمل
    @Test
    fun `05 incomplete or truncated file is rejected as invalid`() {
        val fullData = makeAudioBytes(20_000, 0x15)
        val expectedSha = sha256Hex(fullData)
        val truncated = fullData.copyOf(10_000)

        val target = AdhanAudioCache.getTargetFile(appContext, "madinah")
        target.parentFile?.mkdirs()
        target.writeBytes(truncated)

        assertFalse(
            "Truncated file must fail size verification",
            AdhanAudioCache.isValidLocalFile(target, expectedSizeBytes = fullData.size.toLong(), expectedSha256 = expectedSha)
        )
        assertNull(
            "getCachedFile must not return an incomplete file",
            AdhanAudioCache.getCachedFile(appContext, "madinah", expectedSizeBytes = fullData.size.toLong(), expectedSha256 = expectedSha)
        )
    }

    // 6. فشل SHA-256 يحذف الملف المؤقت فقط
    @Test
    fun `06 SHA-256 mismatch deletes only the part temp file`() {
        runBlocking {
        setupNetworkState(connected = true)
        val corruptData = makeAudioBytes(10_000, 0x77)
        val wrongExpectedSha = "0".repeat(64)
        val corruptClient = fakeClient { req ->
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(corruptData.toResponseBody("audio/mpeg".toMediaType()))
                .build()
        }
        val info = MuezzinDownloadInfo(
            id = "alafasy",
            nameAr = "مشاري راشد العفاسي",
            originAr = "الكويت",
            audioUrl = "https://audio.example.com/alafasy.mp3",
            fileName = "alafasy.mp3",
            sizeBytes = corruptData.size.toLong(),
            sha256 = wrongExpectedSha
        )

        val result = AdhanAudioRepository.downloadMuezzin(appContext, info, httpClient = corruptClient)
        assertTrue(result is AdhanDownloadResult.Failure)
        assertFalse("Corrupt .part file must be deleted", AdhanAudioCache.getPartFile(appContext, "alafasy").exists())
        assertFalse("Final target file must not be created from corrupt download", AdhanAudioCache.getTargetFile(appContext, "alafasy").exists())
        }
    }

    // 7. عدم حذف الملف القديم السليم عند فشل التحديث
    @Test
    fun `07 preserves old valid file when update download fails or mismatches SHA-256`() {
        runBlocking {
        setupNetworkState(connected = true)
        val oldValidData = makeAudioBytes(12_000, 0x11)
        val target = AdhanAudioCache.getTargetFile(appContext, "alafasy")
        target.parentFile?.mkdirs()
        target.writeBytes(oldValidData)

        val badUpdateData = makeAudioBytes(12_500, 0x55)
        val badUpdateClient = fakeClient { req ->
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(badUpdateData.toResponseBody("audio/mpeg".toMediaType()))
                .build()
        }
        val v2Info = MuezzinDownloadInfo(
            id = "alafasy",
            nameAr = "مشاري راشد العفاسي",
            originAr = "الكويت",
            audioUrl = "https://audio.example.com/alafasy_v2.mp3",
            fileName = "alafasy.mp3",
            sizeBytes = badUpdateData.size.toLong(),
            sha256 = "f".repeat(64),
            version = 2
        )

        val result = AdhanAudioRepository.downloadMuezzin(appContext, v2Info, forceRedownload = true, httpClient = badUpdateClient)
        assertTrue(result is AdhanDownloadResult.Failure)
        assertTrue("Old valid file must remain on disk", target.exists())
        assertArrayEquals("Old valid file bytes must stay untouched", oldValidData, target.readBytes())
        assertFalse("Failed update .part file must be removed", AdhanAudioCache.getPartFile(appContext, "alafasy").exists())
        }
    }

    // 8. منع تكرار تحميل نفس المؤذن
    @Test
    fun `08 prevents duplicate concurrent downloads for the same muezzin`() {
        runBlocking {
        setupNetworkState(connected = true)
        val started = CountDownLatch(1)
        val release = CompletableDeferred<Unit>()
        val data = makeAudioBytes(10_000, 0x22)
        val sha = sha256Hex(data)

        val blockingClient = fakeClient { req ->
            started.countDown()
            runBlocking { release.await() }
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(data.toResponseBody("audio/mpeg".toMediaType()))
                .build()
        }

        val info = MuezzinDownloadInfo(
            id = "abdulbasit",
            nameAr = "عبد الباسط عبد الصمد",
            originAr = "مصر",
            audioUrl = "https://audio.example.com/abdulbasit.mp3",
            fileName = "abdulbasit.mp3",
            sizeBytes = data.size.toLong(),
            sha256 = sha
        )

        val firstJob = async(kotlinx.coroutines.Dispatchers.IO) {
            AdhanAudioRepository.downloadMuezzin(appContext, info, httpClient = blockingClient)
        }
        assertTrue("First download should begin", started.await(3, TimeUnit.SECONDS))

        val secondResult = AdhanAudioRepository.downloadMuezzin(appContext, info, httpClient = blockingClient)
        assertTrue(
            "Second concurrent download for same muezzin must be ignored",
            secondResult is AdhanDownloadResult.DuplicateIgnored
        )

        release.complete(Unit)
        assertTrue(firstJob.await() is AdhanDownloadResult.Success)

        // Also confirm WorkManager uses unique per-muezzin name & KEEP policy constraints
        val req = AdhanWorkScheduler.buildDownloadRequest("abdulbasit", wifiOnly = true)
        assertEquals(NetworkType.UNMETERED, req.workSpec.constraints.requiredNetworkType)
        assertTrue(req.workSpec.constraints.requiresBatteryNotLow())
        AdhanWorkScheduler.enqueueMuezzinDownload(appContext, "abdulbasit", wifiOnly = true)
        AdhanWorkScheduler.enqueueMuezzinDownload(appContext, "abdulbasit", wifiOnly = true)
        val infos = WorkManager.getInstance(appContext)
            .getWorkInfosForUniqueWork(AdhanWorkScheduler.uniqueDownloadWorkName("abdulbasit"))
            .get()
        assertEquals("Unique KEEP work must hold only one entry per muezzin", 1, infos.size)
        assertTrue(infos.first().state == WorkInfo.State.ENQUEUED || infos.first().state == WorkInfo.State.RUNNING)
        }
    }

    // 9. إعادة المحاولة عند فشل الشبكة (مع دعم استكمال Range)
    @Test
    fun `09 retries on transient network failure and resumes with HTTP Range`() {
        runBlocking {
        setupNetworkState(connected = true)
        val fullData = makeAudioBytes(12_000, 0x3A)
        val fullSha = sha256Hex(fullData)
        val partFile = AdhanAudioCache.getPartFile(appContext, "alaqsa")
        partFile.parentFile?.mkdirs()
        partFile.writeBytes(fullData.copyOfRange(0, 4_000))

        var sawRangeHeader = ""
        val attempts = AtomicInteger(0)
        val rangeClient = fakeClient { req ->
            val attempt = attempts.incrementAndGet()
            if (attempt == 1) {
                throw IOException("Simulated network drop")
            }
            sawRangeHeader = req.header("Range").orEmpty()
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(206)
                .message("Partial Content")
                .body(fullData.copyOfRange(4_000, fullData.size).toResponseBody("audio/mpeg".toMediaType()))
                .build()
        }

        val info = MuezzinDownloadInfo(
            id = "alaqsa",
            nameAr = "أذان المسجد الأقصى",
            originAr = "القدس",
            audioUrl = "https://audio.example.com/alaqsa.mp3",
            fileName = "alaqsa.mp3",
            sizeBytes = fullData.size.toLong(),
            sha256 = fullSha
        )
        writeSingleMuezzinOverride(info)
        val factory = workerFactoryWithClient(rangeClient)

        val worker1 = TestListenableWorkerBuilder<AdhanDownloadWorker>(appContext)
            .setWorkerFactory(factory)
            .setInputData(workDataOf(AdhanDownloadWorker.KEY_MUEZZIN_ID to "alaqsa"))
            .setRunAttemptCount(0)
            .build()
        assertEquals(
            "Transient IO error must return WorkManager Result.retry()",
            ListenableWorker.Result.retry(),
            worker1.doWork()
        )
        assertTrue(".part file must remain for Range resume", partFile.exists())

        val worker2 = TestListenableWorkerBuilder<AdhanDownloadWorker>(appContext)
            .setWorkerFactory(factory)
            .setInputData(workDataOf(AdhanDownloadWorker.KEY_MUEZZIN_ID to "alaqsa"))
            .setRunAttemptCount(1)
            .build()
        assertEquals(
            "Retry must succeed after resuming remaining bytes",
            ListenableWorker.Result.success(),
            worker2.doWork()
        )
        assertEquals("bytes=4000-", sawRangeHeader)
        val cached = AdhanAudioCache.getCachedFile(appContext, "alaqsa", fullData.size.toLong(), fullSha)
        assertNotNull("Resumed file must pass size & SHA-256 verification", cached)
        assertArrayEquals(fullData, cached!!.readBytes())
        }
    }

    // 10. عدم تأثر AlarmScheduler بتحميل الصوت
    @Test
    fun `10 audio downloads do not affect AlarmScheduler scheduled alarms`() {
        runBlocking {
        setupNetworkState(connected = true)
        val scheduledBefore = AlarmScheduler.rescheduleAll(appContext, defaultTimings)
        assertEquals(35, scheduledBefore)

        val unavailableClient = fakeClient { req ->
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(503)
                .message("Unavailable")
                .body("busy".toResponseBody("text/plain".toMediaType()))
                .build()
        }
        val info = MuezzinDownloadInfo(
            id = "alafasy",
            nameAr = "مشاري راشد العفاسي",
            originAr = "الكويت",
            audioUrl = "https://audio.example.com/alafasy.mp3",
            fileName = "alafasy.mp3"
        )
        val res = AdhanAudioRepository.downloadMuezzin(appContext, info, httpClient = unavailableClient)
        assertTrue(res is AdhanDownloadResult.Failure)

        assertEquals("AlarmScheduler must still hold all 35 real prayer alarms", 35, scheduledRealAdhans().size)
        }
    }

    // 11. بقاء 35 منبهًا بعد BOOT_COMPLETED
    @Test
    fun `11 keeps all 35 real prayer alarms after BOOT_COMPLETED with missing audio`() {
        clearScheduledAlarms()
        clearAudioDir()
        setupNetworkState(connected = false)

        BootReceiver().onReceive(appContext, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertTrue(BootReceiver.awaitPendingWork(5_000L))

        assertEquals("35 real prayer alarms must be scheduled after BOOT_COMPLETED", 35, scheduledRealAdhans().size)
    }

    // 12. عمل الأذان دون فتح التطبيق بعد إعادة التشغيل
    @Test
    fun `12 Adhan plays offline after BOOT_COMPLETED without opening MainActivity`() {
        setupNetworkState(connected = false)
        val data = makeAudioBytes(13_000, 0x2C)
        val sha = sha256Hex(data)
        writeSingleMuezzinOverride(
            MuezzinDownloadInfo(
                id = "alafasy",
                nameAr = "مشاري راشد العفاسي",
                originAr = "الكويت",
                audioUrl = null,
                fileName = "alafasy.mp3",
                sizeBytes = data.size.toLong(),
                sha256 = sha
            )
        )
        val target = AdhanAudioCache.getTargetFile(appContext, "alafasy")
        target.parentFile?.mkdirs()
        target.writeBytes(data)
        ShadowMediaPlayer.addMediaInfo(
            DataSource.toDataSource(target.absolutePath),
            ShadowMediaPlayer.MediaInfo(30_000, 0)
        )

        BootReceiver().onReceive(appContext, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertTrue(BootReceiver.awaitPendingWork(5_000L))
        assertEquals(35, scheduledRealAdhans().size)

        val svcIntent = Intent(appContext, AdhanAlarmService::class.java).apply {
            action = AdhanAlarmService.ACTION_START_ADHAN
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, PrayerKey.MAGHRIB.nameAr)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, "alafasy")
        }
        val controller = Robolectric.buildService(AdhanAlarmService::class.java, svcIntent)
        val service = controller.create().startCommand(0, 1).get()

        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertTrue("Foreground Adhan notification must be active without opening UI", shadowOf(nm).allNotifications.isNotEmpty())
        assertTrue(prefs.loadAdhanLogs().any { it.audioStatus?.contains("محلي دون إنترنت") == true })

        service.onStartCommand(Intent(appContext, AdhanAlarmService::class.java).setAction(AdhanAlarmService.ACTION_STOP_ADHAN), 0, 2)
        controller.destroy()
    }

    // 13. عدم اعتماد وقت الأذان على API (مع التحقق من HTTPS ومنع path traversal في Manifest)
    @Test
    fun `13 zero API dependency at Adhan time and manifest enforces HTTPS only`() {
        val manifestJson = """
            {
              "schemaVersion": 1,
              "manifestVersion": 1,
              "remoteManifestUrl": "http://insecure.example.com/manifest.json",
              "defaultMuezzinId": "system_alarm",
              "muezzins": [
                {
                  "id": "bad_http",
                  "nameAr": "اختبار غير آمن",
                  "audioUrl": "http://insecure.example.com/a.mp3",
                  "fileName": "../evil.mp3",
                  "licenseUrl": "http://insecure.example.com/license"
                },
                {
                  "id": "good_https",
                  "nameAr": "اختبار آمن",
                  "audioUrl": "https://cdn.example.com/a.mp3",
                  "fileName": "good.mp3",
                  "licenseUrl": "https://cdn.example.com/license"
                }
              ]
            }
        """.trimIndent()
        val parsed = AdhanManifestRepository.parseManifestJson(manifestJson)
        assertEquals("Non-HTTPS remoteManifestUrl must be rejected", "", parsed.remoteManifestUrl)
        val bad = parsed.muezzins.first { it.id == "bad_http" }
        assertNull("Non-HTTPS audioUrl must be rejected", bad.audioUrl)
        assertEquals("Non-HTTPS licenseUrl must be rejected", "", bad.licenseUrl)
        assertFalse("Path traversal fileName must be sanitized", bad.fileName.contains(".."))

        val good = parsed.muezzins.first { it.id == "good_https" }
        assertEquals("https://cdn.example.com/a.mp3", good.audioUrl)

        // Confirm AdhanAlarmService makes zero download/API work even with valid HTTPS URL configured
        setupNetworkState(connected = true)
        writeManifestOverride(manifestJson)
        registerFallbackAlarmMedia()

        val intent = Intent(appContext, AdhanAlarmService::class.java).apply {
            action = AdhanAlarmService.ACTION_START_ADHAN
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, PrayerKey.ISHA.nameAr)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, "good_https")
        }
        val controller = Robolectric.buildService(AdhanAlarmService::class.java, intent)
        val service = controller.create().startCommand(0, 1).get()

        val enqueuedWork = WorkManager.getInstance(appContext)
            .getWorkInfosForUniqueWork(AdhanWorkScheduler.uniqueDownloadWorkName("good_https"))
            .get()
        assertTrue("Adhan time must enqueue zero download workers", enqueuedWork.isEmpty())
        assertFalse(
            "Adhan time must create zero .part download files",
            AdhanAudioCache.getPartFile(appContext, "good_https").exists()
        )
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertTrue(shadowOf(nm).allNotifications.isNotEmpty())

        service.onStartCommand(Intent(appContext, AdhanAlarmService::class.java).setAction(AdhanAlarmService.ACTION_STOP_ADHAN), 0, 2)
        controller.destroy()
    }

    // 14. حذف جميع أصوات الأذان المحمّلة يحذف الملفات النهائية والمؤقتة دون المساس بالافتراضي
    @Test
    fun `14 deleteAllDownloadedAudio removes all downloaded muezzin files and preserves default`() {
        val sample = ByteArray(10_240) { 7 }
        val file1 = AdhanAudioCache.getTargetFile(appContext, "alafasy")
        val file2 = AdhanAudioCache.getTargetFile(appContext, "nasser_alqatami")
        val part3 = AdhanAudioCache.getPartFile(appContext, "abdulbasit")
        file1.parentFile?.mkdirs()
        file1.writeBytes(sample)
        file2.writeBytes(sample)
        part3.writeBytes(sample.copyOfRange(0, 1024))

        val removed = AdhanAudioRepository.deleteAllDownloadedAudio(appContext)
        assertTrue("Expected at least 2 removed muezzin audio entries", removed >= 2)
        assertFalse(file1.exists())
        assertFalse(file2.exists())
        assertFalse(part3.exists())
        val defaultState = AdhanAudioRepository.downloadStates.value["system_alarm"]
        assertTrue(defaultState?.isOfflineReady == true)
    }
}

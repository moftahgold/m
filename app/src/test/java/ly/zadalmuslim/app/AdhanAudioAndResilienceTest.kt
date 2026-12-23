package ly.zadalmuslim.app

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import kotlinx.coroutines.runBlocking
import ly.zadalmuslim.app.data.AdhanAudioRepository
import ly.zadalmuslim.app.data.AdhanAudioResolver
import ly.zadalmuslim.app.data.AdhanAudioSource
import ly.zadalmuslim.app.data.AdhanAudioValidation
import ly.zadalmuslim.app.data.AdhanDownloadErrorType
import ly.zadalmuslim.app.data.AdhanDownloadResilience
import ly.zadalmuslim.app.data.AdhanDownloadResult
import ly.zadalmuslim.app.data.AdhanIntegrityWorker
import ly.zadalmuslim.app.data.AdhanManifestRepository
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.data.NusukSettingsSnapshot
import ly.zadalmuslim.app.data.diagnostics.AdhanDiagnosticStatus
import ly.zadalmuslim.app.model.MuezzinDownloadInfo
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.nativealarm.AdhanAlarmActivity
import ly.zadalmuslim.app.nativealarm.AdhanAlarmService
import ly.zadalmuslim.app.nativealarm.AlarmScheduler
import ly.zadalmuslim.app.util.AdhanAudioCache
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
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
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdhanAudioAndResilienceTest {

    private lateinit var app: Application
    private lateinit var prefs: NusukPreferences

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("nusuk_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        AdhanAudioCache.audioDir(app).deleteRecursively()
        AdhanManifestRepository.resetCacheForTests()
        AdhanAudioRepository.resetForTests()
        AdhanIntegrityWorker.resetHookForTests()
        prefs = NusukPreferences(app)
    }

    @After
    fun tearDown() {
        AdhanAudioCache.audioDir(app).deleteRecursively()
        AdhanManifestRepository.resetCacheForTests()
        AdhanAudioRepository.resetForTests()
        AdhanIntegrityWorker.resetHookForTests()
        val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.mode = AudioManager.MODE_NORMAL
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun `resolver follows 4-step chain and enforces FAJR_ONLY scope`() {
        val dir = AdhanAudioCache.audioDir(app).apply { mkdirs() }
        val fajrFile = File(dir, "alafasy.mp3").apply { writeBytes(ByteArray(100)) }
        val defaultFile = File(dir, "makkah.mp3").apply { writeBytes(ByteArray(100)) }

        val fajrOnly = MuezzinDownloadInfo(
            id = "alafasy",
            nameAr = "العفاسي",
            originAr = "الكويت",
            audioUrl = "https://example.com/alafasy.mp3",
            prayerScope = MuezzinDownloadInfo.PRAYER_SCOPE_FAJR_ONLY
        )
        val regularDefault = MuezzinDownloadInfo(
            id = "makkah",
            nameAr = "مكة",
            originAr = "الحرم المكي",
            audioUrl = "https://example.com/makkah.mp3",
            prayerScope = MuezzinDownloadInfo.PRAYER_SCOPE_ALL
        )

        val validLookup: (MuezzinDownloadInfo) -> AdhanAudioValidation = { info ->
            when (info.id) {
                "alafasy" -> AdhanAudioValidation(isValid = true, file = fajrFile)
                "makkah" -> AdhanAudioValidation(isValid = true, file = defaultFile)
                else -> AdhanAudioValidation(isValid = false, failureReason = AdhanDiagnosticStatus.FALLBACK_NOT_DOWNLOADED)
            }
        }
        val fakeRawLookup: (String) -> Int = { name ->
            when (name) {
                "adhan_fajr" -> 101
                "adhan_regular" -> 102
                "adhan_default" -> 103
                else -> 0
            }
        }

        // 1) FAJR_ONLY works for FAJR
        val fajrResult = AdhanAudioResolver.resolve(
            prayerKey = PrayerKey.FAJR,
            prayerSpecificMuezzin = fajrOnly,
            selectedDefaultMuezzin = regularDefault,
            validateDownloaded = validLookup,
            rawResLookup = fakeRawLookup
        )
        assertTrue(fajrResult.source is AdhanAudioSource.DownloadedFile)
        assertEquals("alafasy", (fajrResult.source as AdhanAudioSource.DownloadedFile).muezzin.id)
        assertTrue(fajrResult.fallbackReasons.isEmpty())

        // 2) FAJR_ONLY rejected for DHUHR -> falls back to default muezzin with FALLBACK_OUT_OF_SCOPE
        val dhuhrResult = AdhanAudioResolver.resolve(
            prayerKey = PrayerKey.DHUHR,
            prayerSpecificMuezzin = fajrOnly,
            selectedDefaultMuezzin = regularDefault,
            validateDownloaded = validLookup,
            rawResLookup = fakeRawLookup
        )
        assertTrue(dhuhrResult.source is AdhanAudioSource.DownloadedFile)
        assertEquals("makkah", (dhuhrResult.source as AdhanAudioSource.DownloadedFile).muezzin.id)
        assertTrue(dhuhrResult.fallbackReasons.contains(AdhanDiagnosticStatus.FALLBACK_OUT_OF_SCOPE))

        // 3) Invalid default (hash mismatch) -> falls back to bundled_fajr for FAJR, bundled_regular for DHUHR
        val hashFailLookup: (MuezzinDownloadInfo) -> AdhanAudioValidation = {
            AdhanAudioValidation(isValid = false, failureReason = AdhanDiagnosticStatus.FALLBACK_HASH_MISMATCH)
        }
        val bundledFajrResult = AdhanAudioResolver.resolve(
            prayerKey = PrayerKey.FAJR,
            prayerSpecificMuezzin = null,
            selectedDefaultMuezzin = regularDefault,
            validateDownloaded = hashFailLookup,
            rawResLookup = fakeRawLookup
        )
        assertEquals(
            AdhanAudioSource.BundledRaw(AdhanManifestRepository.BUNDLED_FAJR_ID, 101),
            bundledFajrResult.source
        )
        assertTrue(bundledFajrResult.fallbackReasons.contains(AdhanDiagnosticStatus.FALLBACK_HASH_MISMATCH))

        val bundledRegularResult = AdhanAudioResolver.resolve(
            prayerKey = PrayerKey.ASR,
            prayerSpecificMuezzin = null,
            selectedDefaultMuezzin = regularDefault,
            validateDownloaded = hashFailLookup,
            rawResLookup = fakeRawLookup
        )
        assertEquals(
            AdhanAudioSource.BundledRaw(AdhanManifestRepository.BUNDLED_REGULAR_ID, 102),
            bundledRegularResult.source
        )

        // 4) When no bundled raw files exist -> falls back to SystemAlarm with FALLBACK_BUNDLED_MISSING
        val noRawResult = AdhanAudioResolver.resolve(
            prayerKey = PrayerKey.MAGHRIB,
            prayerSpecificMuezzin = null,
            selectedDefaultMuezzin = regularDefault,
            validateDownloaded = { AdhanAudioValidation(false, null, AdhanDiagnosticStatus.FALLBACK_SIZE_MISMATCH) },
            rawResLookup = { 0 }
        )
        assertEquals(AdhanAudioSource.SystemAlarm, noRawResult.source)
        assertTrue(noRawResult.fallbackReasons.contains(AdhanDiagnosticStatus.FALLBACK_SIZE_MISMATCH))
        assertTrue(noRawResult.fallbackReasons.contains(AdhanDiagnosticStatus.FALLBACK_BUNDLED_MISSING))
    }

    @Test
    fun `manifest parsing is backward compatible and filters non-HTTPS fallbackUrls`() {
        val json = """
            {
              "schemaVersion": 1,
              "manifestVersion": 6,
              "remoteManifestUrl": "https://example.com/manifest.json",
              "defaultMuezzinId": "bundled_regular",
              "muezzins": [
                {
                  "id": "legacy_entry",
                  "nameAr": "قديم",
                  "audioUrl": "https://example.com/legacy.mp3"
                },
                {
                  "id": "modern_entry",
                  "nameAr": "حديث",
                  "audioUrl": "https://primary.example.com/a.mp3",
                  "prayerScope": "FAJR_ONLY",
                  "fallbackUrls": [
                    "http://insecure.example.com/a.mp3",
                    "https://mirror1.example.com/a.mp3",
                    "ftp://bad.example.com/a.mp3"
                  ]
                }
              ]
            }
        """.trimIndent()

        val parsed = AdhanManifestRepository.parseManifestJson(json)
        assertEquals("https://example.com/manifest.json", parsed.remoteManifestUrl)
        assertEquals("bundled_regular", parsed.defaultMuezzinId)

        val legacy = parsed.muezzins.first { it.id == "legacy_entry" }
        assertEquals(MuezzinDownloadInfo.PRAYER_SCOPE_ALL, legacy.prayerScope)
        assertTrue(legacy.fallbackUrls.isEmpty())

        val modern = parsed.muezzins.first { it.id == "modern_entry" }
        assertEquals(MuezzinDownloadInfo.PRAYER_SCOPE_FAJR_ONLY, modern.prayerScope)
        assertEquals(listOf("https://mirror1.example.com/a.mp3"), modern.fallbackUrls)
    }

    @Test
    fun `bundled asset manifest keeps remoteManifestUrl and defines bundled muezzins and alafasy scope`() {
        val manifest = AdhanManifestRepository.loadManifest(app, forceReload = true)
        assertEquals(AdhanManifestRepository.BUNDLED_REGULAR_ID, manifest.defaultMuezzinId)
        assertNotNull(manifest.muezzins.firstOrNull { it.id == AdhanManifestRepository.BUNDLED_REGULAR_ID })
        assertNotNull(manifest.muezzins.firstOrNull { it.id == AdhanManifestRepository.BUNDLED_FAJR_ID })
        val alafasy = manifest.muezzins.firstOrNull { it.id == "alafasy" }
        assertNotNull(alafasy)
        assertEquals(MuezzinDownloadInfo.PRAYER_SCOPE_FAJR_ONLY, alafasy?.prayerScope)
        assertFalse(alafasy!!.supportsPrayer(PrayerKey.DHUHR))
        assertTrue(alafasy.supportsPrayer(PrayerKey.FAJR))
        assertTrue(AdhanManifestRepository.resolveBundledRawResId(app, AdhanManifestRepository.BUNDLED_REGULAR_ID) != 0)
        assertTrue(AdhanManifestRepository.resolveBundledRawResId(app, AdhanManifestRepository.BUNDLED_FAJR_ID) != 0)
    }

    @Test
    fun `adhan alarm service suppresses audio during active call and posts high-priority notification`() {
        val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.mode = AudioManager.MODE_IN_CALL

        val serviceIntent = Intent(app, AdhanAlarmService::class.java).apply {
            action = AdhanAlarmService.ACTION_START_ADHAN
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, app.getString(R.string.prayer_dhuhr))
            putExtra(AlarmScheduler.EXTRA_PRAYER_KEY, PrayerKey.DHUHR.name)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, AdhanManifestRepository.BUNDLED_REGULAR_ID)
            putExtra(AdhanAlarmActivity.EXTRA_IS_TEST, false)
            putExtra(AlarmScheduler.EXTRA_SCHEDULED_AT_MILLIS, System.currentTimeMillis())
        }

        val controller = Robolectric.buildService(AdhanAlarmService::class.java, serviceIntent)
        controller.create().startCommand(0, 1)
        shadowOf(Looper.getMainLooper()).idle()

        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notifications = shadowOf(nm).allNotifications
        val expectedTitle = app.getString(R.string.adhan_in_call_notif_title, app.getString(R.string.prayer_dhuhr))
        val matched = notifications.firstOrNull {
            it.extras.getCharSequence("android.title")?.toString() == expectedTitle
        }
        assertNotNull("Expected in-call Adhan notification titled '$expectedTitle'", matched)
        controller.destroy()
    }

    @Test
    fun `download repository falls back to fallbackUrls when primary returns HTTP 500`() = runBlocking {
        val payload = ByteArray(10_240) { (it % 83).toByte() }
        val expectedSha = sha256(payload)
        val requestedUrls = mutableListOf<String>()

        AdhanAudioRepository.networkCheckOverride = { true }
        val fakeClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                requestedUrls.add(url)
                if (url.contains("primary.example.com")) {
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(500)
                        .message("Internal Server Error")
                        .body("fail".toResponseBody("text/plain".toMediaType()))
                        .build()
                } else {
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("Content-Length", payload.size.toString())
                        .body(payload.toResponseBody("audio/mpeg".toMediaType()))
                        .build()
                }
            })
            .build()

        val info = MuezzinDownloadInfo(
            id = "mirror_test",
            nameAr = "اختبار",
            originAr = "اختبار",
            fileName = "mirror_test.mp3",
            audioUrl = "https://primary.example.com/mirror_test.mp3",
            fallbackUrls = listOf("https://mirror.example.com/mirror_test.mp3"),
            sizeBytes = payload.size.toLong(),
            sha256 = expectedSha,
            isDefault = false
        )

        val result = AdhanAudioRepository.downloadMuezzin(
            context = app,
            info = info,
            forceRedownload = true,
            httpClient = fakeClient
        )

        assertTrue("Expected Success via fallback mirror, got $result", result is AdhanDownloadResult.Success)
        assertEquals(
            listOf(
                "https://primary.example.com/mirror_test.mp3",
                "https://mirror.example.com/mirror_test.mp3"
            ),
            requestedUrls
        )
    }

    @Test
    fun `error classification maps throwables to exact error types`() {
        assertEquals(AdhanDownloadErrorType.TIMEOUT, AdhanDownloadResilience.classifyThrowable(SocketTimeoutException("timed out")))
        assertEquals(AdhanDownloadErrorType.NO_NETWORK, AdhanDownloadResilience.classifyThrowable(UnknownHostException("no host")))
        assertEquals(AdhanDownloadErrorType.STORAGE_PERMISSION, AdhanDownloadResilience.classifyThrowable(SecurityException("denied")))
        assertEquals(AdhanDownloadErrorType.INSUFFICIENT_SPACE, AdhanDownloadResilience.classifyThrowable(IOException("ENOSPC: no space left on device")))
        assertEquals(AdhanDownloadErrorType.NO_NETWORK, AdhanDownloadResilience.classifyThrowable(IOException("stream reset")))
    }

    @Test
    fun `integrity worker enqueues repair for missing selected muezzin and skips built-in default`() = runBlocking {
        val repaired = mutableListOf<Pair<String, Boolean>>()
        AdhanIntegrityWorker.enqueueRepairAction = { _, id, wifiOnly ->
            repaired.add(id to wifiOnly)
            true
        }

        // Built-in default should be skipped
        prefs.update {
            it.copy(
                muezzinId = AdhanManifestRepository.BUNDLED_REGULAR_ID,
                pendingDefaultMuezzinId = null,
                downloadOnWifiOnly = true
            )
        }
        var worker = TestListenableWorkerBuilder<AdhanIntegrityWorker>(app).build()
        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        assertTrue(repaired.isEmpty())

        // Missing downloadable muezzin triggers repair honoring wifiOnly
        prefs.update {
            it.copy(
                muezzinId = "nasser_alqatami",
                muezzinExplicitlyChosen = true,
                downloadOnWifiOnly = false
            )
        }
        worker = TestListenableWorkerBuilder<AdhanIntegrityWorker>(app).build()
        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        assertEquals(listOf("nasser_alqatami" to false), repaired)
    }

    @Test
    fun `preferences migrate legacy default when unchosen and persist adhanAudioStream`() {
        val raw = app.getSharedPreferences("nusuk_prefs", Context.MODE_PRIVATE)
        raw.edit()
            .clear()
            .putString("muezzin_id", AdhanManifestRepository.LEGACY_DEFAULT_ID)
            .putBoolean("muezzin_explicitly_chosen", false)
            .putBoolean("muezzin_default_migrated_v6", false)
            .commit()
        assertEquals(AdhanManifestRepository.BUNDLED_REGULAR_ID, prefs.load().muezzinId)

        prefs.update { it.copy(adhanAudioStream = NusukSettingsSnapshot.AUDIO_STREAM_MUSIC) }
        assertEquals(NusukSettingsSnapshot.AUDIO_STREAM_MUSIC, prefs.load().adhanAudioStream)
    }
}

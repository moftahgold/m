package ly.zadalmuslim.app

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import ly.zadalmuslim.app.data.AdhanAudioRepository
import ly.zadalmuslim.app.data.AdhanDownloadStatus
import ly.zadalmuslim.app.data.AdhanManifestRepository
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.data.diagnostics.AdhanDiagnosticsRepository
import ly.zadalmuslim.app.di.AppContainer
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.nativealarm.AdhanAlarmActivity
import ly.zadalmuslim.app.nativealarm.AdhanAlarmService
import ly.zadalmuslim.app.nativealarm.AlarmReceiver
import ly.zadalmuslim.app.nativealarm.AlarmScheduler
import ly.zadalmuslim.app.util.AdhanAudioCache
import ly.zadalmuslim.app.util.AudioValidationFailure
import ly.zadalmuslim.app.viewmodel.PendingAdhanTestKind
import ly.zadalmuslim.app.viewmodel.PrayerViewModel
import ly.zadalmuslim.app.viewmodel.SettingsViewModel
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
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource
import java.io.File
import java.security.MessageDigest

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MuezzinAudioStage3Test {

    private lateinit var app: Application
    private lateinit var prefs: NusukPreferences
    private lateinit var container: AppContainer
    private lateinit var store: ViewModelStore
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("nusuk_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        AdhanAudioCache.audioDir(app).deleteRecursively()
        AdhanManifestRepository.resetCacheForTests()
        AdhanAudioRepository.resetForTests()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)

        prefs = NusukPreferences(app)
        prefs.clearAdhanLogs()
        container = AppContainer(app)
        store = ViewModelStore()
    }

    @After
    fun tearDown() {
        store.clear()
        AdhanAudioCache.audioDir(app).deleteRecursively()
        AdhanManifestRepository.resetCacheForTests()
        AdhanAudioRepository.resetForTests()
        Dispatchers.resetMain()
    }

    private fun drainCoroutines() {
        repeat(6) {
            testDispatcher.scheduler.runCurrent()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun test01_validateLocalFileReportsExactFailureReasons() {
        val dir = AdhanAudioCache.audioDir(app).apply { mkdirs() }
        val missing = File(dir, "missing.mp3")
        assertEquals(
            AudioValidationFailure.MISSING,
            AdhanAudioCache.validateLocalFile(missing).failure
        )

        val tiny = File(dir, "tiny.mp3").apply { writeBytes(ByteArray(128) { 1 }) }
        assertEquals(
            AudioValidationFailure.TOO_SMALL,
            AdhanAudioCache.validateLocalFile(tiny, expectedSizeBytes = 0L).failure
        )

        val sample = ByteArray(10_000) { (it % 127).toByte() }
        val file = File(dir, "sample.mp3").apply { writeBytes(sample) }
        val realSha = sha256(sample)

        assertEquals(
            AudioValidationFailure.SIZE_MISMATCH,
            AdhanAudioCache.validateLocalFile(file, expectedSizeBytes = 12_345L, expectedSha256 = realSha).failure
        )
        assertEquals(
            AudioValidationFailure.SHA256_MISMATCH,
            AdhanAudioCache.validateLocalFile(
                file,
                expectedSizeBytes = sample.size.toLong(),
                expectedSha256 = "0".repeat(64)
            ).failure
        )
        val ok = AdhanAudioCache.validateLocalFile(
            file,
            expectedSizeBytes = sample.size.toLong(),
            expectedSha256 = realSha
        )
        assertTrue(ok.isValid)
        assertNull(ok.failure)
    }

    @Test
    fun test02_adhanAlarmServiceRecordsValidationFailureAndFallbackChain() {
        val alarmUri: Uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: Uri.parse("content://settings/system/alarm_alert")
        ShadowMediaPlayer.addMediaInfo(
            DataSource.toDataSource(app, alarmUri),
            ShadowMediaPlayer.MediaInfo(60_000, 0)
        )

        val serviceIntent = Intent(app, AdhanAlarmService::class.java).apply {
            action = AdhanAlarmService.ACTION_START_ADHAN
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, "الفجر")
            putExtra(AlarmScheduler.EXTRA_PRAYER_KEY, PrayerKey.FAJR.name)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, "nasser_alqatami")
            putExtra(AdhanAlarmActivity.EXTRA_IS_TEST, true)
            putExtra(AlarmScheduler.EXTRA_SCHEDULED_AT_MILLIS, System.currentTimeMillis())
        }

        val controller = Robolectric.buildService(AdhanAlarmService::class.java, serviceIntent)
        controller.create().startCommand(0, 1)
        shadowOf(Looper.getMainLooper()).idle()

        val logs = prefs.loadAdhanLogs()
        assertTrue("Expected at least one diagnostic log entry", logs.isNotEmpty())
        val latest = logs.first()
        val audioStatus = latest.audioStatus.orEmpty()
        assertNotNull("Expected failure reason error recorded", latest.error)
        assertTrue("Expected MISSING code in error: ${latest.error}", latest.error!!.contains("MISSING"))
        assertTrue(
            "Expected fallback chain to bundled Fajr Adhan in audioStatus: $audioStatus",
            audioStatus.contains("local:nasser_alqatami(MISSING)") &&
                audioStatus.contains("raw:bundled_fajr")
        )

        controller.destroy()
    }

    @Test
    fun test03_systemAlarmMigratesToAdhanDefaultOnlyWhenNotExplicitlyChosen() {
        val rawPrefs = app.getSharedPreferences("nusuk_prefs", Context.MODE_PRIVATE)

        // Legacy install where system_alarm was merely the old default
        rawPrefs.edit()
            .clear()
            .putString("muezzin_id", AdhanManifestRepository.LEGACY_SYSTEM_ALARM_ID)
            .putBoolean("muezzin_explicitly_chosen", false)
            .putBoolean("muezzin_default_migrated_v5", false)
            .commit()

        val migrated = prefs.load()
        assertEquals(AdhanManifestRepository.DEFAULT_MUEZZIN_ID, migrated.muezzinId)

        // User who explicitly chose phone alarm tone keeps it
        rawPrefs.edit()
            .clear()
            .putString("muezzin_id", AdhanManifestRepository.LEGACY_SYSTEM_ALARM_ID)
            .putBoolean("muezzin_explicitly_chosen", true)
            .putBoolean("muezzin_default_migrated_v5", false)
            .commit()

        val preserved = prefs.load()
        assertEquals(AdhanManifestRepository.LEGACY_SYSTEM_ALARM_ID, preserved.muezzinId)
    }

    @Test
    fun test04_selectingUndownloadedMuezzinQueuesPendingAndAutoPromotesOnCompletion() {
        val validBytes = ByteArray(10_240) { (it % 97).toByte() }
        val validSha = sha256(validBytes)
        val overrideJson = """
            {
              "schemaVersion": 1,
              "manifestVersion": 99,
              "defaultMuezzinId": "adhan_default",
              "muezzins": [
                {
                  "id": "adhan_default",
                  "nameAr": "الأذان الافتراضي",
                  "isDefault": true
                },
                {
                  "id": "custom_test_muezzin",
                  "nameAr": "مؤذن تجريبي",
                  "originAr": "اختبار",
                  "fileName": "custom_test_muezzin.mp3",
                  "audioUrl": "https://example.com/custom_test_muezzin.mp3",
                  "sizeBytes": ${validBytes.size},
                  "sha256": "$validSha",
                  "isDefault": false
                }
              ]
            }
        """.trimIndent()
        val dir = AdhanAudioCache.audioDir(app).apply { mkdirs() }
        File(dir, "manifest_override.json").writeText(overrideJson)
        AdhanManifestRepository.resetCacheForTests()
        AdhanAudioRepository.resetForTests()

        val settingsVm = ViewModelProvider(store, container.settingsViewModelFactory())[SettingsViewModel::class.java]
        drainCoroutines()

        // Selecting an undownloaded muezzin sets pendingDefaultMuezzinId while keeping adhan_default active
        settingsVm.selectMuezzin("custom_test_muezzin")
        drainCoroutines()

        assertEquals(AdhanManifestRepository.DEFAULT_MUEZZIN_ID, container.settingsRepository.current.muezzinId)
        assertEquals("custom_test_muezzin", container.settingsRepository.current.pendingDefaultMuezzinId)
        assertEquals("custom_test_muezzin", settingsVm.uiState.value.pendingDefaultMuezzinId)

        // Simulate valid download completion on disk (clear QUEUED flag so refreshLocalStates verifies file)
        File(dir, "custom_test_muezzin.mp3").writeBytes(validBytes)
        AdhanAudioRepository.resetForTests()
        AdhanAudioRepository.refreshLocalStates(app)
        drainCoroutines()

        assertEquals(
            AdhanDownloadStatus.DOWNLOADED,
            AdhanAudioRepository.downloadStates.value["custom_test_muezzin"]?.status
        )
        assertEquals("custom_test_muezzin", container.settingsRepository.current.muezzinId)
        assertTrue(container.settingsRepository.current.muezzinExplicitlyChosen)
        assertNull(container.settingsRepository.current.pendingDefaultMuezzinId)
        assertNull(settingsVm.uiState.value.pendingDefaultMuezzinId)
    }

    @Test
    fun test05_prayerViewModelPromptsOnMissingMuezzinBeforeTestAndProceedsWithDefault() {
        container.settingsRepository.update {
            it.copy(
                muezzinId = "nasser_alqatami",
                muezzinExplicitlyChosen = true
            )
        }
        val prayerVm = ViewModelProvider(store, container.prayerViewModelFactory())[PrayerViewModel::class.java]
        drainCoroutines()

        prayerVm.scheduleRealSystemAdhanTest5s()
        drainCoroutines()

        val prompt5s = prayerVm.uiState.value.missingMuezzinTestPrompt
        assertNotNull("Expected missing muezzin prompt for 5s test", prompt5s)
        assertEquals("nasser_alqatami", prompt5s?.muezzinId)
        assertEquals(PendingAdhanTestKind.TEST_5S, prompt5s?.testKind)

        prayerVm.proceedPendingAdhanTestWithDefault()
        drainCoroutines()
        assertNull(prayerVm.uiState.value.missingMuezzinTestPrompt)

        prayerVm.scheduleTestAllAdhans(enableRebootRestore = false)
        drainCoroutines()
        val promptAll = prayerVm.uiState.value.missingMuezzinTestPrompt
        assertNotNull("Expected missing muezzin prompt for 2m test", promptAll)
        assertEquals(PendingAdhanTestKind.TEST_ALL_2M, promptAll?.testKind)

        prayerVm.dismissMissingMuezzinTestPrompt()
        drainCoroutines()
        assertNull(prayerVm.uiState.value.missingMuezzinTestPrompt)
    }

    @Test
    fun test06_alarmSchedulerForwardsMuezzinIdAndReceiverResolvesManifestMuezzin() {
        container.settingsRepository.update {
            it.copy(
                muezzinId = "nasser_alqatami",
                muezzinExplicitlyChosen = true
            )
        }
        AlarmScheduler.scheduleDiagnosticAdhanTest(app, delaySeconds = 5)

        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val scheduled = shadowOf(alarmManager).scheduledAlarms
        val diagAlarm = scheduled.firstOrNull {
            val op = it.operation ?: return@firstOrNull false
            shadowOf(op).savedIntent.action == AlarmScheduler.ACTION_TEST_ADHAN_ALARM
        }
        assertNotNull("Expected scheduled diagnostic alarm", diagAlarm)
        val pendingIntent = diagAlarm!!.operation
        val receiverIntent = shadowOf(pendingIntent).savedIntent
        assertEquals(
            "nasser_alqatami",
            receiverIntent.getStringExtra(AlarmScheduler.EXTRA_MUEZZIN_ID)
        )

        // Dispatch through AlarmReceiver and confirm manifest muezzin is forwarded to service
        val receiver = AlarmReceiver()
        receiver.onReceive(app, receiverIntent)
        shadowOf(Looper.getMainLooper()).idle()

        val startedService = shadowOf(app).nextStartedService
        assertNotNull("Expected AdhanAlarmService start intent", startedService)
        assertEquals(
            "nasser_alqatami",
            startedService?.getStringExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID)
        )
        assertFalse(AdhanManifestRepository.isBuiltInDefaultId("nasser_alqatami"))
    }
}

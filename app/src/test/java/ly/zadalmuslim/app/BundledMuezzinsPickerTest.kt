package ly.zadalmuslim.app

import android.app.Application
import android.content.Context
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
import ly.zadalmuslim.app.data.AdhanAudioResolver
import ly.zadalmuslim.app.data.AdhanAudioSource
import ly.zadalmuslim.app.data.AdhanAudioValidation
import ly.zadalmuslim.app.data.AdhanDownloadStatus
import ly.zadalmuslim.app.data.AdhanManifestRepository
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.di.AppContainer
import ly.zadalmuslim.app.model.MuezzinDownloadInfo
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.nativealarm.AdhanWorkScheduler
import ly.zadalmuslim.app.util.AdhanAudioCache
import ly.zadalmuslim.app.util.AdhanPreviewPlayer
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
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BundledMuezzinsPickerTest {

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
        prefs = NusukPreferences(app)
        container = AppContainer(app)
        store = ViewModelStore()
    }

    @After
    fun tearDown() {
        store.clear()
        AdhanManifestRepository.resetCacheForTests()
        AdhanAudioRepository.resetForTests()
        AdhanAudioCache.audioDir(app).deleteRecursively()
        Dispatchers.resetMain()
    }

    private fun drain() {
        testDispatcher.scheduler.advanceUntilIdle()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun resolveBundledRawResId_usesManifestRawResName_andHandlesLegacyAndUnknown() {
        val customManifest = listOf(
            MuezzinDownloadInfo(
                id = "custom_haram",
                nameAr = "حرم مخصص",
                originAr = "مكة",
                audioUrl = null,
                bundled = true,
                rawResName = "adhan_custom_haram"
            ),
            MuezzinDownloadInfo(
                id = "bundled_missing",
                nameAr = "مدمج مفقود",
                originAr = "محلي",
                audioUrl = null,
                bundled = true,
                rawResName = "adhan_does_not_exist"
            )
        )
        val lookup: (String) -> Int = { resName ->
            when (resName) {
                "adhan_custom_haram" -> 777
                "adhan_regular" -> 101
                "adhan_fajr" -> 102
                else -> 0
            }
        }

        // Manifest-driven new bundled ID
        assertEquals(777, AdhanManifestRepository.resolveBundledRawResId("custom_haram", customManifest, lookup))
        // Legacy ID aliases still resolve safely
        assertEquals(101, AdhanManifestRepository.resolveBundledRawResId("bundled_regular", customManifest, lookup))
        assertEquals(102, AdhanManifestRepository.resolveBundledRawResId("bundled_fajr", customManifest, lookup))
        // Missing bundled resource returns 0
        assertEquals(0, AdhanManifestRepository.resolveBundledRawResId("bundled_missing", customManifest, lookup))
        // Unknown and system_alarm return 0
        assertEquals(0, AdhanManifestRepository.resolveBundledRawResId("unknown_id", customManifest, lookup))
        assertEquals(0, AdhanManifestRepository.resolveBundledRawResId("system_alarm", customManifest, lookup))
    }

    @Test
    fun getVisibleMuezzins_hidesBundledEntriesWithMissingRawResources() {
        val manifest = AdhanManifestRepository.loadManifest(app, forceReload = true)
        assertEquals(7, manifest.manifestVersion)
        // Old downloadable duplicates removed from manifest
        assertNull(manifest.muezzins.firstOrNull { it.id == "makkah" })
        assertNull(manifest.muezzins.firstOrNull { it.id == "madinah" })
        assertNull(manifest.muezzins.firstOrNull { it.id == "alaqsa" })
        // New bundled placeholders exist in manifest
        assertNotNull(manifest.muezzins.firstOrNull { it.id == "bundled_makkah" && it.bundled && it.rawResName == "adhan_makkah" })
        assertNotNull(manifest.muezzins.firstOrNull { it.id == "bundled_madinah" && it.bundled && it.rawResName == "adhan_madinah" })
        assertNotNull(manifest.muezzins.firstOrNull { it.id == "bundled_alaqsa" && it.bundled && it.rawResName == "adhan_alaqsa" })

        val visible = AdhanManifestRepository.getVisibleMuezzins(app)
        // Present bundled files are shown
        assertTrue(visible.any { it.id == "bundled_regular" })
        assertTrue(visible.any { it.id == "bundled_fajr" })
        // Missing owner-supplied bundled files are hidden automatically
        assertFalse(visible.any { it.id == "bundled_makkah" })
        assertFalse(visible.any { it.id == "bundled_madinah" })
        assertFalse(visible.any { it.id == "bundled_alaqsa" })
        // Optional downloads and system_alarm remain visible
        assertTrue(visible.any { it.id == "system_alarm" })
        assertTrue(visible.any { it.id == "nasser_alqatami" })
        assertTrue(visible.any { it.id == "alafasy" })
    }

    @Test
    fun preferencesMigration_movesLegacyMakkahMadinahAlaqsaAndDeletesOldFiles() {
        val rawPrefs = app.getSharedPreferences("nusuk_prefs", Context.MODE_PRIVATE)
        val dir = AdhanAudioCache.audioDir(app).apply { mkdirs() }

        for (legacyId in listOf("makkah", "madinah", "alaqsa")) {
            val oldFile = File(dir, "$legacyId.mp3").apply { writeBytes(ByteArray(128) { 1 }) }
            assertTrue("Old file should exist before migration: $legacyId", oldFile.exists())

            rawPrefs.edit()
                .clear()
                .putString("muezzin_id", legacyId)
                .putBoolean("muezzin_explicitly_chosen", true)
                .putString("pending_default_muezzin_id", legacyId)
                .commit()

            val loaded = prefs.load()
            // Since owner-supplied adhan_makkah/madinah/alaqsa are not yet placed in res/raw/,
            // migration safely lands on bundled_regular and deletes the old downloaded file.
            assertEquals(AdhanManifestRepository.DEFAULT_MUEZZIN_ID, loaded.muezzinId)
            assertNull(loaded.pendingDefaultMuezzinId)
            assertFalse("Old file should be deleted after migration: $legacyId", oldFile.exists())
        }
    }

    @Test
    fun fallbackChain_respectsPrayerScopeAndAvailableBundledOrder() {
        val list = listOf(
            MuezzinDownloadInfo(
                id = "bundled_fajr",
                nameAr = "فجر مدمج",
                originAr = "محلي",
                audioUrl = null,
                bundled = true,
                rawResName = "adhan_fajr",
                prayerScope = MuezzinDownloadInfo.PRAYER_SCOPE_FAJR_ONLY
            ),
            MuezzinDownloadInfo(
                id = "bundled_makkah",
                nameAr = "مكة مدمج",
                originAr = "مكة",
                audioUrl = null,
                bundled = true,
                rawResName = "adhan_makkah",
                prayerScope = MuezzinDownloadInfo.PRAYER_SCOPE_ALL
            ),
            MuezzinDownloadInfo(
                id = "bundled_missing",
                nameAr = "مفقود",
                originAr = "محلي",
                audioUrl = null,
                bundled = true,
                rawResName = "adhan_missing",
                prayerScope = MuezzinDownloadInfo.PRAYER_SCOPE_ALL
            )
        )
        val lookup: (String) -> Int = { res ->
            when (res) {
                "adhan_fajr" -> 201
                "adhan_makkah" -> 202
                else -> 0
            }
        }

        // Fajr picks FAJR_ONLY bundled entry first
        val fajrRes = AdhanAudioResolver.resolve(
            prayerKey = PrayerKey.FAJR,
            prayerSpecificMuezzin = null,
            selectedDefaultMuezzin = list[2], // missing bundled
            validateDownloaded = { AdhanAudioValidation(false) },
            rawResLookup = lookup,
            manifestMuezzins = list
        )
        assertEquals(AdhanAudioSource.BundledRaw("bundled_fajr", 201), fajrRes.source)

        // Dhuhr skips FAJR_ONLY bundled entry and picks available ALL bundled entry
        val dhuhrRes = AdhanAudioResolver.resolve(
            prayerKey = PrayerKey.DHUHR,
            prayerSpecificMuezzin = null,
            selectedDefaultMuezzin = list[0], // fajr-only selected as default
            validateDownloaded = { AdhanAudioValidation(false) },
            rawResLookup = lookup,
            manifestMuezzins = list
        )
        assertEquals(AdhanAudioSource.BundledRaw("bundled_makkah", 202), dhuhrRes.source)

        // No available bundled entries falls back to SystemAlarm
        val noneRes = AdhanAudioResolver.resolve(
            prayerKey = PrayerKey.ASR,
            prayerSpecificMuezzin = null,
            selectedDefaultMuezzin = list[2],
            validateDownloaded = { AdhanAudioValidation(false) },
            rawResLookup = { 0 },
            manifestMuezzins = list
        )
        assertEquals(AdhanAudioSource.SystemAlarm, noneRes.source)
    }

    @Test
    fun previewPlayer_offlineUndownloaded_reportsNoConnectionWithoutFallbackTone() {
        val player = AdhanPreviewPlayer(app)
        player.networkCheckOverride = { false }
        player.togglePreview("nasser_alqatami", "https://example.com/nasser.mp3")
        val state = player.state.value
        assertFalse(state.isPlaying)
        assertFalse(state.isLoading)
        assertEquals("nasser_alqatami", state.activeMuezzinId)
        assertEquals(app.getString(R.string.muezzin_preview_no_connection), state.errorMessage)
        player.stop()
    }

    @Test
    fun settingsViewModel_tapPreviewsOnly_confirmAppliesOrPromptsDownload_cancelKeepsSettings() {
        val validBytes = ByteArray(10_240) { (it % 73).toByte() }
        val validSha = sha256(validBytes)
        val overrideJson = """
            {
              "schemaVersion": 1,
              "manifestVersion": 10,
              "defaultMuezzinId": "bundled_regular",
              "muezzins": [
                {
                  "id": "bundled_regular",
                  "nameAr": "الأذان المدمج (عادي)",
                  "isDefault": true,
                  "bundled": true,
                  "rawResName": "adhan_regular"
                },
                {
                  "id": "bundled_fajr",
                  "nameAr": "الأذان المدمج (الفجر)",
                  "isDefault": true,
                  "bundled": true,
                  "rawResName": "adhan_fajr",
                  "prayerScope": "FAJR_ONLY"
                },
                {
                  "id": "optional_dl",
                  "nameAr": "مؤذن اختياري",
                  "originAr": "اختبار",
                  "fileName": "optional_dl.mp3",
                  "audioUrl": "https://example.com/optional_dl.mp3",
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

        val vm = ViewModelProvider(store, container.settingsViewModelFactory())[SettingsViewModel::class.java]
        drain()

        // 1) Tapping card previews only — never changes active settings or enqueues download
        vm.tapMuezzinForPreview("optional_dl")
        drain()
        assertEquals("optional_dl", vm.uiState.value.selectedPreviewMuezzinId)
        assertEquals("bundled_regular", container.settingsRepository.current.muezzinId)
        assertNull(container.settingsRepository.current.pendingDefaultMuezzinId)
        assertFalse(AdhanAudioRepository.downloadStates.value["optional_dl"]?.status == AdhanDownloadStatus.QUEUED)

        // 2) Confirming an undownloaded muezzin opens confirmation dialog first
        vm.requestConfirmMuezzin("optional_dl")
        drain()
        assertEquals("optional_dl", vm.uiState.value.pendingConfirmDownloadMuezzin?.id)
        assertEquals("bundled_regular", container.settingsRepository.current.muezzinId)
        assertFalse(AdhanAudioRepository.downloadStates.value["optional_dl"]?.status == AdhanDownloadStatus.QUEUED)

        // 3) Cancelling dialog changes nothing
        vm.dismissPendingMuezzinDownload()
        drain()
        assertNull(vm.uiState.value.pendingConfirmDownloadMuezzin)
        assertEquals("bundled_regular", container.settingsRepository.current.muezzinId)
        assertFalse(AdhanAudioRepository.downloadStates.value["optional_dl"]?.status == AdhanDownloadStatus.QUEUED)

        // 4) Confirming bundled muezzin applies immediately with snackbar
        vm.requestConfirmMuezzin("bundled_fajr")
        drain()
        assertEquals("bundled_fajr", container.settingsRepository.current.muezzinId)
        assertTrue(vm.uiState.value.snackbarMessage.orEmpty().contains("الأذان المدمج (الفجر)"))

        // 5) Confirming download dialog enqueues download, keeps previous active, then auto-promotes
        vm.requestConfirmMuezzin("optional_dl")
        vm.confirmPendingMuezzinDownload()
        drain()
        assertEquals(AdhanDownloadStatus.QUEUED, AdhanAudioRepository.downloadStates.value["optional_dl"]?.status)
        assertEquals("bundled_fajr", container.settingsRepository.current.muezzinId)
        assertEquals("optional_dl", container.settingsRepository.current.pendingDefaultMuezzinId)

        File(dir, "optional_dl.mp3").writeBytes(validBytes)
        AdhanAudioRepository.resetForTests()
        AdhanAudioRepository.refreshLocalStates(app)
        drain()
        assertEquals(AdhanDownloadStatus.DOWNLOADED, AdhanAudioRepository.downloadStates.value["optional_dl"]?.status)
        assertEquals("optional_dl", container.settingsRepository.current.muezzinId)
        assertNull(container.settingsRepository.current.pendingDefaultMuezzinId)
    }
}

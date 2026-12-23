package ly.zadalmuslim.app

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import ly.zadalmuslim.app.data.AdhanManifestRepository
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.data.quran.QuranDatabase
import ly.zadalmuslim.app.data.quran.QuranRepository
import ly.zadalmuslim.app.data.quran.RecitationAudioRepository
import ly.zadalmuslim.app.data.quran.RecitationDownloadResult
import ly.zadalmuslim.app.data.quran.RecitationDownloadStatus
import ly.zadalmuslim.app.data.quran.RecitationManifest
import ly.zadalmuslim.app.data.quran.RecitationManifestEntry
import ly.zadalmuslim.app.data.quran.RecitationManifestRepository
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.nativealarm.AlarmScheduler
import ly.zadalmuslim.app.util.AdhanAudioCache
import ly.zadalmuslim.app.util.MushafPageAudioPlayer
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QuranOfflineAndRecitationTest {

    private lateinit var context: Application
    private lateinit var db: QuranDatabase
    private lateinit var repo: QuranRepository
    private lateinit var dbFile: File
    private lateinit var alarmManager: AlarmManager
    private lateinit var shadowAlarmManager: ShadowAlarmManager

    private val defaultTestTimings = mapOf(
        PrayerKey.FAJR to "05:00",
        PrayerKey.SUNRISE to "06:30",
        PrayerKey.DHUHR to "12:30",
        PrayerKey.ASR to "15:45",
        PrayerKey.MAGHRIB to "18:15",
        PrayerKey.ISHA to "19:45"
    )

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        RecitationManifestRepository.resetCacheForTests()
        RecitationAudioRepository.resetForTests()
        QuranRepository.resetForTests()
        QuranDatabase.resetForTests()
        ShadowMediaPlayer.resetStaticState()

        dbFile = context.getDatabasePath("test_zad_quran.db")
        if (dbFile.exists()) dbFile.delete()
        File(dbFile.path + "-wal").delete()
        File(dbFile.path + "-shm").delete()

        RecitationAudioRepository.rootDir(context).deleteRecursively()

        db = createFileBackedDb()
        repo = QuranRepository(context, db)

        alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        shadowAlarmManager = shadowOf(alarmManager)
    }

    @After
    fun tearDown() {
        runCatching { db.close() }
        QuranRepository.resetForTests()
        QuranDatabase.resetForTests()
        RecitationAudioRepository.resetForTests()
        RecitationManifestRepository.resetCacheForTests()
        ShadowMediaPlayer.resetStaticState()
        RecitationAudioRepository.rootDir(context).deleteRecursively()
        dbFile.delete()
        File(dbFile.path + "-wal").delete()
        File(dbFile.path + "-shm").delete()
    }

    private fun createFileBackedDb(): QuranDatabase =
        Room.databaseBuilder(context, QuranDatabase::class.java, dbFile.name)
            .allowMainThreadQueries()
            .build()

    private fun sha256(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).joinToString("") { "%02x".format(it) }
    }

    private fun sampleTestQuranJson(): String = """
        {
          "source": "Unit Test Fixture",
          "license": "Test Only - Not Bundled",
          "surahs": [
            {
              "number": 1,
              "nameAr": "سورة الفاتحة",
              "revelationTypeAr": "مكية",
              "ayahsCount": 2,
              "startPage": 1,
              "ayahs": [
                { "numberInSurah": 1, "globalNumber": 1, "text": "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ", "page": 1, "juz": 1, "hizb": 1 },
                { "numberInSurah": 2, "globalNumber": 2, "text": "الْحَمْدُ لِلَّهِ رَبِّ الْعَالَمِينَ", "page": 1, "juz": 1, "hizb": 1 }
              ]
            },
            {
              "number": 112,
              "nameAr": "سورة الإخلاص",
              "revelationTypeAr": "مكية",
              "ayahsCount": 2,
              "startPage": 604,
              "ayahs": [
                { "numberInSurah": 1, "globalNumber": 6222, "text": "قُلْ هُوَ اللَّهُ أَحَدٌ", "page": 604, "juz": 30, "hizb": 60 },
                { "numberInSurah": 2, "globalNumber": 6223, "text": "اللَّهُ الصَّمَدُ", "page": 604, "juz": 30, "hizb": 60 }
              ]
            }
          ]
        }
    """.trimIndent()

    private fun countRealPrayerAlarms(): Int = shadowAlarmManager.scheduledAlarms.count { alarm ->
        val intent = shadowOf(alarm.operation).savedIntent
        intent?.action == AlarmScheduler.ACTION_PRAYER_ADHAN &&
            !intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_TEST, false)
    }

    private fun writeRecitationManifestOverride(entries: List<RecitationManifestEntry>) {
        val dir = RecitationAudioRepository.rootDir(context).apply { mkdirs() }
        val entriesJson = entries.joinToString(",") { e ->
            val urlJson = e.audioUrl?.let { "\"$it\"" } ?: "null"
            """
            {
              "qariId": "${e.qariId}",
              "surahNumber": ${e.surahNumber},
              "fileName": "${e.fileName}",
              "audioUrl": $urlJson,
              "sizeBytes": ${e.sizeBytes},
              "sha256": "${e.sha256}",
              "version": ${e.version}
            }
            """.trimIndent()
        }
        File(dir, "recitation_manifest_override.json").writeText(
            """
            {
              "schemaVersion": 1,
              "manifestVersion": 1,
              "entries": [$entriesJson]
            }
            """.trimIndent(),
            Charsets.UTF_8
        )
        RecitationManifestRepository.resetCacheForTests()
    }

    // 1. Open Mushaf offline — seeds 114 surahs and complete 6236 ayahs from bundled Tanzil asset
    @Test
    fun test01_openMushafOfflineSeedsSurahsWithoutNetwork() {
        runBlocking {
            RecitationAudioRepository.networkCheckOverride = { false }
            val meta = repo.ensureInitialized()
            val surahs = repo.surahsFlow.first()
            assertEquals(114, surahs.size)
            assertTrue(meta.isLoaded)
            assertTrue(meta.isComplete)
            assertEquals(6236, meta.ayahCount)
            assertEquals(114, meta.surahCount)
            assertTrue(meta.sourceName.contains("Tanzil"))
            assertTrue(meta.license.contains("CC BY 3.0"))
            val hits = repo.searchAyahsOffline("الحمد لله")
            assertTrue(hits.any { it.surahNumber == 1 && it.numberInSurah == 2 })
        }
    }

    // 2. Display Ayah text from local Room storage
    @Test
    fun test02_displayAyahTextFromLocalRoomStorage() {
        runBlocking {
            val meta = repo.importQuranTextJson(sampleTestQuranJson())
            assertTrue(meta.isLoaded)
            assertEquals(4, meta.ayahCount)
            val ayahs = repo.getAyahsBySurah(1)
            assertEquals(2, ayahs.size)
            assertTrue(ayahs[0].text.contains("الرَّحِيمِ"))
            assertEquals(2, ayahs[1].numberInSurah)
        }
    }

    // 3. Search Surah offline (diacritic-insensitive and by number)
    @Test
    fun test03_searchSurahOfflineNormalizedAndByNumber() {
        runBlocking {
            repo.ensureInitialized()
            val byPlain = repo.searchSurahsOffline("الاخلاص")
            assertTrue(byPlain.any { it.number == 112 })
            val byNumber = repo.searchSurahsOffline("112")
            assertEquals(1, byNumber.size)
            assertEquals(112, byNumber.first().number)
        }
    }

    // 4. Search Ayah offline (diacritic-insensitive)
    @Test
    fun test04_searchAyahOfflineNormalized() {
        runBlocking {
            repo.importQuranTextJson(sampleTestQuranJson())
            val hits = repo.searchAyahsOffline("الحمد لله")
            assertEquals(1, hits.size)
            assertEquals(1, hits.first().surahNumber)
            assertEquals(2, hits.first().numberInSurah)
        }
    }

    // 5. Save last reading position
    @Test
    fun test05_saveLastReadingPosition() {
        runBlocking {
            repo.ensureInitialized()
            repo.saveReadingProgress(surahNumber = 18, ayahNumber = 10, page = 294, scrollIndex = 9, scrollOffset = 42)
            val saved = repo.getReadingProgress()
            assertNotNull(saved)
            assertEquals(18, saved?.surahNumber)
            assertEquals(10, saved?.ayahNumber)
            assertEquals(294, saved?.page)
            assertEquals(9, saved?.scrollIndex)
            assertEquals(42, saved?.scrollOffset)
        }
    }

    // 6. Restore last reading position after reopening DB
    @Test
    fun test06_restoreLastReadingPositionAfterReopeningDb() {
        runBlocking {
            repo.ensureInitialized()
            repo.saveReadingProgress(surahNumber = 36, ayahNumber = 5, page = 440, scrollIndex = 4, scrollOffset = 18)
            db.close()

            db = createFileBackedDb()
            repo = QuranRepository(context, db)
            val restored = repo.getReadingProgress()
            assertNotNull(restored)
            assertEquals(36, restored?.surahNumber)
            assertEquals(5, restored?.ayahNumber)
            assertEquals(440, restored?.page)
            assertEquals(4, restored?.scrollIndex)
            assertEquals(18, restored?.scrollOffset)
        }
    }

    // 7. Add bookmark
    @Test
    fun test07_addBookmark() {
        runBlocking {
            repo.ensureInitialized()
            val id = repo.addBookmark(surahNumber = 2, surahNameAr = "سورة البقرة", ayahNumber = 255, page = 42)
            assertTrue(id > 0L)
            val all = repo.getAllBookmarks()
            assertEquals(1, all.size)
            assertEquals(255, all.first().ayahNumber)
        }
    }

    // 8. Remove bookmark
    @Test
    fun test08_removeBookmark() {
        runBlocking {
            repo.ensureInitialized()
            val id = repo.addBookmark(surahNumber = 18, surahNameAr = "سورة الكهف", ayahNumber = 1, page = 293)
            repo.removeBookmarkById(id)
            assertTrue(repo.getAllBookmarks().isEmpty())
        }
    }

    // 9. Bookmarks persist after closing and reopening DB
    @Test
    fun test09_bookmarksPersistAfterReopeningDb() {
        runBlocking {
            repo.ensureInitialized()
            repo.addBookmark(surahNumber = 67, surahNameAr = "سورة الملك", ayahNumber = 3, page = 562)
            db.close()

            db = createFileBackedDb()
            repo = QuranRepository(context, db)
            val all = repo.getAllBookmarks()
            assertEquals(1, all.size)
            assertEquals(67, all.first().surahNumber)
            assertEquals(3, all.first().ayahNumber)
        }
    }

    // 10. Opening Mushaf triggers zero recitation downloads/HTTP requests
    @Test
    fun test10_openingMushafTriggersZeroRecitationDownloads() {
        runBlocking {
            RecitationAudioRepository.networkCheckOverride = { false }
            repo.ensureInitialized()
            RecitationAudioRepository.refreshLocalStates(context, "ar.alafasy")
            val states = RecitationAudioRepository.downloadStates.value.values
            assertTrue(
                "Opening Mushaf must not start or queue any recitation download",
                states.none {
                    it.status == RecitationDownloadStatus.DOWNLOADING ||
                        it.status == RecitationDownloadStatus.QUEUED ||
                        it.status == RecitationDownloadStatus.VERIFYING
                }
            )
            assertFalse(RecitationAudioRepository.getPartFile(context, "ar.alafasy", 1).exists())
            assertFalse(RecitationAudioRepository.getTargetFile(context, "ar.alafasy", 1).exists())
        }
    }

    // 11. Play valid local recitation file offline via MushafPageAudioPlayer
    @Test
    fun test11_playValidLocalRecitationOffline() {
        val qariId = "ar.alafasy"
        val validBytes = ByteArray(10_240) { (it % 127).toByte() }
        val expectedSha = sha256(validBytes)
        val entry = RecitationManifestEntry(
            qariId = qariId,
            surahNumber = 1,
            fileName = "surah_001.mp3",
            audioUrl = null,
            sizeBytes = validBytes.size.toLong(),
            sha256 = expectedSha
        )
        writeRecitationManifestOverride(listOf(entry))

        val target = RecitationAudioRepository.getTargetFile(context, qariId, 1)
        target.parentFile?.mkdirs()
        target.writeBytes(validBytes)

        val mediaInfo = ShadowMediaPlayer.MediaInfo(60_000, 0)
        ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(target.absolutePath), mediaInfo)

        val localFile = RecitationAudioRepository.getValidLocalSurahFile(context, qariId, 1)
        assertNotNull(localFile)

        val player = MushafPageAudioPlayer().apply {
            networkCheckOverride = { false }
        }
        val started = player.playSurah(
            context = context,
            qariId = qariId,
            surahNumber = 1,
            surahNameAr = "سورة الفاتحة",
            localFile = localFile,
            streamUrl = null
        )
        assertTrue(started)
        assertTrue(player.state.value.isPlaying)
        assertEquals(MushafPageAudioPlayer.SOURCE_LOCAL_OFFLINE, player.state.value.source)
        player.stop()
    }

    // 12. Reject incomplete/truncated recitation file
    @Test
    fun test12_rejectIncompleteOrTruncatedRecitationFile() {
        val qariId = "ar.alafasy"
        val entry = RecitationManifestEntry(
            qariId = qariId,
            surahNumber = 1,
            fileName = "surah_001.mp3",
            sizeBytes = 12_000L,
            sha256 = ""
        )
        writeRecitationManifestOverride(listOf(entry))
        val target = RecitationAudioRepository.getTargetFile(context, qariId, 1)
        target.parentFile?.mkdirs()
        target.writeBytes(ByteArray(500) { 1 }) // truncated

        assertNull(RecitationAudioRepository.getValidLocalSurahFile(context, qariId, 1))
        assertFalse(RecitationAudioRepository.isValidLocalRecitationFile(target, entry.sizeBytes))
    }

    // 13. Handle recitation download failure cleanly
    @Test
    fun test13_handleRecitationDownloadFailureCleanly() {
        runBlocking {
            val entry = RecitationManifestEntry(
                qariId = "ar.alafasy",
                surahNumber = 112,
                audioUrl = "https://example.org/quran/112.mp3",
                sizeBytes = 8192L
            )
            RecitationAudioRepository.networkCheckOverride = { true }
            val failingClient = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(503)
                        .message("Service Unavailable")
                        .body("down".toResponseBody("text/plain".toMediaType()))
                        .build()
                }).build()

            val result = RecitationAudioRepository.downloadSurah(context, entry, httpClient = failingClient)
            assertTrue(result is RecitationDownloadResult.Failure)
            assertTrue((result as RecitationDownloadResult.Failure).retryable)
            assertEquals(
                RecitationDownloadStatus.FAILED,
                RecitationAudioRepository.downloadStates.value[entry.key]?.status
            )
        }
    }

    // 14. Delete .part temp file on integrity/SHA-256 failure
    @Test
    fun test14_deletePartTempFileOnIntegrityFailure() {
        runBlocking {
            val badBytes = ByteArray(9000) { 9 }
            val entry = RecitationManifestEntry(
                qariId = "ar.alafasy",
                surahNumber = 113,
                audioUrl = "https://example.org/quran/113.mp3",
                sizeBytes = badBytes.size.toLong(),
                sha256 = "0000000000000000000000000000000000000000000000000000000000000000"
            )
            RecitationAudioRepository.networkCheckOverride = { true }
            val badClient = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("Content-Type", "audio/mpeg")
                        .body(badBytes.toResponseBody("audio/mpeg".toMediaType()))
                        .build()
                }).build()

            val result = RecitationAudioRepository.downloadSurah(context, entry, httpClient = badClient)
            assertTrue(result is RecitationDownloadResult.Failure)
            assertFalse(RecitationAudioRepository.getPartFile(context, entry.qariId, entry.surahNumber).exists())
            assertFalse(RecitationAudioRepository.getTargetFile(context, entry.qariId, entry.surahNumber).exists())
        }
    }

    // 15. Preserve old valid recitation file when update fails or mismatches SHA-256
    @Test
    fun test15_preserveOldValidRecitationFileWhenUpdateFails() {
        runBlocking {
            val oldBytes = ByteArray(9000) { 7 }
            val oldSha = sha256(oldBytes)
            val badNewBytes = ByteArray(9000) { 3 }
            val entry = RecitationManifestEntry(
                qariId = "ar.alafasy",
                surahNumber = 114,
                audioUrl = "https://example.org/quran/114.mp3",
                sizeBytes = oldBytes.size.toLong(),
                sha256 = oldSha
            )
            writeRecitationManifestOverride(listOf(entry))
            val target = RecitationAudioRepository.getTargetFile(context, entry.qariId, entry.surahNumber)
            target.parentFile?.mkdirs()
            target.writeBytes(oldBytes)

            RecitationAudioRepository.networkCheckOverride = { true }
            val badUpdateClient = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("Content-Type", "audio/mpeg")
                        .body(badNewBytes.toResponseBody("audio/mpeg".toMediaType()))
                        .build()
                }).build()

            val result = RecitationAudioRepository.downloadSurah(context, entry, forceRedownload = true, httpClient = badUpdateClient)
            assertTrue(result is RecitationDownloadResult.Failure)
            assertTrue(target.exists())
            assertEquals(oldSha, AdhanAudioCache.computeSha256(target))
            assertFalse(RecitationAudioRepository.getPartFile(context, entry.qariId, entry.surahNumber).exists())
        }
    }

    // 16. Recitation download failure does not affect scheduled prayer alarms (35 real alarms remain)
    @Test
    fun test16_recitationDownloadFailureDoesNotAffectPrayerAlarms() {
        runBlocking {
            AlarmScheduler.rescheduleAll(context, defaultTestTimings)
            val beforeCount = countRealPrayerAlarms()
            assertEquals(35, beforeCount)

            val entry = RecitationManifestEntry(
                qariId = "ar.alafasy",
                surahNumber = 18,
                audioUrl = "https://example.org/quran/18.mp3",
                sizeBytes = 10_000L
            )
            RecitationAudioRepository.networkCheckOverride = { true }
            val droppedClient = OkHttpClient.Builder()
                .addInterceptor(Interceptor { throw IOException("Network dropped") })
                .build()

            val result = RecitationAudioRepository.downloadSurah(context, entry, httpClient = droppedClient)
            assertTrue(result is RecitationDownloadResult.Failure)
            assertEquals(35, countRealPrayerAlarms())
        }
    }

    // 17. Opening Mushaf or playing recitation does not alter AlarmScheduler scheduled alarms
    @Test
    fun test17_openingMushafOrPlayingRecitationPreservesPrayerAlarms() {
        runBlocking {
            AlarmScheduler.rescheduleAll(context, defaultTestTimings)
            val beforeCount = countRealPrayerAlarms()
            assertEquals(35, beforeCount)

            repo.ensureInitialized()
            repo.importQuranTextJson(sampleTestQuranJson())
            repo.saveReadingProgress(1, 1, 1)
            repo.addBookmark(1, "سورة الفاتحة", 2, 1)

            val validBytes = ByteArray(10_240) { 5 }
            val target = RecitationAudioRepository.getTargetFile(context, "ar.alafasy", 1)
            target.parentFile?.mkdirs()
            target.writeBytes(validBytes)
            ShadowMediaPlayer.addMediaInfo(
                DataSource.toDataSource(target.absolutePath),
                ShadowMediaPlayer.MediaInfo(30_000, 0)
            )
            val player = MushafPageAudioPlayer().apply { networkCheckOverride = { false } }
            assertTrue(player.playSurah(context, "ar.alafasy", 1, "سورة الفاتحة", target, null))
            player.stop()

            assertEquals(35, countRealPrayerAlarms())
        }
    }

    // 18. Incomplete Quran text file is rejected when requireComplete = true
    @Test
    fun test18_incompleteQuranAssetIsRejectedAsNotLoaded() {
        runBlocking {
            val meta = repo.importQuranTextJson(sampleTestQuranJson(), requireComplete = true)
            assertFalse(meta.isLoaded)
            assertFalse(meta.isComplete)
            assertEquals(4, meta.ayahCount)
            assertTrue(meta.statusMessageAr.contains("6236"))
            assertTrue(repo.getAyahsBySurah(1).isEmpty())
        }
    }

    // 19. Quran reader font size and font family preferences persist
    @Test
    fun test19_quranFontSizeAndFamilyPersistInPreferences() {
        val prefs = NusukPreferences(context)
        prefs.update { it.copy(quranFontSizeSp = 28, quranFontFamilyId = "ibm_plex") }
        val reloaded = NusukPreferences(context).load()
        assertEquals(28, reloaded.quranFontSizeSp)
        assertEquals("ibm_plex", reloaded.quranFontFamilyId)
    }

    // 20. Recitation supports HTTP Range resume (206) and clean deletion
    @Test
    fun test20_recitationResumeViaHttpRangeAndDelete() {
        runBlocking {
            val fullBytes = ByteArray(10_240) { idx -> (idx % 127).toByte() }
            val splitAt = 4_096
            val expectedSha = sha256(fullBytes)
            val partFile = RecitationAudioRepository.getPartFile(context, "ar.alafasy", 2)
            partFile.parentFile?.mkdirs()
            partFile.writeBytes(fullBytes.copyOfRange(0, splitAt))

            val seenRangeHeader = arrayOf<String?>(null)
            val rangeClient = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    val req = chain.request()
                    seenRangeHeader[0] = req.header("Range")
                    val remaining = fullBytes.copyOfRange(splitAt, fullBytes.size)
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(206)
                        .message("Partial Content")
                        .header("Content-Type", "audio/mpeg")
                        .body(remaining.toResponseBody("audio/mpeg".toMediaType()))
                        .build()
                })
                .build()
            RecitationAudioRepository.networkCheckOverride = { true }

            val entry = RecitationManifestEntry(
                qariId = "ar.alafasy",
                surahNumber = 2,
                audioUrl = "https://example.com/recitations/surah_002.mp3",
                sizeBytes = fullBytes.size.toLong(),
                sha256 = expectedSha
            )
            val result = RecitationAudioRepository.downloadSurah(context, entry, httpClient = rangeClient)
            assertTrue(result is RecitationDownloadResult.Success)
            assertEquals("bytes=$splitAt-", seenRangeHeader[0])
            val validFile = RecitationAudioRepository.getValidLocalSurahFile(
                context, "ar.alafasy", 2, fullBytes.size.toLong(), expectedSha
            )
            assertNotNull(validFile)
            assertTrue(RecitationAudioRepository.deleteRecitation(context, "ar.alafasy", 2))
            assertNull(RecitationAudioRepository.getValidLocalSurahFile(context, "ar.alafasy", 2))
        }
    }

    // 21. Bundled verified manifests (Quran, Adhan PD, Recitations MP3Quran) pass integrity checks
    @Test
    fun test21_bundledVerifiedManifestsAndLicensesAreValid() {
        val shaRegex = Regex("^[0-9a-f]{64}$")

        AdhanManifestRepository.resetCacheForTests()
        val adhanManifest = AdhanManifestRepository.loadManifest(context, forceReload = true)
        assertEquals("bundled_regular", adhanManifest.defaultMuezzinId)
        val verifiedAdhans = adhanManifest.muezzins.filter { !it.audioUrl.isNullOrBlank() }
        assertEquals(9, verifiedAdhans.size)
        verifiedAdhans.forEach { m ->
            assertTrue("Expected HTTPS URL for ${m.id}", AdhanManifestRepository.isValidHttpsUrl(m.audioUrl))
            assertTrue("Expected sizeBytes > 0 for ${m.id}", m.sizeBytes > 0L)
            assertTrue("Expected valid SHA-256 for ${m.id}", shaRegex.matches(m.sha256))
            assertTrue("Expected Public Domain license for ${m.id}", m.license.contains("Public Domain"))
            assertTrue("Expected HTTPS licenseUrl for ${m.id}", AdhanManifestRepository.isValidHttpsUrl(m.licenseUrl))
        }

        RecitationManifestRepository.resetCacheForTests()
        val recManifest = RecitationManifestRepository.loadManifest(context, forceReload = true)
        assertEquals(684, recManifest.entries.size)
        val surah1Entries = recManifest.entries.filter { it.surahNumber == 1 }
        assertEquals(6, surah1Entries.size)
        surah1Entries.forEach { e ->
            assertTrue("Expected HTTPS URL for ${e.key}", RecitationManifestRepository.isValidHttpsUrl(e.audioUrl))
            assertTrue("Expected sizeBytes > 0 for ${e.key}", e.sizeBytes > 0L)
            assertTrue("Expected valid SHA-256 for Surah 1 ${e.key}", shaRegex.matches(e.sha256))
            assertTrue("Expected HTTPS licenseUrl for ${e.key}", RecitationManifestRepository.isValidHttpsUrl(e.licenseUrl))
        }
        recManifest.entries.forEach { e ->
            assertTrue("Expected HTTPS URL for ${e.key}", RecitationManifestRepository.isValidHttpsUrl(e.audioUrl))
            assertTrue("Expected sizeBytes > 0 for ${e.key}", e.sizeBytes > 0L)
        }
    }

    // 22. Distinguish verified (with manifest SHA-256) vs unverified (optional missing SHA-256)
    @Test
    fun test22_distinguishesVerifiedFromUnverifiedRecitationFiles() {
        runBlocking {
            val mp3Bytes = ByteArray(8_192) { idx -> (idx % 127).toByte() }.apply {
                this[0] = 'I'.code.toByte()
                this[1] = 'D'.code.toByte()
                this[2] = '3'.code.toByte()
            }
            val realSha = sha256(mp3Bytes)
            val badTextBytes = "<html>not audio</html>".repeat(300).toByteArray(Charsets.UTF_8)

            RecitationAudioRepository.networkCheckOverride = { true }
            val testClient = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    val req = chain.request()
                    when {
                        req.url.encodedPath.endsWith("/verified.mp3") ||
                            req.url.encodedPath.endsWith("/unverified.mp3") ->
                            Response.Builder()
                                .request(req)
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .header("Content-Type", "audio/mpeg")
                                .header("Content-Length", mp3Bytes.size.toString())
                                .body(mp3Bytes.toResponseBody("audio/mpeg".toMediaType()))
                                .build()
                        req.url.encodedPath.endsWith("/mismatch.mp3") ->
                            Response.Builder()
                                .request(req)
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .header("Content-Type", "audio/mpeg")
                                .header("Content-Length", (mp3Bytes.size + 512).toString())
                                .body(mp3Bytes.toResponseBody("audio/mpeg".toMediaType()))
                                .build()
                        else ->
                            Response.Builder()
                                .request(req)
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .header("Content-Type", "text/html")
                                .body(badTextBytes.toResponseBody("text/html".toMediaType()))
                                .build()
                    }
                })
                .build()

            // A. Verified file (manifest has matching SHA-256)
            val verifiedEntry = RecitationManifestEntry(
                qariId = "ar.alafasy",
                surahNumber = 1,
                audioUrl = "https://example.org/verified.mp3",
                sizeBytes = mp3Bytes.size.toLong(),
                sha256 = realSha
            )
            // B. Unverified file (manifest SHA-256 intentionally omitted)
            val unverifiedEntry = RecitationManifestEntry(
                qariId = "ar.alafasy",
                surahNumber = 2,
                audioUrl = "https://example.org/unverified.mp3",
                sizeBytes = mp3Bytes.size.toLong(),
                sha256 = ""
            )
            // C. Invalid Content-Type with missing SHA-256
            val badTypeEntry = RecitationManifestEntry(
                qariId = "ar.alafasy",
                surahNumber = 3,
                audioUrl = "https://example.org/not_audio.html",
                sizeBytes = 0L,
                sha256 = ""
            )
            // D. Content-Length mismatch with missing SHA-256
            val badLenEntry = RecitationManifestEntry(
                qariId = "ar.alafasy",
                surahNumber = 4,
                audioUrl = "https://example.org/mismatch.mp3",
                sizeBytes = 0L,
                sha256 = ""
            )

            writeRecitationManifestOverride(listOf(verifiedEntry, unverifiedEntry, badTypeEntry, badLenEntry))

            val resVerified = RecitationAudioRepository.downloadSurah(context, verifiedEntry, httpClient = testClient)
            assertTrue(resVerified is RecitationDownloadResult.Success)
            assertTrue((resVerified as RecitationDownloadResult.Success).isVerified)
            val verifiedState = RecitationAudioRepository.downloadStates.value[verifiedEntry.key]!!
            assertTrue(verifiedState.isOfflineReady)
            assertTrue(verifiedState.isVerified)
            assertEquals("تم التحقق من الملف", verifiedState.verificationLabelAr)

            val resUnverified = RecitationAudioRepository.downloadSurah(context, unverifiedEntry, httpClient = testClient)
            assertTrue(resUnverified is RecitationDownloadResult.Success)
            assertFalse((resUnverified as RecitationDownloadResult.Success).isVerified)
            val unverifiedState = RecitationAudioRepository.downloadStates.value[unverifiedEntry.key]!!
            assertTrue(unverifiedState.isOfflineReady)
            assertFalse(unverifiedState.isVerified)
            assertEquals("لم يتم التحقق من البصمة", unverifiedState.verificationLabelAr)
            // Playback must remain allowed offline even without manifest SHA-256
            assertNotNull(RecitationAudioRepository.getValidLocalSurahFile(context, "ar.alafasy", 2))

            // Non-audio Content-Type and Content-Length mismatch must be rejected
            assertTrue(RecitationAudioRepository.downloadSurah(context, badTypeEntry, httpClient = testClient) is RecitationDownloadResult.Failure)
            assertTrue(RecitationAudioRepository.downloadSurah(context, badLenEntry, httpClient = testClient) is RecitationDownloadResult.Failure)

            // Non-audio local file with missing SHA-256 must be rejected
            val badLocal = RecitationAudioRepository.getTargetFile(context, "ar.alafasy", 5)
            badLocal.parentFile?.mkdirs()
            badLocal.writeBytes(badTextBytes)
            assertFalse(RecitationAudioRepository.isValidLocalRecitationFile(badLocal, expectedSizeBytes = 0L, expectedSha256 = ""))
        }
    }
}

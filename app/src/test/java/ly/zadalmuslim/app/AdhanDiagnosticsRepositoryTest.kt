package ly.zadalmuslim.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import ly.zadalmuslim.app.data.DiagnosticAdhanTestState
import ly.zadalmuslim.app.data.diagnostics.AdhanDiagnosticsDatabase
import ly.zadalmuslim.app.data.diagnostics.AdhanDiagnosticsRepository
import ly.zadalmuslim.app.model.AdhanLogEntry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdhanDiagnosticsRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: AdhanDiagnosticsDatabase
    private val repos = mutableListOf<AdhanDiagnosticsRepository>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("nusuk_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, AdhanDiagnosticsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() = runBlocking {
        repos.forEach {
            it.awaitPendingWrites()
            it.closeForTesting()
        }
        repos.clear()
        db.close()
        AdhanDiagnosticsRepository.resetForTesting()
    }

    @Test
    fun migratesLegacySharedPreferencesLogsAndDiagnosticsIntoRoomOnce() = runBlocking {
        val prefs = context.getSharedPreferences("diag_migration_test_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val arr = JSONArray().apply {
            put(
                JSONObject().apply {
                    put("id", "legacy-1")
                    put("prayer_key", "FAJR")
                    put("prayer_name_ar", "الفجر")
                    put("is_test", false)
                    put("scheduled_at", 1700000000000L)
                    put("fired_at", 1700000005000L)
                    put("audio_status", "تم التشغيل")
                }
            )
        }
        prefs.edit()
            .putString(AdhanDiagnosticsRepository.KEY_ADHAN_LOGS, arr.toString())
            .putString(AdhanDiagnosticsRepository.KEY_DIAG_LAST_SCHEDULE, "جدولة اختبارية")
            .putString(AdhanDiagnosticsRepository.KEY_DIAG_LAST_FIRED, "آخر تشغيل اختباري")
            .putBoolean("diag_test_enabled", true)
            .putBoolean("diag_test_mode_enabled", true)
            .putLong("diag_test_start_time", 1700000100000L)
            .putInt("diag_test_next_prayer_index", 2)
            .putInt("diag_test_remaining_prayers", 3)
            .putLong("diag_test_interval_millis", 120_000L)
            .commit()

        val repo = AdhanDiagnosticsRepository(db.diagnosticsDao(), prefs).also { repos.add(it) }
        repo.ensureMigratedFromLegacyPrefs()
        repo.awaitPendingWrites()

        val logs = repo.getLogsFromDb()
        assertEquals(1, logs.size)
        assertEquals("legacy-1", logs.first().id)
        assertEquals("الفجر", logs.first().prayerNameAr)
        assertEquals("جدولة اختبارية", repo.getLastScheduleFromDb())
        assertEquals("آخر تشغيل اختباري", repo.getLastFiredFromDb())

        val state = repo.getTestStateFromDb()
        assertTrue(state.testEnabled)
        assertEquals(2, state.nextPrayerIndex)
        assertEquals(3, state.remainingTestPrayers)

        // Legacy keys are cleaned up and migration flag is set
        assertTrue(prefs.getBoolean(AdhanDiagnosticsRepository.KEY_MIGRATED_TO_ROOM, false))
        assertFalse(prefs.contains(AdhanDiagnosticsRepository.KEY_ADHAN_LOGS))
        assertFalse(prefs.contains(AdhanDiagnosticsRepository.KEY_DIAG_LAST_SCHEDULE))
        assertFalse(prefs.contains(AdhanDiagnosticsRepository.KEY_DIAG_LAST_FIRED))
        assertFalse(prefs.contains("diag_test_enabled"))
    }

    @Test
    fun enforcesMax200LogEntriesInRoomAndReactiveFlow() = runBlocking {
        val prefs = context.getSharedPreferences("nusuk_prefs", Context.MODE_PRIVATE)
        val repo = AdhanDiagnosticsRepository(db.diagnosticsDao(), prefs).also { repos.add(it) }
        repo.ensureMigratedFromLegacyPrefs()

        for (i in 1..225) {
            repo.recordScheduled(
                AdhanLogEntry(
                    id = "log-$i",
                    prayerKey = "DHUHR",
                    prayerNameAr = "الظهر",
                    isTest = false,
                    scheduledAtMillis = 1700000000000L + i * 1000L
                )
            )
        }
        repo.awaitPendingWrites()

        val dbLogs = repo.getLogsFromDb()
        assertEquals(AdhanDiagnosticsRepository.MAX_ADHAN_LOGS, dbLogs.size)
        assertEquals("log-225", dbLogs.first().id)
        assertEquals("log-26", dbLogs.last().id)

        val emitted = repo.observeLogs().first()
        assertEquals(AdhanDiagnosticsRepository.MAX_ADHAN_LOGS, emitted.size)
    }

    @Test
    fun savesAndClearsDiagnosticTestStateInRoom() = runBlocking {
        val prefs = context.getSharedPreferences("nusuk_prefs", Context.MODE_PRIVATE)
        val repo = AdhanDiagnosticsRepository(db.diagnosticsDao(), prefs).also { repos.add(it) }
        repo.ensureMigratedFromLegacyPrefs()

        repo.saveTestState(
            DiagnosticAdhanTestState(
                testEnabled = true,
                testStartTime = 123456L,
                nextPrayerIndex = 1,
                remainingTestPrayers = 4,
                testIntervalMillis = 120_000L,
                diagnosticModeEnabled = true
            )
        )
        repo.awaitPendingWrites()

        val loaded = repo.getTestStateFromDb()
        assertTrue(loaded.testEnabled)
        assertEquals(4, loaded.remainingTestPrayers)

        repo.clearTestState()
        repo.awaitPendingWrites()
        assertFalse(repo.getTestStateFromDb().testEnabled)
    }
}

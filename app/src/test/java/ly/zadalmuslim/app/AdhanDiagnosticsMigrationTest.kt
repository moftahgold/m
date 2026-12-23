package ly.zadalmuslim.app

import android.app.Application
import android.content.res.Configuration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import ly.zadalmuslim.app.data.diagnostics.AdhanDiagnosticStatus
import ly.zadalmuslim.app.data.diagnostics.AdhanDiagnosticsDatabase
import ly.zadalmuslim.app.data.diagnostics.AdhanDiagnosticsMigrations
import ly.zadalmuslim.app.model.AdhanLogEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdhanDiagnosticsMigrationTest {

    @Test
    fun `migration 1 to 2 preserves legacy rows with null statusCode and statusArgs`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dbName = "test_diag_migration_${System.nanoTime()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val helper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(app)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `adhan_logs` (" +
                                "`id` TEXT NOT NULL, `prayerKey` TEXT NOT NULL, `prayerNameAr` TEXT NOT NULL, " +
                                "`isTest` INTEGER NOT NULL, `scheduledAtMillis` INTEGER NOT NULL, " +
                                "`firedAtMillis` INTEGER, `audioStatus` TEXT, `error` TEXT, PRIMARY KEY(`id`))"
                        )
                        db.execSQL(
                            "CREATE INDEX IF NOT EXISTS `index_adhan_logs_firedAtMillis_scheduledAtMillis` " +
                                "ON `adhan_logs` (`firedAtMillis`, `scheduledAtMillis`)"
                        )
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `diagnostic_kv` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))"
                        )
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `diagnostic_test_state` (" +
                                "`id` INTEGER NOT NULL, `testEnabled` INTEGER NOT NULL, `testStartTime` INTEGER NOT NULL, " +
                                "`nextPrayerIndex` INTEGER NOT NULL, `remainingTestPrayers` INTEGER NOT NULL, " +
                                "`testIntervalMillis` INTEGER NOT NULL, `diagnosticModeEnabled` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                        )
                        db.execSQL(
                            "INSERT INTO `adhan_logs` VALUES ('legacy-1','FAJR','الفجر',1,1000,2000,'نص قديم محفوظ كما هو',NULL)"
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        try {
            val db = helper.writableDatabase
            AdhanDiagnosticsMigrations.MIGRATION_1_2.migrate(db)
            db.query("SELECT id, audioStatus, statusCode, statusArgs FROM adhan_logs WHERE id='legacy-1'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("legacy-1", c.getString(0))
                assertEquals("نص قديم محفوظ كما هو", c.getString(1))
                assertTrue(c.isNull(2))
                assertTrue(c.isNull(3))
            }
        } finally {
            helper.close()
            app.deleteDatabase(dbName)
        }

        val v2Schema = File("schemas/${AdhanDiagnosticsDatabase::class.java.name}/2.json")
        assertTrue("Expected exported schema v2 at ${v2Schema.path}", v2Schema.exists())
        val v2Text = v2Schema.readText(Charsets.UTF_8)
        assertTrue(v2Text.contains("\"columnName\": \"statusCode\""))
        assertTrue(v2Text.contains("\"columnName\": \"statusArgs\""))
    }

    @Test
    fun `diagnostic status formats legacy text verbatim and translates coded rows by locale`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val arCtx = app.createConfigurationContext(Configuration(app.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("ar"))
        })
        val enCtx = app.createConfigurationContext(Configuration(app.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("en"))
        })

        val legacyEntry = AdhanLogEntry(
            id = "legacy",
            prayerKey = "FAJR",
            prayerNameAr = "الفجر",
            isTest = false,
            scheduledAtMillis = 1000L,
            audioStatus = "حالة قديمة مخصصة",
            statusCode = null
        )
        assertEquals("حالة قديمة مخصصة", AdhanDiagnosticStatus.formatForDisplay(arCtx, legacyEntry))
        assertEquals("حالة قديمة مخصصة", AdhanDiagnosticStatus.formatForDisplay(enCtx, legacyEntry))

        val codedEntry = AdhanLogEntry(
            id = "coded",
            prayerKey = "ASR",
            prayerNameAr = "العصر",
            isTest = true,
            scheduledAtMillis = 2000L,
            audioStatus = "في انتظار التنفيذ (كل دقيقتين)",
            statusCode = AdhanDiagnosticStatus.WAITING_2M.code
        )
        assertEquals(
            arCtx.getString(R.string.scheduler_waiting_2m),
            AdhanDiagnosticStatus.formatForDisplay(arCtx, codedEntry)
        )
        assertEquals(
            enCtx.getString(R.string.scheduler_waiting_2m),
            AdhanDiagnosticStatus.formatForDisplay(enCtx, codedEntry)
        )
        assertNull(AdhanDiagnosticStatus.fromCode("UNKNOWN_CODE"))
    }

    @Test
    fun `migration 2 to 3 creates boot_receipts table and preserves adhan_logs`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dbName = "test_diag_migration_2_3_${System.nanoTime()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val helper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(app)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `adhan_logs` (" +
                                "`id` TEXT NOT NULL, `prayerKey` TEXT NOT NULL, `prayerNameAr` TEXT NOT NULL, " +
                                "`isTest` INTEGER NOT NULL, `scheduledAtMillis` INTEGER NOT NULL, " +
                                "`firedAtMillis` INTEGER, `audioStatus` TEXT, `error` TEXT, " +
                                "`statusCode` TEXT DEFAULT NULL, `statusArgs` TEXT DEFAULT NULL, PRIMARY KEY(`id`))"
                        )
                        db.execSQL(
                            "CREATE INDEX IF NOT EXISTS `index_adhan_logs_firedAtMillis_scheduledAtMillis` " +
                                "ON `adhan_logs` (`firedAtMillis`, `scheduledAtMillis`)"
                        )
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `diagnostic_kv` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))"
                        )
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `diagnostic_test_state` (" +
                                "`id` INTEGER NOT NULL, `testEnabled` INTEGER NOT NULL, `testStartTime` INTEGER NOT NULL, " +
                                "`nextPrayerIndex` INTEGER NOT NULL, `remainingTestPrayers` INTEGER NOT NULL, " +
                                "`testIntervalMillis` INTEGER NOT NULL, `diagnosticModeEnabled` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                        )
                        db.execSQL(
                            "INSERT INTO `adhan_logs` VALUES ('v2-row','DHUHR','الظهر',0,5000,5001,'تم التشغيل','ERR',NULL,NULL)"
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        try {
            val db = helper.writableDatabase
            AdhanDiagnosticsMigrations.MIGRATION_2_3.migrate(db)
            db.query("SELECT id, prayerKey, error FROM adhan_logs WHERE id='v2-row'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("v2-row", c.getString(0))
                assertEquals("DHUHR", c.getString(1))
                assertEquals("ERR", c.getString(2))
            }
            db.execSQL(
                "INSERT INTO `boot_receipts` (`id`,`lastBootTimestampMillis`,`rescheduleSucceeded`,`scheduledAlarmCount`,`lastBootAction`) " +
                    "VALUES (1, 123456, 1, 35, 'android.intent.action.BOOT_COMPLETED')"
            )
            db.query("SELECT id, lastBootTimestampMillis, rescheduleSucceeded, scheduledAlarmCount, lastBootAction FROM boot_receipts").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1, c.getInt(0))
                assertEquals(123456L, c.getLong(1))
                assertEquals(1, c.getInt(2))
                assertEquals(35, c.getInt(3))
                assertEquals("android.intent.action.BOOT_COMPLETED", c.getString(4))
            }
        } finally {
            helper.close()
            app.deleteDatabase(dbName)
        }

        val v3Schema = File("schemas/${AdhanDiagnosticsDatabase::class.java.name}/3.json")
        assertTrue("Expected exported schema v3 at ${v3Schema.path}", v3Schema.exists())
        val v3Text = v3Schema.readText(Charsets.UTF_8)
        assertTrue(v3Text.contains("\"tableName\": \"boot_receipts\""))
        assertTrue(v3Text.contains("\"columnName\": \"rescheduleSucceeded\""))
        assertTrue(v3Text.contains("\"columnName\": \"scheduledAlarmCount\""))
    }
}


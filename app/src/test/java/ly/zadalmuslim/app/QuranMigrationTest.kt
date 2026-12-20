package ly.zadalmuslim.app

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import ly.zadalmuslim.app.data.quran.BookmarkEntity
import ly.zadalmuslim.app.data.quran.QuranDatabase
import ly.zadalmuslim.app.data.quran.QuranMigrations
import ly.zadalmuslim.app.data.quran.ReadingProgressEntity
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QuranMigrationTest {

    private fun schemaFile(): File =
        File("schemas/ly.zadalmuslim.app.data.quran.QuranDatabase/1.json")

    @Test
    fun exportedSchemaVersion1ExistsAndHasCoreTables() {
        val file = schemaFile()
        assertTrue("Expected exported schema 1.json at ${file.path}", file.exists())
        val content = file.readText(Charsets.UTF_8)
        assertTrue(content.contains("\"tableName\": \"surahs\""))
        assertTrue(content.contains("\"tableName\": \"ayahs\""))
        assertTrue(content.contains("\"tableName\": \"bookmarks\""))
        assertTrue(content.contains("\"tableName\": \"reading_progress\""))
    }

    @Test
    fun migration1To2PreservesBookmarksAndReadingProgress() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test_quran.db"
        context.deleteDatabase(dbName)

        // Create real v1 SQLite database directly from the exported Room schema JSON (1.json)
        val schemaJson = JSONObject(schemaFile().readText(Charsets.UTF_8))
        val dbObj = schemaJson.getJSONObject("database")
        val entities = dbObj.getJSONArray("entities")
        val identityHash = dbObj.getString("identityHash")

        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    for (i in 0 until entities.length()) {
                        val entity = entities.getJSONObject(i)
                        val tableName = entity.getString("tableName")
                        val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", tableName)
                        db.execSQL(createSql)
                        val indices = entity.optJSONArray("indices")
                        if (indices != null) {
                            for (j in 0 until indices.length()) {
                                val idxSql = indices.getJSONObject(j)
                                    .getString("createSql")
                                    .replace("\${TABLE_NAME}", tableName)
                                db.execSQL(idxSql)
                            }
                        }
                    }
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)"
                    )
                    db.execSQL(
                        "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '$identityHash')"
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val rawDb = helper.writableDatabase
        rawDb.execSQL(
            "INSERT INTO bookmarks (id, surahNumber, surahNameAr, ayahNumber, page, note, createdAtMillis) " +
                "VALUES (1, 1, 'الفاتحة', 1, 1, 'سورة الفاتحة', 1700000000000)"
        )
        rawDb.execSQL(
            "INSERT INTO reading_progress (id, surahNumber, ayahNumber, page, scrollIndex, scrollOffset, updatedAtMillis) " +
                "VALUES (1, 18, 1, 293, 0, 0, 1700000001000)"
        )

        // Apply MIGRATION_1_2 directly against the real v1 schema
        QuranMigrations.MIGRATION_1_2.migrate(rawDb)

        rawDb.query("SELECT note, page, surahNameAr FROM bookmarks WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("سورة الفاتحة", c.getString(0))
            assertEquals(1, c.getInt(1))
            assertEquals("الفاتحة", c.getString(2))
        }
        rawDb.query("SELECT page, surahNumber FROM reading_progress WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(293, c.getInt(0))
            assertEquals(18, c.getInt(1))
        }
        helper.close()

        // Reopen with Room using QuranMigrations.ALL and confirm identity hash + user data integrity
        val roomDb = Room.databaseBuilder(context, QuranDatabase::class.java, dbName)
            .addMigrations(*QuranMigrations.ALL)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                val progress: ReadingProgressEntity? = roomDb.quranDao().getReadingProgressOnce()
                assertNotNull(progress)
                assertEquals(293, progress?.page)
                assertEquals(18, progress?.surahNumber)
                val bookmarks: List<BookmarkEntity> = roomDb.quranDao().getAllBookmarksOnce()
                assertEquals(1, bookmarks.size)
                assertEquals("سورة الفاتحة", bookmarks.first().note)
            }
        } finally {
            roomDb.close()
            context.deleteDatabase(dbName)
        }
    }
}

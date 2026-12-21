package ly.zadalmuslim.app

import ly.zadalmuslim.app.data.quran.QuranMigrations
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Schema and migration checks for `QuranDatabase`.
 *
 * `QuranDatabase` is currently at version 1 with no active migrations (`QuranMigrations.ALL` is empty),
 * so a fake in-place v1 -> v1 migration test is intentionally omitted.
 *
 * When bumping `QuranDatabase` to version 2 (and exporting `schemas/.../2.json`), add a real
 * upgrade test using `MigrationTestHelper` from `androidx.room:room-testing`:
 * ```kotlin
 * val helper = MigrationTestHelper(
 *     InstrumentationRegistry.getInstrumentation(),
 *     QuranDatabase::class.java
 * )
 * helper.createDatabase(dbName, 1).apply {
 *     execSQL("INSERT INTO bookmarks (...) VALUES (...)")
 *     close()
 * }
 * helper.runMigrationsAndValidate(dbName, 2, true, QuranMigrations.MIGRATION_1_2)
 * ```
 * Note: Under Robolectric unit tests with AGP 9, `test.assets.srcDir("$projectDir/schemas")` may need
 * to be loaded from `File("schemas/...")` or run as an instrumented test (`androidTest`) with
 * `MigrationTestHelper`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QuranMigrationTest {

    private fun schemaFile(version: Int = 1): File =
        File("schemas/ly.zadalmuslim.app.data.quran.QuranDatabase/$version.json")

    @Test
    fun exportedSchemaVersion1ExistsAndHasCoreTables() {
        val file = schemaFile(1)
        assertTrue("Expected exported schema 1.json at ${file.path}", file.exists())
        val content = file.readText(Charsets.UTF_8)
        val root = JSONObject(content)
        val dbObj = root.getJSONObject("database")
        assertEquals(1, dbObj.getInt("version"))
        assertTrue(content.contains("\"tableName\": \"surahs\""))
        assertTrue(content.contains("\"tableName\": \"ayahs\""))
        assertTrue(content.contains("\"tableName\": \"bookmarks\""))
        assertTrue(content.contains("\"tableName\": \"reading_progress\""))
    }

    @Test
    fun noPlaceholderMigrationsRegisteredAtVersion1() {
        assertTrue(
            "QuranMigrations.ALL must remain empty while QuranDatabase is at version 1 " +
                "to prevent silent no-op migrations during a future version bump.",
            QuranMigrations.ALL.isEmpty()
        )
    }
}

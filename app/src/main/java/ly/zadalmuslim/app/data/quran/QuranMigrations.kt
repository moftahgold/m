package ly.zadalmuslim.app.data.quran

import androidx.room.migration.Migration

/**
 * Explicit Room migrations for [QuranDatabase].
 *
 * Never enable `fallbackToDestructiveMigration()` because this database stores
 * user-authored bookmarks and reading progress alongside offline Quran text.
 */
object QuranMigrations {
    /*
     * Reserved template for future v1 -> v2 migration.
     *
     * Schema v1 is exported to `app/schemas/ly.zadalmuslim.app.data.quran.QuranDatabase/1.json`.
     * When bumping [QuranDatabase] to version 2:
     * 1. Uncomment this migration and add the exact SQL DDL statements.
     * 2. Register it in [ALL].
     * 3. Export `2.json` via KSP and add a real v1 -> v2 test in `QuranMigrationTest`.
     *
     * val MIGRATION_1_2: Migration = object : Migration(1, 2) {
     *     override fun migrate(db: SupportSQLiteDatabase) {
     *         db.execSQL("ALTER TABLE bookmarks ADD COLUMN tag TEXT NOT NULL DEFAULT ''")
     *     }
     * }
     */

    /**
     * Active migrations registered with [QuranDatabase].
     * Empty while [QuranDatabase] remains at version 1.
     */
    val ALL: Array<Migration> = emptyArray()
}

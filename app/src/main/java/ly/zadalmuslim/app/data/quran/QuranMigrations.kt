package ly.zadalmuslim.app.data.quran

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Explicit Room migrations for [QuranDatabase].
 *
 * Never enable `fallbackToDestructiveMigration()` because this database stores
 * user-authored bookmarks and reading progress alongside offline Quran text.
 */
object QuranMigrations {
    /**
     * Reserved baseline migration template (v1 -> v2).
     *
     * Schema v1 is exported to `app/schemas/ly.zadalmuslim.app.data.quran.QuranDatabase/1.json`.
     * When bumping [QuranDatabase] to version 2, add the exact SQL DDL statements here
     * and verify them in `QuranMigrationTest`.
     */
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // Intentional no-op placeholder for future additive v2 schema changes.
            // Example:
            // db.execSQL("ALTER TABLE bookmarks ADD COLUMN tag TEXT NOT NULL DEFAULT ''")
        }
    }

    /**
     * Active migrations registered with [QuranDatabase].
     */
    val ALL: Array<Migration> = arrayOf(
        MIGRATION_1_2
    )
}

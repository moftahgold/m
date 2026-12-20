package ly.zadalmuslim.app.data.quran

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        SurahEntity::class,
        AyahEntity::class,
        BookmarkEntity::class,
        ReadingProgressEntity::class,
        TranslationSourceEntity::class,
        TranslationAyahEntity::class,
        TafsirSourceEntity::class,
        TafsirAyahEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class QuranDatabase : RoomDatabase() {
    abstract fun quranDao(): QuranDao

    companion object {
        const val DATABASE_NAME = "zad_quran.db"

        @Volatile
        private var instance: QuranDatabase? = null

        @Volatile
        internal var testOverride: QuranDatabase? = null

        fun getInstance(context: Context): QuranDatabase {
            testOverride?.let { return it }
            return instance ?: synchronized(this) {
                testOverride?.let { return it }
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    QuranDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(*QuranMigrations.ALL)
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .build()
                    .also { instance = it }
            }
        }

        fun getDatabaseSizeBytes(context: Context): Long {
            val dbFile = context.applicationContext.getDatabasePath(DATABASE_NAME)
            val walFile = context.applicationContext.getDatabasePath("$DATABASE_NAME-wal")
            val shmFile = context.applicationContext.getDatabasePath("$DATABASE_NAME-shm")
            return listOf(dbFile, walFile, shmFile).sumOf { if (it.exists()) it.length() else 0L }
        }

        internal fun resetForTests() {
            testOverride = null
            instance?.close()
            instance = null
        }
    }
}

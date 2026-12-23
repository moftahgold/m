package ly.zadalmuslim.app.data.diagnostics

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object AdhanDiagnosticsMigrations {
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `adhan_logs` ADD COLUMN `statusCode` TEXT DEFAULT NULL")
            db.execSQL("ALTER TABLE `adhan_logs` ADD COLUMN `statusArgs` TEXT DEFAULT NULL")
        }
    }

    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `boot_receipts` (" +
                    "`id` INTEGER NOT NULL, " +
                    "`lastBootTimestampMillis` INTEGER NOT NULL, " +
                    "`rescheduleSucceeded` INTEGER NOT NULL, " +
                    "`scheduledAlarmCount` INTEGER NOT NULL, " +
                    "`lastBootAction` TEXT NOT NULL, " +
                    "PRIMARY KEY(`id`))"
            )
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
}

@Database(
    entities = [
        AdhanLogEntity::class,
        DiagnosticKvEntity::class,
        DiagnosticTestStateEntity::class,
        BootReceiptEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class AdhanDiagnosticsDatabase : RoomDatabase() {
    abstract fun diagnosticsDao(): AdhanDiagnosticsDao

    companion object {
        const val DB_NAME = "zad_adhan_diagnostics.db"

        @Volatile
        private var instance: AdhanDiagnosticsDatabase? = null
        @Volatile
        private var instanceContext: java.lang.ref.WeakReference<Context>? = null

        fun getInstance(context: Context): AdhanDiagnosticsDatabase {
            val appCtx = context.applicationContext
            val existing = instance
            if (existing != null && instanceContext?.get() === appCtx && existing.isOpen) {
                return existing
            }
            return synchronized(this) {
                val rechecked = instance
                if (rechecked != null && instanceContext?.get() === appCtx && rechecked.isOpen) {
                    rechecked
                } else {
                    Room.databaseBuilder(
                        appCtx,
                        AdhanDiagnosticsDatabase::class.java,
                        DB_NAME
                    )
                        .addMigrations(*AdhanDiagnosticsMigrations.ALL)
                        .build()
                        .also {
                            instance = it
                            instanceContext = java.lang.ref.WeakReference(appCtx)
                        }
                }
            }
        }
    }
}

package ly.zadalmuslim.app.data.diagnostics

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

object AdhanDiagnosticsMigrations {
    val ALL: Array<Migration> = emptyArray()
}

@Database(
    entities = [
        AdhanLogEntity::class,
        DiagnosticKvEntity::class,
        DiagnosticTestStateEntity::class
    ],
    version = 1,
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

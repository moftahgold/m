package ly.zadalmuslim.app.data.diagnostics

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AdhanDiagnosticsDao {
    @Query(
        """
        SELECT * FROM adhan_logs
        ORDER BY COALESCE(firedAtMillis, 0) DESC, scheduledAtMillis DESC
        LIMIT :limit
        """
    )
    fun observeLogs(limit: Int): Flow<List<AdhanLogEntity>>

    @Query(
        """
        SELECT * FROM adhan_logs
        ORDER BY COALESCE(firedAtMillis, 0) DESC, scheduledAtMillis DESC
        LIMIT :limit
        """
    )
    suspend fun getLogsOnce(limit: Int): List<AdhanLogEntity>

    @Query("SELECT * FROM adhan_logs WHERE id = :id LIMIT 1")
    suspend fun getLogById(id: String): AdhanLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLog(entity: AdhanLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLogs(entities: List<AdhanLogEntity>)

    @Query(
        """
        DELETE FROM adhan_logs
        WHERE id NOT IN (
            SELECT id FROM adhan_logs
            ORDER BY COALESCE(firedAtMillis, 0) DESC, scheduledAtMillis DESC
            LIMIT :maxKeep
        )
        """
    )
    suspend fun pruneLogs(maxKeep: Int)

    @Query("DELETE FROM adhan_logs")
    suspend fun clearLogs()

    @Query("SELECT value FROM diagnostic_kv WHERE key = :key LIMIT 1")
    fun observeKv(key: String): Flow<String?>

    @Query("SELECT value FROM diagnostic_kv WHERE key = :key LIMIT 1")
    suspend fun getKv(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertKv(entity: DiagnosticKvEntity)

    @Query("SELECT * FROM diagnostic_test_state WHERE id = 1 LIMIT 1")
    fun observeTestState(): Flow<DiagnosticTestStateEntity?>

    @Query("SELECT * FROM diagnostic_test_state WHERE id = 1 LIMIT 1")
    suspend fun getTestState(): DiagnosticTestStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTestState(entity: DiagnosticTestStateEntity)

    @Query("DELETE FROM diagnostic_test_state")
    suspend fun clearTestState()

    @Query("SELECT * FROM boot_receipts WHERE id = 1 LIMIT 1")
    fun observeBootReceipt(): Flow<BootReceiptEntity?>

    @Query("SELECT * FROM boot_receipts WHERE id = 1 LIMIT 1")
    suspend fun getBootReceipt(): BootReceiptEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBootReceipt(entity: BootReceiptEntity)
}

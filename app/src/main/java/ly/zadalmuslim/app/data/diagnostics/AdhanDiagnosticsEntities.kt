package ly.zadalmuslim.app.data.diagnostics

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import ly.zadalmuslim.app.data.DiagnosticAdhanTestState
import ly.zadalmuslim.app.model.AdhanLogEntry

@Entity(
    tableName = "adhan_logs",
    indices = [
        Index(value = ["firedAtMillis", "scheduledAtMillis"])
    ]
)
data class AdhanLogEntity(
    @PrimaryKey val id: String,
    val prayerKey: String,
    val prayerNameAr: String,
    val isTest: Boolean,
    val scheduledAtMillis: Long,
    val firedAtMillis: Long? = null,
    val audioStatus: String? = null,
    val error: String? = null,
    val statusCode: String? = null,
    val statusArgs: String? = null
) {
    fun toDomain(): AdhanLogEntry = AdhanLogEntry(
        id = id,
        prayerKey = prayerKey,
        prayerNameAr = prayerNameAr,
        isTest = isTest,
        scheduledAtMillis = scheduledAtMillis,
        firedAtMillis = firedAtMillis,
        audioStatus = audioStatus,
        error = error,
        statusCode = statusCode,
        statusArgs = statusArgs
    )

    companion object {
        fun fromDomain(entry: AdhanLogEntry): AdhanLogEntity = AdhanLogEntity(
            id = entry.id,
            prayerKey = entry.prayerKey,
            prayerNameAr = entry.prayerNameAr,
            isTest = entry.isTest,
            scheduledAtMillis = entry.scheduledAtMillis,
            firedAtMillis = entry.firedAtMillis,
            audioStatus = entry.audioStatus,
            error = entry.error,
            statusCode = entry.statusCode,
            statusArgs = entry.statusArgs
        )
    }
}

@Entity(tableName = "diagnostic_kv")
data class DiagnosticKvEntity(
    @PrimaryKey val key: String,
    val value: String
)

@Entity(tableName = "diagnostic_test_state")
data class DiagnosticTestStateEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val testEnabled: Boolean = false,
    val testStartTime: Long = 0L,
    val nextPrayerIndex: Int = 0,
    val remainingTestPrayers: Int = 0,
    val testIntervalMillis: Long = 2L * 60_000L,
    val diagnosticModeEnabled: Boolean = false
) {
    fun toDomain(): DiagnosticAdhanTestState = DiagnosticAdhanTestState(
        testEnabled = testEnabled,
        testStartTime = testStartTime,
        nextPrayerIndex = nextPrayerIndex,
        remainingTestPrayers = remainingTestPrayers,
        testIntervalMillis = testIntervalMillis,
        diagnosticModeEnabled = diagnosticModeEnabled
    )

    companion object {
        const val SINGLETON_ID = 1

        fun fromDomain(state: DiagnosticAdhanTestState): DiagnosticTestStateEntity =
            DiagnosticTestStateEntity(
                id = SINGLETON_ID,
                testEnabled = state.testEnabled,
                testStartTime = state.testStartTime,
                nextPrayerIndex = state.nextPrayerIndex.coerceAtLeast(0),
                remainingTestPrayers = state.remainingTestPrayers.coerceAtLeast(0),
                testIntervalMillis = state.testIntervalMillis.coerceAtLeast(0L),
                diagnosticModeEnabled = state.diagnosticModeEnabled
            )
    }
}

@Entity(tableName = "boot_receipts")
data class BootReceiptEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val lastBootTimestampMillis: Long = 0L,
    val rescheduleSucceeded: Boolean = false,
    val scheduledAlarmCount: Int = 0,
    val lastBootAction: String = ""
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

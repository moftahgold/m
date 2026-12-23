package ly.zadalmuslim.app.data.diagnostics

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ly.zadalmuslim.app.data.DiagnosticAdhanTestState
import ly.zadalmuslim.app.model.AdhanLogEntry
import org.json.JSONArray
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/**
 * Repository managing adhan execution logs (capped at [MAX_ADHAN_LOGS] = 200) and
 * diagnostic state in a dedicated Room database ([AdhanDiagnosticsDatabase]).
 *
 * On first use, automatically migrates any legacy JSON logs and diagnostic keys from
 * `nusuk_prefs` (`SharedPreferences`) into Room once and removes the legacy entries.
 */
class AdhanDiagnosticsRepository internal constructor(
    private val dao: AdhanDiagnosticsDao,
    private val legacyPrefs: SharedPreferences
) {
    private val writeDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ZadDiagnosticsDbWriter").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val writeScope = CoroutineScope(SupervisorJob() + writeDispatcher)
    private val writeQueue = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val migrationMutex = Mutex()
    private val lock = Any()

    @Volatile
    private var migrated: Boolean = legacyPrefs.getBoolean(KEY_MIGRATED_TO_ROOM, false)

    private val cachedLogs = AtomicReference<List<AdhanLogEntry>>(readLegacyLogsIfUnmigrated())
    private val cachedLastSchedule = AtomicReference<String>(
        if (!migrated) legacyPrefs.getString(KEY_DIAG_LAST_SCHEDULE, "").orEmpty() else ""
    )
    private val cachedLastFired = AtomicReference<String>(
        if (!migrated) legacyPrefs.getString(KEY_DIAG_LAST_FIRED, "").orEmpty() else ""
    )
    private val cachedTestState = AtomicReference<DiagnosticAdhanTestState>(
        if (!migrated) readLegacyTestState() else DiagnosticAdhanTestState()
    )
    private val cachedBootReceipt = AtomicReference<BootReceiptEntity?>(null)

    init {
        writeScope.launch {
            for (op in writeQueue) {
                runCatching { op() }
            }
        }
        enqueueWrite {
            ensureMigratedFromLegacyPrefs()
            refreshCachesFromDb()
        }
    }

    private fun enqueueWrite(block: suspend () -> Unit) {
        writeQueue.trySend(block)
    }

    fun observeLogs(): Flow<List<AdhanLogEntry>> =
        dao.observeLogs(MAX_ADHAN_LOGS)
            .map { entities ->
                val domain = entities.map { it.toDomain() }
                cachedLogs.set(domain)
                domain
            }

    fun observeLastScheduleInfo(): Flow<String> =
        dao.observeKv(KEY_DIAG_LAST_SCHEDULE)
            .map { value ->
                val safe = value.orEmpty()
                cachedLastSchedule.set(safe)
                safe
            }
            .distinctUntilChanged()

    fun observeLastFiredInfo(): Flow<String> =
        dao.observeKv(KEY_DIAG_LAST_FIRED)
            .map { value ->
                val safe = value.orEmpty()
                cachedLastFired.set(safe)
                safe
            }
            .distinctUntilChanged()

    fun observeTestState(): Flow<DiagnosticAdhanTestState> =
        dao.observeTestState()
            .map { entity ->
                val state = entity?.toDomain() ?: DiagnosticAdhanTestState()
                cachedTestState.set(state)
                state
            }

    /**
     * Reactive Room-backed stream emitting the changed diagnostic key whenever logs,
     * last scheduled alarm summary, or last fired alarm summary updates.
     */
    fun observeDiagnosticChanges(): Flow<String> = merge(
        dao.observeLogs(MAX_ADHAN_LOGS).map { KEY_ADHAN_LOGS },
        dao.observeKv(KEY_DIAG_LAST_SCHEDULE).map { KEY_DIAG_LAST_SCHEDULE },
        dao.observeKv(KEY_DIAG_LAST_FIRED).map { KEY_DIAG_LAST_FIRED }
    )

    suspend fun ensureMigratedFromLegacyPrefs() = migrationMutex.withLock {
        if (legacyPrefs.getBoolean(KEY_MIGRATED_TO_ROOM, false)) {
            migrated = true
            return@withLock
        }
        val legacyLogs = parseLegacyLogs(legacyPrefs.getString(KEY_ADHAN_LOGS, null))
            .sortedWith(
                compareByDescending<AdhanLogEntry> { it.firedAtMillis ?: 0L }
                    .thenByDescending { it.scheduledAtMillis }
            )
            .take(MAX_ADHAN_LOGS)
        if (legacyLogs.isNotEmpty()) {
            dao.upsertLogs(legacyLogs.map { AdhanLogEntity.fromDomain(it) })
            dao.pruneLogs(MAX_ADHAN_LOGS)
        }
        val legacySchedule = legacyPrefs.getString(KEY_DIAG_LAST_SCHEDULE, "").orEmpty()
        if (legacySchedule.isNotBlank()) {
            dao.upsertKv(DiagnosticKvEntity(KEY_DIAG_LAST_SCHEDULE, legacySchedule))
        }
        val legacyFired = legacyPrefs.getString(KEY_DIAG_LAST_FIRED, "").orEmpty()
        if (legacyFired.isNotBlank()) {
            dao.upsertKv(DiagnosticKvEntity(KEY_DIAG_LAST_FIRED, legacyFired))
        }
        if (hasLegacyTestStateKeys()) {
            dao.upsertTestState(DiagnosticTestStateEntity.fromDomain(readLegacyTestState()))
        }

        legacyPrefs.edit()
            .putBoolean(KEY_MIGRATED_TO_ROOM, true)
            .remove(KEY_ADHAN_LOGS)
            .remove(KEY_DIAG_LAST_SCHEDULE)
            .remove(KEY_DIAG_LAST_FIRED)
            .remove(KEY_TEST_ENABLED)
            .remove(KEY_TEST_MODE_ENABLED)
            .remove(KEY_TEST_START_TIME)
            .remove(KEY_TEST_NEXT_INDEX)
            .remove(KEY_TEST_REMAINING)
            .remove(KEY_TEST_INTERVAL)
            .commit()
        migrated = true
    }

    private suspend fun refreshCachesFromDb() {
        val dbLogs = dao.getLogsOnce(MAX_ADHAN_LOGS).map { it.toDomain() }
        val dbSchedule = dao.getKv(KEY_DIAG_LAST_SCHEDULE)
        val dbFired = dao.getKv(KEY_DIAG_LAST_FIRED)
        val dbTestState = dao.getTestState()?.toDomain()
        val dbBootReceipt = dao.getBootReceipt()
        synchronized(lock) {
            if (dbLogs.isNotEmpty() || cachedLogs.get().isEmpty()) {
                cachedLogs.set(dbLogs)
            }
            dbSchedule?.let { cachedLastSchedule.set(it) }
            dbFired?.let { cachedLastFired.set(it) }
            dbTestState?.let { cachedTestState.set(it) }
            if (dbBootReceipt != null) {
                cachedBootReceipt.set(dbBootReceipt)
            }
        }
    }

    suspend fun awaitPendingWrites() {
        val marker = CompletableDeferred<Unit>()
        enqueueWrite {
            ensureMigratedFromLegacyPrefs()
            marker.complete(Unit)
        }
        marker.await()
    }

    internal fun closeForTesting() {
        writeQueue.close()
        writeDispatcher.close()
    }

    fun getLastScheduleInfoSnapshot(): String = cachedLastSchedule.get()

    fun getLastFiredInfoSnapshot(): String = cachedLastFired.get()

    fun getLogsSnapshot(): List<AdhanLogEntry> = cachedLogs.get()

    fun getTestStateSnapshot(): DiagnosticAdhanTestState = cachedTestState.get()

    fun saveLastScheduleInfo(summary: String) {
        cachedLastSchedule.set(summary)
        enqueueWrite {
            ensureMigratedFromLegacyPrefs()
            dao.upsertKv(DiagnosticKvEntity(KEY_DIAG_LAST_SCHEDULE, summary))
        }
    }

    fun saveLastFiredInfo(summary: String) {
        cachedLastFired.set(summary)
        enqueueWrite {
            ensureMigratedFromLegacyPrefs()
            dao.upsertKv(DiagnosticKvEntity(KEY_DIAG_LAST_FIRED, summary))
        }
    }

    fun recordScheduled(entry: AdhanLogEntry) {
        val inferred = if (entry.statusCode == null) AdhanDiagnosticStatus.inferFromText(entry.audioStatus) else null
        val enriched = if (inferred != null) {
            entry.copy(statusCode = inferred.first, statusArgs = inferred.second)
        } else {
            entry
        }
        val updated = synchronized(lock) {
            val current = cachedLogs.get().toMutableList()
            val idx = current.indexOfFirst { it.id == enriched.id }
            val merged = if (idx >= 0) {
                val existing = current[idx]
                existing.copy(
                    scheduledAtMillis = enriched.scheduledAtMillis,
                    audioStatus = existing.audioStatus ?: enriched.audioStatus,
                    statusCode = existing.statusCode ?: enriched.statusCode,
                    statusArgs = existing.statusArgs ?: enriched.statusArgs
                ).also { current[idx] = it }
            } else {
                enriched.also { current.add(0, it) }
            }
            cachedLogs.set(trimLogs(current))
            merged
        }
        enqueueWrite {
            ensureMigratedFromLegacyPrefs()
            dao.upsertLog(AdhanLogEntity.fromDomain(updated))
            dao.pruneLogs(MAX_ADHAN_LOGS)
        }
    }

    fun recordFired(
        id: String,
        prayerKey: String,
        prayerNameAr: String,
        isTest: Boolean,
        scheduledAtMillis: Long,
        firedAtMillis: Long,
        error: String? = null
    ) {
        val updated = synchronized(lock) {
            val current = cachedLogs.get().toMutableList()
            val idx = current.indexOfFirst { it.id == id }
            val merged = if (idx >= 0) {
                val existing = current[idx]
                existing.copy(
                    firedAtMillis = firedAtMillis,
                    error = error ?: existing.error
                ).also { current[idx] = it }
            } else {
                AdhanLogEntry(
                    id = id,
                    prayerKey = prayerKey,
                    prayerNameAr = prayerNameAr,
                    isTest = isTest,
                    scheduledAtMillis = scheduledAtMillis,
                    firedAtMillis = firedAtMillis,
                    error = error
                ).also { current.add(0, it) }
            }
            cachedLogs.set(trimLogs(current))
            merged
        }
        enqueueWrite {
            ensureMigratedFromLegacyPrefs()
            dao.upsertLog(AdhanLogEntity.fromDomain(updated))
            dao.pruneLogs(MAX_ADHAN_LOGS)
        }
    }

    fun recordAudioOutcome(
        id: String,
        prayerKey: String,
        prayerNameAr: String,
        isTest: Boolean,
        scheduledAtMillis: Long,
        audioStatus: String?,
        error: String?,
        statusCode: String? = null,
        statusArgs: String? = null
    ) {
        val inferred = if (statusCode == null) AdhanDiagnosticStatus.inferFromText(audioStatus) else null
        val resolvedCode = statusCode ?: inferred?.first
        val resolvedArgs = statusArgs ?: inferred?.second
        val updated = synchronized(lock) {
            val current = cachedLogs.get().toMutableList()
            val idx = current.indexOfFirst { it.id == id }
            val merged = if (idx >= 0) {
                val existing = current[idx]
                existing.copy(
                    audioStatus = audioStatus ?: existing.audioStatus,
                    error = error ?: existing.error,
                    statusCode = resolvedCode ?: existing.statusCode,
                    statusArgs = resolvedArgs ?: existing.statusArgs
                ).also { current[idx] = it }
            } else {
                AdhanLogEntry(
                    id = id,
                    prayerKey = prayerKey,
                    prayerNameAr = prayerNameAr,
                    isTest = isTest,
                    scheduledAtMillis = scheduledAtMillis,
                    firedAtMillis = System.currentTimeMillis(),
                    audioStatus = audioStatus,
                    error = error,
                    statusCode = resolvedCode,
                    statusArgs = resolvedArgs
                ).also { current.add(0, it) }
            }
            cachedLogs.set(trimLogs(current))
            merged
        }
        enqueueWrite {
            ensureMigratedFromLegacyPrefs()
            dao.upsertLog(AdhanLogEntity.fromDomain(updated))
            dao.pruneLogs(MAX_ADHAN_LOGS)
        }
    }

    fun clearLogs() {
        synchronized(lock) {
            cachedLogs.set(emptyList())
        }
        enqueueWrite {
            ensureMigratedFromLegacyPrefs()
            dao.clearLogs()
        }
    }

    fun saveTestState(state: DiagnosticAdhanTestState) {
        cachedTestState.set(state)
        enqueueWrite {
            ensureMigratedFromLegacyPrefs()
            dao.upsertTestState(DiagnosticTestStateEntity.fromDomain(state))
        }
    }

    fun clearTestState() {
        cachedTestState.set(DiagnosticAdhanTestState())
        enqueueWrite {
            ensureMigratedFromLegacyPrefs()
            dao.clearTestState()
        }
    }

    suspend fun getLogsFromDb(): List<AdhanLogEntry> {
        ensureMigratedFromLegacyPrefs()
        return dao.getLogsOnce(MAX_ADHAN_LOGS).map { it.toDomain() }
    }

    suspend fun getTestStateFromDb(): DiagnosticAdhanTestState {
        ensureMigratedFromLegacyPrefs()
        return dao.getTestState()?.toDomain() ?: DiagnosticAdhanTestState()
    }

    suspend fun getLastScheduleFromDb(): String {
        ensureMigratedFromLegacyPrefs()
        return dao.getKv(KEY_DIAG_LAST_SCHEDULE).orEmpty()
    }

    suspend fun getLastFiredFromDb(): String {
        ensureMigratedFromLegacyPrefs()
        return dao.getKv(KEY_DIAG_LAST_FIRED).orEmpty()
    }

    fun observeBootReceipt(): Flow<BootReceiptEntity?> =
        dao.observeBootReceipt().map { entity ->
            cachedBootReceipt.set(entity)
            entity
        }

    fun getBootReceiptSnapshot(): BootReceiptEntity? = cachedBootReceipt.get()

    suspend fun getBootReceiptFromDb(): BootReceiptEntity? {
        ensureMigratedFromLegacyPrefs()
        val entity = dao.getBootReceipt()
        cachedBootReceipt.set(entity)
        return entity
    }

    fun recordBootReceipt(
        lastBootTimestampMillis: Long,
        rescheduleSucceeded: Boolean,
        scheduledAlarmCount: Int,
        lastBootAction: String
    ) {
        val entity = BootReceiptEntity(
            id = BootReceiptEntity.SINGLETON_ID,
            lastBootTimestampMillis = lastBootTimestampMillis,
            rescheduleSucceeded = rescheduleSucceeded,
            scheduledAlarmCount = scheduledAlarmCount.coerceAtLeast(0),
            lastBootAction = lastBootAction
        )
        cachedBootReceipt.set(entity)
        enqueueWrite {
            ensureMigratedFromLegacyPrefs()
            dao.upsertBootReceipt(entity)
        }
    }

    private fun trimLogs(entries: List<AdhanLogEntry>): List<AdhanLogEntry> =
        entries
            .sortedWith(
                compareByDescending<AdhanLogEntry> { it.firedAtMillis ?: 0L }
                    .thenByDescending { it.scheduledAtMillis }
            )
            .take(MAX_ADHAN_LOGS)

    private fun readLegacyLogsIfUnmigrated(): List<AdhanLogEntry> =
        if (!migrated) {
            trimLogs(parseLegacyLogs(legacyPrefs.getString(KEY_ADHAN_LOGS, null)))
        } else {
            emptyList()
        }

    private fun parseLegacyLogs(raw: String?): List<AdhanLogEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "")
                    if (id.isBlank()) continue
                    add(
                        AdhanLogEntry(
                            id = id,
                            prayerKey = obj.optString("prayer_key", ""),
                            prayerNameAr = obj.optString("prayer_name_ar", ""),
                            isTest = obj.optBoolean("is_test", false),
                            scheduledAtMillis = obj.optLong("scheduled_at", 0L),
                            firedAtMillis = obj.optLong("fired_at", 0L).takeIf { it > 0L },
                            audioStatus = obj.optString("audio_status", "").takeIf { it.isNotBlank() },
                            error = obj.optString("error", "").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun hasLegacyTestStateKeys(): Boolean =
        legacyPrefs.contains(KEY_TEST_ENABLED) ||
            legacyPrefs.contains(KEY_TEST_MODE_ENABLED) ||
            legacyPrefs.contains(KEY_TEST_START_TIME) ||
            legacyPrefs.contains(KEY_TEST_NEXT_INDEX) ||
            legacyPrefs.contains(KEY_TEST_REMAINING) ||
            legacyPrefs.contains(KEY_TEST_INTERVAL)

    private fun readLegacyTestState(): DiagnosticAdhanTestState =
        DiagnosticAdhanTestState(
            testEnabled = legacyPrefs.getBoolean(KEY_TEST_ENABLED, false),
            testStartTime = legacyPrefs.getLong(KEY_TEST_START_TIME, 0L),
            nextPrayerIndex = legacyPrefs.getInt(KEY_TEST_NEXT_INDEX, 0),
            remainingTestPrayers = legacyPrefs.getInt(KEY_TEST_REMAINING, 0),
            testIntervalMillis = legacyPrefs.getLong(KEY_TEST_INTERVAL, 2L * 60_000L),
            diagnosticModeEnabled = legacyPrefs.getBoolean(KEY_TEST_MODE_ENABLED, false)
        )

    companion object {
        const val MAX_ADHAN_LOGS = 200
        const val KEY_MIGRATED_TO_ROOM = "diag_room_migrated_v1"
        const val KEY_ADHAN_LOGS = "adhan_execution_logs_json"
        const val KEY_DIAG_LAST_SCHEDULE = "diag_last_schedule_info"
        const val KEY_DIAG_LAST_FIRED = "diag_last_fired_info"

        private const val KEY_TEST_ENABLED = "diag_test_enabled"
        private const val KEY_TEST_MODE_ENABLED = "diag_test_mode_enabled"
        private const val KEY_TEST_START_TIME = "diag_test_start_time"
        private const val KEY_TEST_NEXT_INDEX = "diag_test_next_prayer_index"
        private const val KEY_TEST_REMAINING = "diag_test_remaining_prayers"
        private const val KEY_TEST_INTERVAL = "diag_test_interval_millis"

        @Volatile
        private var sharedInstance: AdhanDiagnosticsRepository? = null
        @Volatile
        private var sharedContext: java.lang.ref.WeakReference<Context>? = null

        fun getInstance(context: Context): AdhanDiagnosticsRepository {
            val appCtx = context.applicationContext
            val existing = sharedInstance
            if (existing != null && sharedContext?.get() === appCtx) {
                return existing
            }
            return synchronized(this) {
                val rechecked = sharedInstance
                if (rechecked != null && sharedContext?.get() === appCtx) {
                    rechecked
                } else {
                    AdhanDiagnosticsRepository(
                        dao = AdhanDiagnosticsDatabase.getInstance(appCtx).diagnosticsDao(),
                        legacyPrefs = appCtx.getSharedPreferences("nusuk_prefs", Context.MODE_PRIVATE)
                    ).also {
                        sharedInstance = it
                        sharedContext = java.lang.ref.WeakReference(appCtx)
                    }
                }
            }
        }

        internal fun resetForTesting() {
            synchronized(this) {
                sharedInstance = null
                sharedContext = null
            }
        }
    }
}

package ly.zadalmuslim.app.data.location

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ly.zadalmuslim.app.BuildConfig
import org.json.JSONObject
import java.io.File
import kotlin.math.abs

enum class LocationSource {
    NONE,
    GPS,
    SAVED_LOCATION,
    MANUAL_CITY
}

data class SavedLocationSnapshot(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float? = null,
    val updatedAtMillis: Long = 0L,
    val labelAr: String = "",
    val source: LocationSource = LocationSource.SAVED_LOCATION
) {
    fun isValid(): Boolean =
        !latitude.isNaN() && !longitude.isNaN() &&
            latitude in -90.0..90.0 && longitude in -180.0..180.0
}

data class LocationState(
    val isFetching: Boolean = false,
    val permissionDenied: Boolean = false,
    val providerDisabled: Boolean = false,
    val activeSource: LocationSource = LocationSource.MANUAL_CITY,
    val lastValidLocation: SavedLocationSnapshot? = null,
    val statusMessageAr: String? = null
)

/**
 * Organized local-first location repository.
 * - Stores last valid GPS coordinates in app-private internal storage (`no_backup/last_valid_location.json`)
 *   so backups never leak user coordinates.
 * - Never logs raw user coordinates in Release builds (`BuildConfig.DEBUG` guard).
 * - Deduplicates rapid GPS requests using a cooldown window.
 * - Completely decoupled from AlarmManager / BootReceiver / Adhan playback.
 */
class LocationRepository(context: Context) {
    private val appContext = context.applicationContext
    private val storageFile: File by lazy {
        File(File(appContext.noBackupFilesDir, STORAGE_DIR_NAME), STORAGE_FILE_NAME)
    }

    private val _state = MutableStateFlow(LocationState())
    val state: StateFlow<LocationState> = _state.asStateFlow()

    @Volatile
    private var lastFetchAttemptMillis: Long = 0L

    @Volatile
    internal var clockMillis: () -> Long = { System.currentTimeMillis() }

    init {
        val saved = loadLastValidLocation()
        if (saved != null) {
            _state.value = LocationState(
                activeSource = saved.source,
                lastValidLocation = saved
            )
        }
    }

    fun shouldThrottleRequest(minIntervalMs: Long = DEFAULT_FETCH_COOLDOWN_MS): Boolean {
        val now = clockMillis()
        val elapsed = now - lastFetchAttemptMillis
        return lastFetchAttemptMillis > 0L && elapsed in 0L until minIntervalMs
    }

    fun markFetching() {
        lastFetchAttemptMillis = clockMillis()
        _state.value = _state.value.copy(
            isFetching = true,
            permissionDenied = false,
            providerDisabled = false,
            statusMessageAr = "جارٍ تحديد الموقع..."
        )
    }

    fun markPermissionDenied(
        messageAr: String = "تم رفض إذن الموقع — يمكنك اختيار المدينة يدويًا أو استخدام آخر موقع محفوظ."
    ) {
        lastFetchAttemptMillis = 0L
        _state.value = _state.value.copy(
            isFetching = false,
            permissionDenied = true,
            statusMessageAr = messageAr
        )
        logDebugOnly("Location permission denied by user")
    }

    fun markProviderDisabled(
        messageAr: String = "تعذر الحصول على إشارة GPS — خدمة الموقع غير مفعّلة في الجهاز، يمكنك اختيار المدينة يدويًا."
    ) {
        lastFetchAttemptMillis = 0L
        _state.value = _state.value.copy(
            isFetching = false,
            providerDisabled = true,
            statusMessageAr = messageAr
        )
        logDebugOnly("Location provider disabled")
    }

    fun markUnavailable(messageAr: String = "تعذّر الحصول على الموقع حاليًا — يمكنك اختيار المدينة يدويًا أو استخدام الموقع المحفوظ.") {
        lastFetchAttemptMillis = 0L
        _state.value = _state.value.copy(
            isFetching = false,
            statusMessageAr = messageAr
        )
        logDebugOnly("Location unavailable")
    }

    fun saveValidLocation(
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float? = null,
        labelAr: String = "",
        source: LocationSource = LocationSource.GPS
    ): SavedLocationSnapshot? {
        if (latitude.isNaN() || longitude.isNaN() ||
            latitude !in -90.0..90.0 || longitude !in -180.0..180.0
        ) {
            return null
        }
        val snapshot = SavedLocationSnapshot(
            latitude = latitude,
            longitude = longitude,
            accuracyMeters = accuracyMeters?.takeIf { it >= 0f && !it.isNaN() },
            updatedAtMillis = clockMillis(),
            labelAr = labelAr.trim(),
            source = source
        )
        persistSnapshot(snapshot)
        _state.value = LocationState(
            isFetching = false,
            permissionDenied = false,
            providerDisabled = false,
            activeSource = source,
            lastValidLocation = snapshot,
            statusMessageAr = if (labelAr.isNotBlank()) "تم تحديث الموقع: $labelAr" else "تم حفظ الموقع بنجاح"
        )
        logDebugOnly("Saved valid location (source=$source, accuracy=${snapshot.accuracyMeters ?: -1f}m)")
        return snapshot
    }

    fun selectManualCity(labelAr: String) {
        _state.value = _state.value.copy(
            isFetching = false,
            activeSource = LocationSource.MANUAL_CITY,
            statusMessageAr = "تم استخدام المدينة المختارة: $labelAr"
        )
    }

    fun loadLastValidLocation(): SavedLocationSnapshot? {
        return runCatching {
            if (!storageFile.exists() || storageFile.length() == 0L) return null
            val json = JSONObject(storageFile.readText(Charsets.UTF_8))
            val lat = json.optDouble("latitude", Double.NaN)
            val lon = json.optDouble("longitude", Double.NaN)
            if (lat.isNaN() || lon.isNaN() || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
                return null
            }
            val accRaw = if (json.has("accuracyMeters")) json.optDouble("accuracyMeters", -1.0).toFloat() else -1f
            val sourceName = json.optString("source", LocationSource.SAVED_LOCATION.name)
            val source = LocationSource.entries.firstOrNull { it.name == sourceName }
                ?: LocationSource.SAVED_LOCATION
            SavedLocationSnapshot(
                latitude = lat,
                longitude = lon,
                accuracyMeters = accRaw.takeIf { it >= 0f },
                updatedAtMillis = json.optLong("updatedAtMillis", 0L),
                labelAr = json.optString("labelAr", ""),
                source = source
            )
        }.getOrNull()
    }

    fun clearSavedLocation() {
        runCatching {
            if (storageFile.exists()) storageFile.delete()
            lastFetchAttemptMillis = 0L
        }
        _state.value = LocationState(
            activeSource = LocationSource.MANUAL_CITY,
            lastValidLocation = null,
            statusMessageAr = "تم حذف الموقع المحفوظ محليًا."
        )
        logDebugOnly("Cleared saved location from device")
    }

    fun isSameApproximateLocation(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double,
        thresholdDeg: Double = 0.002
    ): Boolean = abs(lat1 - lat2) <= thresholdDeg && abs(lon1 - lon2) <= thresholdDeg

    private fun persistSnapshot(snapshot: SavedLocationSnapshot) {
        runCatching {
            storageFile.parentFile?.mkdirs()
            val tmp = File(storageFile.parentFile, "${storageFile.name}.tmp")
            val json = JSONObject().apply {
                put("latitude", snapshot.latitude)
                put("longitude", snapshot.longitude)
                snapshot.accuracyMeters?.let { put("accuracyMeters", it.toDouble()) }
                put("updatedAtMillis", snapshot.updatedAtMillis)
                put("labelAr", snapshot.labelAr)
                put("source", snapshot.source.name)
            }
            tmp.writeText(json.toString(), Charsets.UTF_8)
            if (storageFile.exists()) storageFile.delete()
            if (!tmp.renameTo(storageFile)) {
                storageFile.writeText(json.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    private fun logDebugOnly(message: String) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, message)
        }
    }

    companion object {
        private const val TAG = "ZadLocation"
        private const val STORAGE_DIR_NAME = "location_cache"
        private const val STORAGE_FILE_NAME = "last_valid_location.json"
        const val DEFAULT_FETCH_COOLDOWN_MS = 10_000L

        /**
         * Safe log sanitizer: NEVER outputs raw latitude/longitude in Release builds.
         */
        fun formatForLog(latitude: Double, longitude: Double, isDebugBuild: Boolean = BuildConfig.DEBUG): String {
            return if (isDebugBuild) {
                "Location(debug=true)"
            } else {
                "[REDACTED]"
            }
        }
    }
}

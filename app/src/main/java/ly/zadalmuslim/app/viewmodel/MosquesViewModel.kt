package ly.zadalmuslim.app.viewmodel

import android.annotation.SuppressLint
import android.content.Context
import android.content.IntentSender
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.data.NusukSettingsSnapshot
import ly.zadalmuslim.app.data.SettingsRepository
import ly.zadalmuslim.app.data.location.LocationRepository
import ly.zadalmuslim.app.data.location.LocationSource
import ly.zadalmuslim.app.model.CityPreset
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.nativealarm.PermissionHelper
import ly.zadalmuslim.app.network.GlobalPlaceResult
import ly.zadalmuslim.app.network.IslamicRepository
import ly.zadalmuslim.app.util.AdhanAudioCache
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Abstraction for checking system location service availability and launching
 * Google Play Services location settings resolution dialogs when available.
 */
interface LocationSettingsChecker {
    fun isLocationServiceEnabled(): Boolean
    fun isGmsAvailable(): Boolean
    fun checkGmsLocationSettings(
        onSatisfied: () -> Unit,
        onResolvable: (IntentSender) -> Unit,
        onUnavailable: () -> Unit
    )
}

class DefaultLocationSettingsChecker(
    private val appContext: Context
) : LocationSettingsChecker {
    override fun isLocationServiceEnabled(): Boolean {
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return runCatching { LocationManagerCompat.isLocationEnabled(lm) }.getOrDefault(false)
    }

    override fun isGmsAvailable(): Boolean = runCatching {
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(appContext) ==
            ConnectionResult.SUCCESS
    }.getOrDefault(false)

    override fun checkGmsLocationSettings(
        onSatisfied: () -> Unit,
        onResolvable: (IntentSender) -> Unit,
        onUnavailable: () -> Unit
    ) {
        runCatching {
            val locationRequest = LocationRequest.Builder(
                Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                10_000L
            ).setMinUpdateIntervalMillis(5_000L).build()
            val settingsRequest = LocationSettingsRequest.Builder()
                .addLocationRequest(locationRequest)
                .setAlwaysShow(true)
                .build()
            LocationServices.getSettingsClient(appContext)
                .checkLocationSettings(settingsRequest)
                .addOnSuccessListener { onSatisfied() }
                .addOnFailureListener { exception ->
                    if (exception is ResolvableApiException) {
                        onResolvable(exception.resolution.intentSender)
                    } else {
                        onUnavailable()
                    }
                }
        }.onFailure {
            onUnavailable()
        }
    }
}

/**
 * Independent [ViewModel] owning location selection (GPS, manual city, search, coordinates)
 * and nearby mosques discovery/cache. Writes location updates to [SettingsRepository];
 * [PrayerViewModel] and [QiblaViewModel] react automatically with zero callbacks.
 */
class MosquesViewModel(
    private val appContext: Context,
    private val settingsRepository: SettingsRepository,
    private val locationSettingsChecker: LocationSettingsChecker = DefaultLocationSettingsChecker(appContext),
    private val hasLocationPermission: () -> Boolean = {
        PermissionHelper.auditPermissions(appContext).locationGranted
    },
    private val gpsTimeoutMs: Long = DEFAULT_GPS_TIMEOUT_MS
) : ViewModel() {

    private val locationRepository = LocationRepository(appContext)
    private var locationSearchJob: Job? = null
    private var resolutionSeq: Int = 0
    private var openMapsSeq: Int = 0

    private val _uiState = MutableStateFlow(MosquesUiState())
    val uiState: StateFlow<MosquesUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            locationRepository.state.collect { locState ->
                _uiState.update {
                    it.copy(
                        locationState = locState,
                        isFetchingGps = locState.isFetching,
                        gpsStatusMessage = locState.statusMessageAr ?: it.gpsStatusMessage
                    )
                }
            }
        }
    }

    fun selectCity(city: CityPreset) {
        settingsRepository.preferences.clearCachedTimings()
        val cityTzId = city.timeZoneId.takeIf { NusukSettingsSnapshot.isValidTimeZoneId(it) }
            ?: TimeZone.getDefault().id
        settingsRepository.update {
            it.copy(
                cityId = city.id,
                cityNameAr = city.nameAr,
                latitude = city.latitude,
                longitude = city.longitude,
                timeZoneId = cityTzId,
                methodId = city.methodId,
                isGpsActive = false
            )
        }
        locationRepository.selectManualCity(city.nameAr)
        _uiState.update {
            it.copy(
                locationFailure = null,
                permissionPermanentlyDenied = false,
                showLocationServiceDialog = false,
                pendingRetryOnResume = false,
                mapsErrorMessage = null
            )
        }
    }

    fun onLocationPermissionResult(granted: Boolean, shouldShowRationale: Boolean = true) {
        if (granted) {
            _uiState.update {
                it.copy(
                    permissionPermanentlyDenied = false,
                    locationFailure = null
                )
            }
            requestGpsLocation(
                bypassThrottle = true,
                openMapsWhenReady = _uiState.value.pendingOpenMapsAfterLocation
            )
        } else {
            val permanentlyDenied = !shouldShowRationale
            val msg = appContext.getString(
                if (permanentlyDenied) {
                    R.string.location_failure_permission_permanent
                } else {
                    R.string.location_failure_permission_denied
                }
            )
            locationRepository.markPermissionDenied(msg)
            _uiState.update {
                it.copy(
                    isFetchingGps = false,
                    gpsStatusMessage = msg,
                    locationFailure = if (permanentlyDenied) {
                        LocationFailure.PERMISSION_PERMANENTLY_DENIED
                    } else {
                        LocationFailure.PERMISSION_DENIED
                    },
                    permissionPermanentlyDenied = permanentlyDenied,
                    pendingOpenMapsAfterLocation = false
                )
            }
        }
    }

    fun onLocationSettingsResolutionResult(approved: Boolean) {
        val openMaps = _uiState.value.pendingOpenMapsAfterLocation
        _uiState.update { it.copy(locationResolutionRequest = null) }
        if (approved) {
            _uiState.update {
                it.copy(
                    locationFailure = null,
                    showLocationServiceDialog = false,
                    pendingRetryOnResume = false
                )
            }
            requestGpsLocation(bypassThrottle = true, openMapsWhenReady = openMaps)
        } else {
            val msg = appContext.getString(R.string.location_failure_service_off)
            locationRepository.markProviderDisabled(msg)
            _uiState.update {
                it.copy(
                    isFetchingGps = false,
                    locationFailure = LocationFailure.SERVICE_OFF,
                    gpsStatusMessage = msg,
                    pendingOpenMapsAfterLocation = false
                )
            }
        }
    }

    fun consumeLocationResolutionRequest() {
        _uiState.update { it.copy(locationResolutionRequest = null) }
    }

    fun consumeOpenMapsRequest() {
        _uiState.update { it.copy(openMapsRequestTrigger = 0, pendingOpenMapsAfterLocation = false) }
    }

    fun setMapsError(message: String?) {
        _uiState.update { it.copy(mapsErrorMessage = message) }
    }

    fun requestOpenNearbyMosquesOnMap() {
        _uiState.update { it.copy(mapsErrorMessage = null) }
        val settings = settingsRepository.current
        val saved = locationRepository.loadLastValidLocation()
        val hasValidLocation = settings.isGpsActive || saved != null
        if (hasValidLocation) {
            _uiState.update { it.copy(openMapsRequestTrigger = ++openMapsSeq) }
        } else {
            requestGpsLocation(openMapsWhenReady = true)
        }
    }

    fun dismissLocationServiceDialog() {
        _uiState.update { it.copy(showLocationServiceDialog = false) }
    }

    fun markOpenedLocationSettings() {
        _uiState.update {
            it.copy(
                showLocationServiceDialog = false,
                pendingRetryOnResume = true
            )
        }
    }

    fun onAppResumed() {
        if (!_uiState.value.pendingRetryOnResume) return
        if (!locationSettingsChecker.isLocationServiceEnabled()) return
        val openMaps = _uiState.value.pendingOpenMapsAfterLocation
        _uiState.update {
            it.copy(
                pendingRetryOnResume = false,
                showLocationServiceDialog = false,
                locationFailure = null
            )
        }
        requestGpsLocation(bypassThrottle = true, openMapsWhenReady = openMaps)
    }

    fun clearLocationFailure() {
        _uiState.update { it.copy(locationFailure = null) }
    }

    @SuppressLint("MissingPermission")
    fun requestGpsLocation(
        bypassThrottle: Boolean = false,
        openMapsWhenReady: Boolean = false
    ) {
        if (!hasLocationPermission()) {
            val msg = appContext.getString(R.string.location_failure_permission_denied)
            locationRepository.markPermissionDenied(msg)
            _uiState.update {
                it.copy(
                    isFetchingGps = false,
                    gpsStatusMessage = msg,
                    locationFailure = LocationFailure.PERMISSION_DENIED,
                    pendingOpenMapsAfterLocation = openMapsWhenReady,
                    permissionRequestTrigger = it.permissionRequestTrigger + 1
                )
            }
            return
        }

        if (!locationSettingsChecker.isLocationServiceEnabled()) {
            handleLocationServiceOff(openMapsWhenReady)
            return
        }

        if (!bypassThrottle && locationRepository.shouldThrottleRequest()) {
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_location_throttled)) }
            return
        }

        _uiState.update {
            it.copy(
                locationFailure = null,
                showLocationServiceDialog = false,
                pendingRetryOnResume = false,
                pendingOpenMapsAfterLocation = openMapsWhenReady,
                isFetchingGps = true,
                gpsStatusMessage = appContext.getString(R.string.msg_location_fetching)
            )
        }
        beginLocationFetch()
    }

    private fun handleLocationServiceOff(openMapsWhenReady: Boolean) {
        val msg = appContext.getString(R.string.location_failure_service_off)
        _uiState.update {
            it.copy(
                isFetchingGps = false,
                gpsStatusMessage = msg,
                locationFailure = LocationFailure.SERVICE_OFF,
                pendingOpenMapsAfterLocation = openMapsWhenReady
            )
        }
        if (locationSettingsChecker.isGmsAvailable()) {
            locationSettingsChecker.checkGmsLocationSettings(
                onSatisfied = {
                    _uiState.update { it.copy(locationFailure = null, showLocationServiceDialog = false) }
                    requestGpsLocation(bypassThrottle = true, openMapsWhenReady = openMapsWhenReady)
                },
                onResolvable = { intentSender ->
                    locationRepository.markProviderDisabled(msg)
                    _uiState.update {
                        it.copy(
                            isFetchingGps = false,
                            locationFailure = LocationFailure.SERVICE_OFF,
                            gpsStatusMessage = msg,
                            locationResolutionRequest = LocationResolutionRequest(++resolutionSeq, intentSender),
                            pendingRetryOnResume = false
                        )
                    }
                },
                onUnavailable = {
                    locationRepository.markProviderDisabled(msg)
                    _uiState.update {
                        it.copy(
                            isFetchingGps = false,
                            locationFailure = LocationFailure.SERVICE_OFF,
                            gpsStatusMessage = msg,
                            showLocationServiceDialog = true,
                            pendingRetryOnResume = true
                        )
                    }
                }
            )
        } else {
            locationRepository.markProviderDisabled(msg)
            _uiState.update {
                it.copy(
                    isFetchingGps = false,
                    locationFailure = LocationFailure.SERVICE_OFF,
                    gpsStatusMessage = msg,
                    showLocationServiceDialog = true,
                    pendingRetryOnResume = true
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun beginLocationFetch() {
        locationRepository.markFetching()
        if (!locationSettingsChecker.isGmsAvailable()) {
            tryAndroidLocationManagerFallback(priorTimedOut = false)
            return
        }

        var completed = false
        val cts = CancellationTokenSource()
        val timeoutJob = viewModelScope.launch {
            delay(gpsTimeoutMs)
            if (!completed) {
                completed = true
                cts.cancel()
                tryAndroidLocationManagerFallback(priorTimedOut = true)
            }
        }

        runCatching {
            val fusedClient = LocationServices.getFusedLocationProviderClient(appContext)
            fusedClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
                .addOnSuccessListener { location ->
                    if (completed) return@addOnSuccessListener
                    completed = true
                    timeoutJob.cancel()
                    if (location != null) {
                        applyDetectedLocation(location)
                    } else {
                        tryAndroidLocationManagerFallback(priorTimedOut = false)
                    }
                }
                .addOnFailureListener {
                    if (completed) return@addOnFailureListener
                    completed = true
                    timeoutJob.cancel()
                    tryAndroidLocationManagerFallback(priorTimedOut = false)
                }
        }.onFailure {
            if (!completed) {
                completed = true
                timeoutJob.cancel()
                tryAndroidLocationManagerFallback(priorTimedOut = false)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun tryAndroidLocationManagerFallback(priorTimedOut: Boolean) {
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val activeProvider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull { provider -> runCatching { lm.isProviderEnabled(provider) }.getOrDefault(false) }
        if (activeProvider != null) {
            var resolved = false
            val cancelSignal = CancellationSignal()
            val timeoutJob = viewModelScope.launch {
                delay(gpsTimeoutMs)
                if (!resolved) {
                    resolved = true
                    cancelSignal.cancel()
                    finishWithLastKnownLocationOrError(lm, failure = LocationFailure.TIMEOUT)
                }
            }
            runCatching {
                LocationManagerCompat.getCurrentLocation(
                    lm, activeProvider, cancelSignal, ContextCompat.getMainExecutor(appContext)
                ) { location ->
                    if (resolved) return@getCurrentLocation
                    resolved = true
                    timeoutJob.cancel()
                    if (location != null) {
                        applyDetectedLocation(location)
                    } else {
                        finishWithLastKnownLocationOrError(
                            lm,
                            failure = if (priorTimedOut) LocationFailure.TIMEOUT else LocationFailure.NO_FIX
                        )
                    }
                }
            }.onFailure {
                if (!resolved) {
                    resolved = true
                    timeoutJob.cancel()
                    finishWithLastKnownLocationOrError(
                        lm,
                        failure = if (priorTimedOut) LocationFailure.TIMEOUT else LocationFailure.NO_FIX
                    )
                }
            }
        } else {
            finishWithLastKnownLocationOrError(
                lm,
                failure = if (priorTimedOut) LocationFailure.TIMEOUT else LocationFailure.NO_FIX
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun finishWithLastKnownLocationOrError(
        lm: LocationManager,
        failure: LocationFailure
    ) {
        val loc = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        ).firstNotNullOfOrNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }
        if (loc != null) {
            applyDetectedLocation(loc)
        } else {
            val saved = locationRepository.loadLastValidLocation()
            if (saved != null) {
                val msg = appContext.getString(R.string.msg_gps_fallback_saved)
                locationRepository.markUnavailable(msg)
                val shouldOpenMaps = _uiState.value.pendingOpenMapsAfterLocation
                _uiState.update {
                    it.copy(
                        isFetchingGps = false,
                        gpsStatusMessage = msg,
                        locationFailure = failure,
                        pendingOpenMapsAfterLocation = false,
                        openMapsRequestTrigger = if (shouldOpenMaps) it.openMapsRequestTrigger + 1 else it.openMapsRequestTrigger
                    )
                }
                settingsRepository.update {
                    it.copy(
                        latitude = saved.latitude,
                        longitude = saved.longitude,
                        isGpsActive = true
                    )
                }
            } else {
                val msgRes = when (failure) {
                    LocationFailure.TIMEOUT -> R.string.location_failure_timeout
                    LocationFailure.NO_FIX -> R.string.location_failure_no_fix
                    LocationFailure.SERVICE_OFF -> R.string.location_failure_service_off
                    LocationFailure.PERMISSION_DENIED -> R.string.location_failure_permission_denied
                    LocationFailure.PERMISSION_PERMANENTLY_DENIED -> R.string.location_failure_permission_permanent
                }
                val msg = appContext.getString(msgRes)
                locationRepository.markUnavailable(msg)
                _uiState.update {
                    it.copy(
                        isFetchingGps = false,
                        gpsStatusMessage = msg,
                        locationFailure = failure,
                        pendingOpenMapsAfterLocation = false
                    )
                }
            }
        }
    }

    private fun applyDetectedLocation(location: Location) {
        viewModelScope.launch {
            val resolvedCity = withContext(Dispatchers.IO) {
                runCatching {
                    @Suppress("DEPRECATION")
                    val list = Geocoder(appContext, Locale.forLanguageTag("ar"))
                        .getFromLocation(location.latitude, location.longitude, 1)
                    val addr = list?.firstOrNull()
                    addr?.locality ?: addr?.adminArea ?: addr?.countryName
                }.getOrNull()
            } ?: "موقعي الحالي (${(location.latitude * 100).roundToInt() / 100.0})"

            settingsRepository.preferences.clearCachedTimings()
            val deviceTz = TimeZone.getDefault()
            settingsRepository.update {
                it.copy(
                    cityId = "gps",
                    cityNameAr = resolvedCity,
                    latitude = location.latitude,
                    longitude = location.longitude,
                    timeZoneId = deviceTz.id,
                    isGpsActive = true
                )
            }
            locationRepository.saveValidLocation(
                latitude = location.latitude,
                longitude = location.longitude,
                accuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
                labelAr = resolvedCity,
                source = LocationSource.GPS
            )
            _uiState.update {
                val shouldOpenMaps = it.pendingOpenMapsAfterLocation
                it.copy(
                    isFetchingGps = false,
                    locationFailure = null,
                    permissionPermanentlyDenied = false,
                    showLocationServiceDialog = false,
                    pendingRetryOnResume = false,
                    pendingOpenMapsAfterLocation = false,
                    openMapsRequestTrigger = if (shouldOpenMaps) it.openMapsRequestTrigger + 1 else it.openMapsRequestTrigger,
                    gpsStatusMessage = appContext.getString(R.string.msg_location_updated, resolvedCity)
                )
            }
        }
    }

    fun clearSavedLocation() {
        locationRepository.clearSavedLocation()
        _uiState.update {
            it.copy(
                mapsErrorMessage = null,
                snackbarMessage = appContext.getString(R.string.msg_saved_location_cleared)
            )
        }
    }

    fun useSavedLocationForQibla() {
        val saved = locationRepository.loadLastValidLocation()
        if (saved == null) {
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_no_saved_gps)) }
            return
        }
        selectCustomLocation(saved.labelAr.ifBlank { "آخر موقع محفوظ" }, saved.latitude, saved.longitude)
    }

    fun updateLocationSearchQuery(query: String) {
        val trimmed = query.trim()
        locationSearchJob?.cancel()
        if (trimmed.isBlank()) {
            _uiState.update {
                it.copy(locationSearchQuery = query, locationSearchResults = emptyList(), isSearchingLocation = false, locationSearchError = null)
            }
            return
        }
        val localMatches = NusukCatalog.cities.filter {
            it.nameAr.contains(trimmed, ignoreCase = true) || it.countryAr.contains(trimmed, ignoreCase = true)
        }.map {
            GlobalPlaceResult(it.nameAr, "${it.countryAr} • قائمة مدن التطبيق", it.latitude, it.longitude)
        }
        val parsedCoords = IslamicRepository.parseCoordinates(trimmed)?.let { (lat, lon) ->
            GlobalPlaceResult(
                "موقع مخصص (${(lat * 1000).roundToInt() / 1000.0}, ${(lon * 1000).roundToInt() / 1000.0})",
                "إحداثيات مباشرة — اضغط للتطبيق", lat, lon
            )
        }
        val immediate = buildList { if (parsedCoords != null) add(parsedCoords); addAll(localMatches) }
        _uiState.update {
            it.copy(
                locationSearchQuery = query,
                locationSearchResults = immediate,
                isSearchingLocation = trimmed.length >= 2 && parsedCoords == null,
                locationSearchError = null
            )
        }
        if (trimmed.length < 2 || parsedCoords != null) return
        locationSearchJob = viewModelScope.launch {
            delay(500L)
            if (!AdhanAudioCache.isNetworkConnected(appContext)) {
                _uiState.update {
                    it.copy(
                        isSearchingLocation = false,
                        locationSearchError = if (immediate.isEmpty()) appContext.getString(R.string.msg_place_search_offline) else null
                    )
                }
                return@launch
            }
            val remoteResult = IslamicRepository.searchPlacesOnlineResult(trimmed)
            val remote = remoteResult.getOrDefault(emptyList())
            val remoteError = remoteResult.exceptionOrNull()?.message
            val finalRemote = remote.ifEmpty {
                withContext(Dispatchers.IO) {
                    runCatching {
                        @Suppress("DEPRECATION")
                        Geocoder(appContext, Locale.forLanguageTag("ar")).getFromLocationName(trimmed, 8)
                            .orEmpty().mapNotNull { addr ->
                                val label = addr.locality ?: addr.subAdminArea ?: addr.adminArea ?: addr.featureName ?: return@mapNotNull null
                                val sub = listOfNotNull(addr.adminArea, addr.countryName).filter { it.isNotBlank() && it != label }.distinct().joinToString(" • ")
                                GlobalPlaceResult(label, sub.ifBlank { "نتيجة البحث العالمي" }, addr.latitude, addr.longitude)
                            }
                    }.getOrDefault(emptyList())
                }
            }
            val merged = (immediate + finalRemote).fold(mutableListOf<GlobalPlaceResult>()) { acc, item ->
                val dup = acc.any { abs(it.latitude - item.latitude) < 0.02 && abs(it.longitude - item.longitude) < 0.02 && it.nameAr == item.nameAr }
                if (!dup) acc.add(item)
                acc
            }
            _uiState.update {
                it.copy(
                    locationSearchResults = merged,
                    isSearchingLocation = false,
                    locationSearchError = if (merged.isEmpty()) remoteError ?: appContext.getString(R.string.msg_place_search_empty) else null
                )
            }
        }
    }

    fun selectCustomLocation(nameAr: String, latitude: Double, longitude: Double) {
        val safeLat = latitude.coerceIn(-89.9, 89.9)
        val safeLon = longitude.coerceIn(-180.0, 180.0)
        val cleanName = nameAr.trim().ifBlank {
            "موقع مخصص (${(safeLat * 100).roundToInt() / 100.0}, ${(safeLon * 100).roundToInt() / 100.0})"
        }
        val fallbackTz = TimeZone.getDefault()
        settingsRepository.preferences.clearCachedTimings()
        settingsRepository.update {
            it.copy(
                cityId = "custom_${(safeLat * 100).roundToInt()}_${(safeLon * 100).roundToInt()}",
                cityNameAr = cleanName,
                latitude = safeLat,
                longitude = safeLon,
                timeZoneId = fallbackTz.id,
                isGpsActive = false
            )
        }
        _uiState.update {
            it.copy(
                isFetchingGps = false,
                locationFailure = null,
                permissionPermanentlyDenied = false,
                showLocationServiceDialog = false,
                pendingRetryOnResume = false,
                gpsStatusMessage = appContext.getString(R.string.msg_location_selected, cleanName),
                locationSearchQuery = "",
                locationSearchResults = emptyList(),
                locationSearchError = null
            )
        }
    }

    fun clearSnackbar() = _uiState.update { it.copy(snackbarMessage = null) }

    companion object {
        const val DEFAULT_GPS_TIMEOUT_MS = 5500L
    }
}

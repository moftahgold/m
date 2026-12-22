package ly.zadalmuslim.app.viewmodel

import android.annotation.SuppressLint
import android.content.Context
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
import com.google.android.gms.location.LocationServices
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
import ly.zadalmuslim.app.data.mosque.MosqueRepository
import ly.zadalmuslim.app.data.mosque.MosqueSearchResult
import ly.zadalmuslim.app.data.mosque.MosqueSearchStatus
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
 * Independent [ViewModel] owning location selection (GPS, manual city, search, coordinates)
 * and nearby mosques discovery/cache. Writes location updates to [SettingsRepository];
 * [PrayerViewModel] and [QiblaViewModel] react automatically with zero callbacks.
 */
class MosquesViewModel(
    private val appContext: Context,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val locationRepository = LocationRepository(appContext)
    private val mosqueRepository = MosqueRepository(appContext)
    private var locationSearchJob: Job? = null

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
        viewModelScope.launch(Dispatchers.IO) {
            val s = settingsRepository.current
            val cached = mosqueRepository.loadCached(s.latitude, s.longitude, 3000)
            if (cached != null) {
                _uiState.update { it.copy(mosqueSearchResult = cached) }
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
        viewModelScope.launch(Dispatchers.IO) {
            val radius = _uiState.value.mosqueSearchResult.radiusMeters
            val cached = mosqueRepository.loadCached(city.latitude, city.longitude, radius)
            _uiState.update {
                it.copy(
                    mosqueSearchResult = cached ?: MosqueSearchResult(
                        status = MosqueSearchStatus.IDLE,
                        radiusMeters = radius,
                        centerLatitude = city.latitude,
                        centerLongitude = city.longitude
                    )
                )
            }
        }
    }

    fun onLocationPermissionResult(granted: Boolean) {
        if (granted) {
            requestGpsLocation()
        } else {
            locationRepository.markPermissionDenied()
            val cityName = settingsRepository.current.cityNameAr
            _uiState.update {
                it.copy(
                    isFetchingGps = false,
                    gpsStatusMessage = appContext.getString(R.string.msg_location_denied),
                    mosqueSearchResult = if (it.mosqueSearchResult.mosques.isEmpty()) {
                        it.mosqueSearchResult.copy(
                            status = MosqueSearchStatus.LOCATION_DENIED,
                            messageAr = appContext.getString(R.string.msg_mosques_location_denied, cityName)
                        )
                    } else it.mosqueSearchResult
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun requestGpsLocation() {
        val audit = PermissionHelper.auditPermissions(appContext)
        if (!audit.locationGranted) {
            val msg = appContext.getString(R.string.msg_enable_location_first)
            locationRepository.markPermissionDenied(msg)
            _uiState.update {
                it.copy(
                    isFetchingGps = false,
                    gpsStatusMessage = msg,
                    permissionRequestTrigger = it.permissionRequestTrigger + 1
                )
            }
            return
        }
        if (locationRepository.shouldThrottleRequest()) {
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_location_throttled)) }
            return
        }
        locationRepository.markFetching()
        _uiState.update { it.copy(isFetchingGps = true, gpsStatusMessage = appContext.getString(R.string.msg_location_fetching)) }

        val gmsAvailable = runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(appContext) ==
                ConnectionResult.SUCCESS
        }.getOrDefault(false)
        if (!gmsAvailable) {
            tryAndroidLocationManagerFallback()
            return
        }

        var completed = false
        val cts = CancellationTokenSource()
        val timeoutJob = viewModelScope.launch {
            delay(5500L)
            if (!completed) {
                completed = true
                cts.cancel()
                tryAndroidLocationManagerFallback()
            }
        }

        runCatching {
            val fusedClient = LocationServices.getFusedLocationProviderClient(appContext)
            fusedClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
                .addOnSuccessListener { location ->
                    if (completed) return@addOnSuccessListener
                    completed = true
                    timeoutJob.cancel()
                    if (location != null) applyDetectedLocation(location) else tryAndroidLocationManagerFallback()
                }
                .addOnFailureListener {
                    if (completed) return@addOnFailureListener
                    completed = true
                    timeoutJob.cancel()
                    tryAndroidLocationManagerFallback()
                }
        }.onFailure {
            if (!completed) {
                completed = true
                timeoutJob.cancel()
                tryAndroidLocationManagerFallback()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun tryAndroidLocationManagerFallback() {
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val activeProvider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull { provider -> runCatching { lm.isProviderEnabled(provider) }.getOrDefault(false) }
        if (activeProvider != null) {
            var resolved = false
            val cancelSignal = CancellationSignal()
            val timeoutJob = viewModelScope.launch {
                delay(5500L)
                if (!resolved) {
                    resolved = true
                    cancelSignal.cancel()
                    finishWithLastKnownLocationOrError(lm)
                }
            }
            runCatching {
                LocationManagerCompat.getCurrentLocation(
                    lm, activeProvider, cancelSignal, ContextCompat.getMainExecutor(appContext)
                ) { location ->
                    if (resolved) return@getCurrentLocation
                    resolved = true
                    timeoutJob.cancel()
                    if (location != null) applyDetectedLocation(location) else finishWithLastKnownLocationOrError(lm)
                }
            }.onFailure {
                if (!resolved) {
                    resolved = true
                    timeoutJob.cancel()
                    finishWithLastKnownLocationOrError(lm)
                }
            }
        } else {
            finishWithLastKnownLocationOrError(lm)
        }
    }

    @SuppressLint("MissingPermission")
    private fun finishWithLastKnownLocationOrError(lm: LocationManager) {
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
                _uiState.update { it.copy(isFetchingGps = false, gpsStatusMessage = msg) }
                settingsRepository.update {
                    it.copy(
                        latitude = saved.latitude,
                        longitude = saved.longitude,
                        isGpsActive = true
                    )
                }
            } else {
                val msg = appContext.getString(R.string.msg_gps_unavailable)
                locationRepository.markProviderDisabled(msg)
                _uiState.update { it.copy(isFetchingGps = false, gpsStatusMessage = msg) }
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
                it.copy(
                    isFetchingGps = false,
                    gpsStatusMessage = appContext.getString(R.string.msg_location_updated, resolvedCity)
                )
            }
        }
    }

    fun clearSavedLocation() {
        locationRepository.clearSavedLocation()
        mosqueRepository.clearAllCache()
        _uiState.update {
            it.copy(
                mosqueSearchResult = MosqueSearchResult(
                    status = MosqueSearchStatus.IDLE,
                    radiusMeters = it.mosqueSearchResult.radiusMeters
                ),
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

    fun setMosqueSearchRadius(radiusMeters: Int) {
        val safeRadius = radiusMeters.coerceIn(500, 15_000)
        _uiState.update { it.copy(mosqueSearchResult = it.mosqueSearchResult.copy(radiusMeters = safeRadius)) }
        searchNearbyMosques(forceRefresh = false)
    }

    fun searchNearbyMosques(forceRefresh: Boolean = false) {
        val settings = settingsRepository.current
        val radius = _uiState.value.mosqueSearchResult.radiusMeters.coerceIn(500, 15_000)
        _uiState.update {
            it.copy(
                mosqueSearchResult = it.mosqueSearchResult.copy(
                    status = MosqueSearchStatus.LOADING,
                    radiusMeters = radius,
                    messageAr = appContext.getString(R.string.msg_mosques_searching)
                )
            )
        }
        viewModelScope.launch {
            val result = mosqueRepository.searchNearbyMosques(
                latitude = settings.latitude,
                longitude = settings.longitude,
                radiusMeters = radius,
                forceRefresh = forceRefresh
            )
            _uiState.update { it.copy(mosqueSearchResult = result) }
        }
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
                gpsStatusMessage = appContext.getString(R.string.msg_location_selected, cleanName),
                locationSearchQuery = "",
                locationSearchResults = emptyList(),
                locationSearchError = null
            )
        }
    }

    fun clearSnackbar() = _uiState.update { it.copy(snackbarMessage = null) }
}

package ly.zadalmuslim.app.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ly.zadalmuslim.app.data.SettingsRepository
import ly.zadalmuslim.app.util.CompassSensorMonitor
import ly.zadalmuslim.app.util.QiblaMath

/**
 * Independent [ViewModel] managing compass sensor updates, Qibla bearing, and Kaaba distance.
 * Observes location changes reactively from [SettingsRepository] with no callbacks from other ViewModels.
 */
class QiblaViewModel(
    appContext: Context,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val compassMonitor = CompassSensorMonitor(appContext)

    private val initial = settingsRepository.current
    private val _uiState = MutableStateFlow(
        QiblaUiState(
            qiblaBearingDeg = QiblaMath.calculateQiblaBearing(initial.latitude, initial.longitude),
            distanceToKaabaKm = QiblaMath.calculateDistanceKm(initial.latitude, initial.longitude),
            hasCompassSensor = compassMonitor.hasCompassSensor,
            magneticDeclinationDeg = QiblaMath.calculateMagneticDeclinationDeg(initial.latitude, initial.longitude)
        )
    )
    val uiState: StateFlow<QiblaUiState> = _uiState.asStateFlow()

    val hasCompassSensor: Boolean
        get() = compassMonitor.hasCompassSensor

    init {
        compassMonitor.updateLocation(initial.latitude, initial.longitude)
        observeCompassFlow()
        observeLocationChanges()
    }

    private fun observeLocationChanges() {
        viewModelScope.launch {
            settingsRepository.settings
                .map { it.latitude to it.longitude }
                .distinctUntilChanged()
                .collect { (lat, lon) ->
                    recomputeQibla(lat, lon)
                }
        }
    }

    private fun observeCompassFlow() {
        viewModelScope.launch {
            compassMonitor.azimuthDegrees.collect { azimuth ->
                _uiState.update { state ->
                    val aligned = azimuth != null &&
                        QiblaMath.shortestAngleDiff(azimuth.toDouble(), state.qiblaBearingDeg) <= 6.0
                    state.copy(
                        compassAzimuthDeg = azimuth,
                        isQiblaAligned = aligned
                    )
                }
            }
        }
        viewModelScope.launch {
            compassMonitor.needsCalibration.collect { needsCal ->
                _uiState.update { it.copy(compassNeedsCalibration = needsCal) }
            }
        }
    }

    fun setCompassActive(active: Boolean) {
        if (active) compassMonitor.start() else compassMonitor.stop()
    }

    fun recomputeQibla(lat: Double, lon: Double) {
        compassMonitor.updateLocation(lat, lon)
        val qiblaDeg = QiblaMath.calculateQiblaBearing(lat, lon)
        val distKm = QiblaMath.calculateDistanceKm(lat, lon)
        val declination = QiblaMath.calculateMagneticDeclinationDeg(lat, lon)
        _uiState.update { state ->
            val aligned = state.compassAzimuthDeg != null &&
                QiblaMath.shortestAngleDiff(state.compassAzimuthDeg.toDouble(), qiblaDeg) <= 6.0
            state.copy(
                qiblaBearingDeg = qiblaDeg,
                distanceToKaabaKm = distKm,
                magneticDeclinationDeg = declination,
                isQiblaAligned = aligned
            )
        }
    }

    override fun onCleared() {
        compassMonitor.stop()
        super.onCleared()
    }
}

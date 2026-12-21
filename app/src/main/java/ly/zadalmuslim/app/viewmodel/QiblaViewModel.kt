package ly.zadalmuslim.app.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ly.zadalmuslim.app.util.CompassSensorMonitor
import ly.zadalmuslim.app.util.QiblaMath

/**
 * Feature ViewModel managing compass sensor updates, qibla bearing, and Kaaba distance.
 */
class QiblaViewModel(
    appContext: Context,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<NusukUiState>
) : ViewModel() {

    private val compassMonitor = CompassSensorMonitor(appContext)

    val hasCompassSensor: Boolean
        get() = compassMonitor.hasCompassSensor

    fun initialize(latitude: Double, longitude: Double) {
        compassMonitor.updateLocation(latitude, longitude)
        observeCompassFlow()
    }

    private fun observeCompassFlow() {
        scope.launch {
            compassMonitor.azimuthDegrees.collect { azimuth ->
                uiState.update { state ->
                    val aligned = azimuth != null &&
                        QiblaMath.shortestAngleDiff(azimuth.toDouble(), state.qiblaBearingDeg) <= 6.0
                    state.copy(
                        compassAzimuthDeg = azimuth,
                        isQiblaAligned = aligned
                    )
                }
            }
        }
        scope.launch {
            compassMonitor.needsCalibration.collect { needsCal ->
                uiState.update { it.copy(compassNeedsCalibration = needsCal) }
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
        uiState.update {
            it.copy(
                qiblaBearingDeg = qiblaDeg,
                distanceToKaabaKm = distKm,
                magneticDeclinationDeg = declination
            )
        }
    }

    fun release() {
        compassMonitor.stop()
    }
}

package ly.zadalmuslim.app.util

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object QiblaMath {
    const val KAABA_LAT = 21.4225
    const val KAABA_LON = 39.8262

    fun calculateQiblaBearing(latitude: Double, longitude: Double): Double {
        val phi1 = Math.toRadians(latitude)
        val phi2 = Math.toRadians(KAABA_LAT)
        val deltaLambda = Math.toRadians(KAABA_LON - longitude)

        val y = sin(deltaLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(deltaLambda)
        val theta = Math.toDegrees(atan2(y, x))
        return (theta + 360.0) % 360.0
    }

    fun calculateDistanceKm(latitude: Double, longitude: Double): Double {
        val earthRadiusKm = 6371.0
        val dLat = Math.toRadians(KAABA_LAT - latitude)
        val dLon = Math.toRadians(KAABA_LON - longitude)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(latitude)) * cos(Math.toRadians(KAABA_LAT)) *
            sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return earthRadiusKm * c
    }

    fun cardinalDirectionAr(bearingDeg: Double): String {
        val normalized = ((bearingDeg % 360.0) + 360.0) % 360.0
        return when {
            normalized >= 337.5 || normalized < 22.5 -> "الشمال"
            normalized < 67.5 -> "الشمال الشرقي"
            normalized < 112.5 -> "الشرق"
            normalized < 157.5 -> "الجنوب الشرقي"
            normalized < 202.5 -> "الجنوب"
            normalized < 247.5 -> "الجنوب الغربي"
            normalized < 292.5 -> "الغرب"
            else -> "الشمال الغربي"
        }
    }

    fun calculateMagneticDeclinationDeg(
        latitude: Double,
        longitude: Double,
        timeMillis: Long = System.currentTimeMillis()
    ): Float {
        return runCatching {
            GeomagneticField(
                latitude.toFloat(),
                longitude.toFloat(),
                0f,
                timeMillis
            ).declination
        }.getOrDefault(0f)
    }

    fun magneticToTrueNorth(magneticDeg: Float, declinationDeg: Float): Float {
        return ((magneticDeg + declinationDeg) % 360f + 360f) % 360f
    }

    fun shortestAngleDiff(a: Double, b: Double): Double {
        val diff = ((a - b + 540.0) % 360.0) - 180.0
        return kotlin.math.abs(diff)
    }
}

class CompassSensorMonitor(context: Context) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val accelSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    private val _azimuthDegrees = MutableStateFlow<Float?>(null)
    val azimuthDegrees: StateFlow<Float?> = _azimuthDegrees.asStateFlow()

    private val _needsCalibration = MutableStateFlow(false)
    val needsCalibration: StateFlow<Boolean> = _needsCalibration.asStateFlow()

    private val _accuracyLevel = MutableStateFlow(SensorManager.SENSOR_STATUS_ACCURACY_HIGH)
    val accuracyLevel: StateFlow<Int> = _accuracyLevel.asStateFlow()

    val hasAccelerometer: Boolean
        get() = accelSensor != null

    val hasMagnetometer: Boolean
        get() = magSensor != null

    val hasCompassSensor: Boolean
        get() = rotationSensor != null || (accelSensor != null && magSensor != null)

    private val gravity = FloatArray(3)
    private val geomagnetic = FloatArray(3)
    private var hasGravity = false
    private var hasMag = false
    private var smoothedAzimuth: Float? = null
    @Volatile
    private var declinationDeg: Float = 0f

    fun updateLocation(latitude: Double, longitude: Double) {
        declinationDeg = QiblaMath.calculateMagneticDeclinationDeg(latitude, longitude)
    }

    fun start() {
        runCatching {
            if (rotationSensor != null) {
                sensorManager.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_UI)
            } else if (accelSensor != null && magSensor != null) {
                sensorManager.registerListener(this, accelSensor, SensorManager.SENSOR_DELAY_UI)
                sensorManager.registerListener(this, magSensor, SensorManager.SENSOR_DELAY_UI)
            }
        }
    }

    fun stop() {
        runCatching { sensorManager.unregisterListener(this) }
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                runCatching {
                    val rotationMatrix = FloatArray(9)
                    val remapped = FloatArray(9)
                    val orientation = FloatArray(3)
                    val values = if (event.values.size > 4) event.values.copyOf(4) else event.values
                    SensorManager.getRotationMatrixFromVector(rotationMatrix, values)
                    val pitchMatrix = remapForUprightOrFlat(rotationMatrix, remapped)
                    SensorManager.getOrientation(pitchMatrix, orientation)
                    val magDeg = ((Math.toDegrees(orientation[0].toDouble()).toFloat()) + 360f) % 360f
                    publishSmoothed(magDeg)
                }
            }
            Sensor.TYPE_ACCELEROMETER -> {
                if (event.values.size >= 3) {
                    System.arraycopy(event.values, 0, gravity, 0, 3)
                    hasGravity = true
                    computeFallbackOrientation()
                }
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                if (event.values.size >= 3) {
                    System.arraycopy(event.values, 0, geomagnetic, 0, 3)
                    hasMag = true
                    computeFallbackOrientation()
                }
            }
        }
    }

    private fun remapForUprightOrFlat(raw: FloatArray, out: FloatArray): FloatArray {
        // When device is tilted strongly upright (|raw[8]| < 0.35), remap Y->Z so azimuth stays stable.
        return if (kotlin.math.abs(raw[8]) < 0.35f &&
            SensorManager.remapCoordinateSystem(raw, SensorManager.AXIS_X, SensorManager.AXIS_Z, out)
        ) {
            out
        } else {
            raw
        }
    }

    private fun computeFallbackOrientation() {
        if (!hasGravity || !hasMag) return
        val r = FloatArray(9)
        val i = FloatArray(9)
        val remapped = FloatArray(9)
        if (SensorManager.getRotationMatrix(r, i, gravity, geomagnetic)) {
            val orientation = FloatArray(3)
            val matrix = remapForUprightOrFlat(r, remapped)
            SensorManager.getOrientation(matrix, orientation)
            val magDeg = ((Math.toDegrees(orientation[0].toDouble()).toFloat()) + 360f) % 360f
            publishSmoothed(magDeg)
        }
    }

    private fun publishSmoothed(rawMagneticDeg: Float) {
        val trueNorthDeg = QiblaMath.magneticToTrueNorth(rawMagneticDeg, declinationDeg)
        val prev = smoothedAzimuth
        val next = if (prev == null) {
            trueNorthDeg
        } else {
            val delta = (((trueNorthDeg - prev + 540f) % 360f) - 180f)
            (prev + delta * 0.18f + 360f) % 360f
        }
        smoothedAzimuth = next
        _azimuthDegrees.value = next
    }

    internal fun updateAccuracyForTests(accuracy: Int) {
        _accuracyLevel.value = accuracy
        _needsCalibration.value = accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE ||
            accuracy == SensorManager.SENSOR_STATUS_ACCURACY_LOW
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (sensor?.type == Sensor.TYPE_MAGNETIC_FIELD || sensor?.type == Sensor.TYPE_ROTATION_VECTOR) {
            _accuracyLevel.value = accuracy
            _needsCalibration.value = accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE ||
                accuracy == SensorManager.SENSOR_STATUS_ACCURACY_LOW
        }
    }
}

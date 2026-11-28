package com.lookup.app.core.sensors

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.lookup.app.core.math.GeoMath
import com.lookup.app.core.model.CalibrationOffset
import com.lookup.app.core.model.DeviceOrientation
import com.lookup.app.core.model.GeoPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Fuses Android Rotation Vector (with Accel+Mag fallback) into a smooth, True-North-aligned
 * back-camera sky pointing vector (azimuth, pitch/elevation, roll).
 */
@Singleton
class OrientationEngine @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    fun hasOrientationSensors(): Boolean =
        sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null ||
            (sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null &&
                sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null)

    /**
     * Streams smoothed [DeviceOrientation] at ~60 Hz.
     *
     * @param locationProvider Current observer GeoPoint for True North geomagnetic declination.
     * @param calibrationProvider Current 1-tap Sun/Moon & manual azimuth/pitch offsets.
     */
    fun observeOrientation(
        locationProvider: () -> GeoPoint,
        calibrationProvider: () -> CalibrationOffset,
    ): Flow<DeviceOrientation> = callbackFlow {
        val rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val magSensor = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

        val rotationMatrix = FloatArray(9)
        val accelValues = FloatArray(3)
        val magValues = FloatArray(3)
        var hasAccel = false
        var hasMag = false
        var lastAccuracy = SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM

        // Adaptive low-pass state (circular smoothing for azimuth & roll)
        var initialized = false
        var smoothAz = 0.0
        var smoothPitch = 25.0
        var smoothRoll = 0.0

        // Cached geomagnetic declination (refreshed every 60s)
        var cachedDeclinationDeg = 0.0
        var lastDeclinationMs = 0L

        fun computeDeclination(nowMs: Long): Double {
            if (nowMs - lastDeclinationMs > 60_000L) {
                val loc = locationProvider()
                val field = GeomagneticField(
                    loc.latitudeDeg.toFloat(),
                    loc.longitudeDeg.toFloat(),
                    loc.altitudeMeters.toFloat(),
                    nowMs,
                )
                cachedDeclinationDeg = field.declination.toDouble()
                lastDeclinationMs = nowMs
            }
            return cachedDeclinationDeg
        }

        fun emitFromRotationMatrix(r: FloatArray, nowMs: Long) {
            // In Android sensor frame:
            // Device back camera points along -Z_device.
            // Row-major R maps device coordinates to world ENU (X=East, Y=North, Z=Up):
            //   world = R * device
            // So back-camera look vector in world ENU is -column2 = (-r[2], -r[5], -r[8]).
            val lookEast = -r[2].toDouble()
            val lookNorth = -r[5].toDouble()
            val lookUp = -r[8].toDouble()

            // Device right (+X_device) in world ENU is column0 = (r[0], r[3], r[6])
            val rightEast = r[0].toDouble()
            val rightNorth = r[3].toDouble()
            val rightUp = r[6].toDouble()

            // Device up (+Y_device) in world ENU is column1 = (r[1], r[4], r[7])
            val upUp = r[7].toDouble()

            val magneticAzDeg = GeoMath.normalizeAngle360(GeoMath.toDegrees(atan2(lookEast, lookNorth)))
            val pitchDeg = GeoMath.toDegrees(asin(lookUp.coerceIn(-1.0, 1.0)))

            // Roll around camera look axis (0 when portrait top edge points toward zenith)
            val azRad = GeoMath.toRadians(magneticAzDeg)
            val pitchRad = GeoMath.toRadians(pitchDeg)
            val baseRightE = cos(azRad)
            val baseRightN = -sin(azRad)
            val baseUpE = -sin(pitchRad) * sin(azRad)
            val baseUpN = -sin(pitchRad) * cos(azRad)
            val baseUpU = cos(pitchRad)

            val dotRightWithBaseRight = rightEast * baseRightE + rightNorth * baseRightN
            val dotRightWithBaseUp = rightEast * baseUpE + rightNorth * baseUpN + rightUp * baseUpU
            val rawRollDeg = if (abs(pitchDeg) > 85.0) {
                GeoMath.toDegrees(atan2(-rightUp, upUp))
            } else {
                GeoMath.toDegrees(atan2(dotRightWithBaseUp, dotRightWithBaseRight))
            }

            val decl = computeDeclination(nowMs)
            val cal = calibrationProvider()
            val trueAz = GeoMath.normalizeAngle360(magneticAzDeg + decl + cal.azimuthOffsetDeg)
            val truePitch = (pitchDeg + cal.pitchOffsetDeg).coerceIn(-90.0, 90.0)

            if (!initialized) {
                smoothAz = trueAz
                smoothPitch = truePitch
                smoothRoll = rawRollDeg
                initialized = true
            } else {
                val dAz = GeoMath.normalizeAngleSigned180(trueAz - smoothAz)
                val dPitch = truePitch - smoothPitch
                val dRoll = GeoMath.normalizeAngleSigned180(rawRollDeg - smoothRoll)

                // Adaptive Kalman-like gain: snappy during fast panning, silky smooth when locked on
                val motionMag = abs(dAz) + abs(dPitch)
                val alpha = when {
                    motionMag > 8.0 -> 0.48
                    motionMag > 2.0 -> 0.24
                    else -> 0.11
                }
                smoothAz = GeoMath.normalizeAngle360(smoothAz + dAz * alpha)
                smoothPitch = (smoothPitch + dPitch * alpha).coerceIn(-90.0, 90.0)
                smoothRoll = GeoMath.normalizeAngleSigned180(smoothRoll + dRoll * alpha)
            }

            trySend(
                DeviceOrientation(
                    azimuthDeg = smoothAz,
                    pitchDeg = smoothPitch,
                    rollDeg = smoothRoll,
                    compassAccuracy = lastAccuracy,
                    timestampMs = nowMs,
                ),
            )
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val nowMs = System.currentTimeMillis()
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                        emitFromRotationMatrix(rotationMatrix, nowMs)
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        System.arraycopy(event.values, 0, accelValues, 0, 3)
                        hasAccel = true
                        if (hasMag && SensorManager.getRotationMatrix(rotationMatrix, null, accelValues, magValues)) {
                            emitFromRotationMatrix(rotationMatrix, nowMs)
                        }
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        System.arraycopy(event.values, 0, magValues, 0, 3)
                        hasMag = true
                        lastAccuracy = event.accuracy
                        if (hasAccel && SensorManager.getRotationMatrix(rotationMatrix, null, accelValues, magValues)) {
                            emitFromRotationMatrix(rotationMatrix, nowMs)
                        }
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
                if (sensor?.type == Sensor.TYPE_MAGNETIC_FIELD || sensor?.type == Sensor.TYPE_ROTATION_VECTOR) {
                    lastAccuracy = accuracy
                }
            }
        }

        if (rotationSensor != null) {
            sensorManager.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_GAME)
        } else {
            if (accelSensor != null) {
                sensorManager.registerListener(listener, accelSensor, SensorManager.SENSOR_DELAY_GAME)
            }
            if (magSensor != null) {
                sensorManager.registerListener(listener, magSensor, SensorManager.SENSOR_DELAY_GAME)
            }
        }

        awaitClose {
            sensorManager.unregisterListener(listener)
        }
    }
}

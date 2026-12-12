package it.uniroma1.edgelens.data.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import it.uniroma1.edgelens.domain.DeviceOrientation
import it.uniroma1.edgelens.domain.OrientationMath
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlin.math.sqrt

/**
 * MEMS sensors -> device orientation.
 *
 *  - TYPE_ROTATION_VECTOR (virtual sensor, fusion of acc+gyro+mag) -> yaw/pitch/roll
 *    fallback: accelerometer + magnetometer with getRotationMatrix (TRIAD)
 *  - Accelerometer + gyroscope -> our own complementary filter for the pitch
 *    (shown next to the fused value to compare the two estimates)
 *  - Accelerometer magnitude variance + gyro norm -> "steady" flag (good moment to shoot)
 */
class OrientationRepository(context: Context) {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    val hasRotationVector: Boolean get() = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null

    fun orientation(): Flow<DeviceOrientation> = callbackFlow {
        val rotationVector = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val gyroscope = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        val magnetometer = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

        val listener = object : SensorEventListener {
            private val rotation = FloatArray(9)
            private val angles = FloatArray(3)
            private val gravity = FloatArray(3)
            private val geomagnetic = FloatArray(3)
            private var hasGravity = false
            private var hasMag = false
            private var heading = 0f
            private var cfPitch = 0f
            private var lastGyroNs = 0L
            private var gyroNorm = 0f
            private val accWindow = ArrayDeque<Float>()
            private var state = DeviceOrientation()

            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotation, event.values)
                        emitAngles()
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        // low-pass to isolate gravity for TRIAD and the accelerometer pitch
                        for (i in 0..2) gravity[i] = if (hasGravity) OrientationMath.lowPass(gravity[i], event.values[i], 0.2f) else event.values[i]
                        hasGravity = true
                        val mag = OrientationMath.magnitude(event.values[0], event.values[1], event.values[2])
                        accWindow.addLast(mag)
                        if (accWindow.size > 25) accWindow.removeFirst()
                        if (rotationVector == null && hasMag &&
                            SensorManager.getRotationMatrix(rotation, null, gravity, geomagnetic)
                        ) emitAngles()
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        System.arraycopy(event.values, 0, geomagnetic, 0, 3)
                        hasMag = true
                    }
                    Sensor.TYPE_GYROSCOPE -> {
                        val x = event.values[0]; val y = event.values[1]; val z = event.values[2]
                        gyroNorm = sqrt(x * x + y * y + z * z)
                        if (lastGyroNs != 0L && hasGravity) {
                            val dt = (event.timestamp - lastGyroNs) / 1e9f
                            val accPitch = OrientationMath.pitchFromAccelerometer(gravity[1], gravity[2])
                            // theta = atan2(-ay, az) decreases when omega_x > 0, hence the minus sign
                            cfPitch = OrientationMath.complementary(cfPitch, -OrientationMath.toDegrees(x), dt, accPitch)
                        }
                        lastGyroNs = event.timestamp
                    }
                }
            }

            private fun emitAngles() {
                SensorManager.getOrientation(rotation, angles)
                val rawHeading = OrientationMath.normalize360(OrientationMath.toDegrees(angles[0]))
                heading = OrientationMath.lowPassAngle(heading, rawHeading, 0.25f)
                val mean = if (accWindow.isEmpty()) 9.81f else accWindow.average().toFloat()
                val std = if (accWindow.size < 2) 0f else sqrt(accWindow.map { (it - mean) * (it - mean) }.average().toFloat())
                state = DeviceOrientation(
                    headingDeg = heading,
                    pitchDeg = OrientationMath.toDegrees(angles[1]),
                    rollDeg = OrientationMath.toDegrees(angles[2]),
                    pitchComplementaryDeg = cfPitch,
                    accelerationMagnitude = mean,
                    isSteady = std < 0.35f && gyroNorm < 0.35f,
                )
                trySend(state)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val delay = SensorManager.SENSOR_DELAY_UI
        rotationVector?.let { sensorManager.registerListener(listener, it, delay) }
        accelerometer?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
        gyroscope?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
        if (rotationVector == null) magnetometer?.let { sensorManager.registerListener(listener, it, delay) }

        awaitClose { sensorManager.unregisterListener(listener) }
    }
}

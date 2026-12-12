package it.uniroma1.edgelens.domain

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure orientation math (no Android dependencies -> unit tested).
 * Conventions from the course slides: device X right, Y top, Z out of screen;
 * heading clockwise from North (CW+).
 */
object OrientationMath {

    fun toDegrees(rad: Float): Float = (rad * 180.0 / PI).toFloat()

    /** Normalise any angle to [0, 360). */
    fun normalize360(deg: Float): Float {
        val r = deg % 360f
        return if (r < 0) r + 360f else r
    }

    /** Heading from the horizontal magnetic field (phone flat): atan2(-Bx, By). */
    fun headingFromMagnetometer(bx: Float, by: Float): Float =
        normalize360(toDegrees(atan2(-bx, by)))

    /** Pitch from accelerometer at rest: theta = atan2(-ay, az). */
    fun pitchFromAccelerometer(ay: Float, az: Float): Float = toDegrees(atan2(-ay, az))

    fun magnitude(x: Float, y: Float, z: Float): Float = sqrt(x * x + y * y + z * z)

    /**
     * Complementary filter: high-pass the integrated gyroscope (removes drift),
     * low-pass the accelerometer (removes vibrations).
     * theta_n = alpha (theta_{n-1} + omega dt) + (1 - alpha) theta_acc
     */
    fun complementary(previousDeg: Float, gyroRateDegPerS: Float, dtS: Float, accPitchDeg: Float, alpha: Float = 0.98f): Float =
        alpha * (previousDeg + gyroRateDegPerS * dtS) + (1 - alpha) * accPitchDeg

    /** Exponential low-pass filter on a scalar. */
    fun lowPass(previous: Float, current: Float, alpha: Float): Float = previous + alpha * (current - previous)

    /**
     * Low-pass filter for angles in degrees that handles the 359 -> 0 wrap
     * (filters sin/cos instead of the raw angle).
     */
    fun lowPassAngle(previousDeg: Float, currentDeg: Float, alpha: Float): Float {
        val p = Math.toRadians(previousDeg.toDouble())
        val c = Math.toRadians(currentDeg.toDouble())
        val s = sin(p) + alpha * (sin(c) - sin(p))
        val co = cos(p) + alpha * (cos(c) - cos(p))
        return normalize360(Math.toDegrees(atan2(s, co)).toFloat())
    }

    /**
     * Unwrapping: turns 359 -> 0 -> 1 into 359 -> 360 -> 361 so that an animated
     * compass rose never spins the long way round.
     */
    fun unwrap(previousContinuous: Float, newHeading: Float): Float {
        val prevWrapped = normalize360(previousContinuous)
        var delta = newHeading - prevWrapped
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        return previousContinuous + delta
    }

    /** Slope in percent for an inclination angle: 100 * tan(angle). */
    fun slopePercent(angleDeg: Float): Float = (100.0 * tan(Math.toRadians(angleDeg.toDouble()))).toFloat()

    /** 8-point compass direction for a heading. */
    fun cardinal(headingDeg: Float): String {
        val dirs = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        return dirs[((normalize360(headingDeg) + 22.5f) / 45f).toInt() % 8]
    }
}

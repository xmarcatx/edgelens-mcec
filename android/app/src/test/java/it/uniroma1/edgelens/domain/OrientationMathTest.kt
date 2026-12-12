package it.uniroma1.edgelens.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class OrientationMathTest {
    private val eps = 0.01f

    @Test fun normalize360_wrapsNegativeAndLargeAngles() {
        assertEquals(350f, OrientationMath.normalize360(-10f), eps)
        assertEquals(10f, OrientationMath.normalize360(370f), eps)
        assertEquals(0f, OrientationMath.normalize360(360f), eps)
    }

    @Test fun heading_fromMagnetometer_matchesSlideExample() {
        // slides: Bx = 13.90, By = -34.26 -> atan2(-Bx, By) = -158 deg -> 202 deg
        assertEquals(202f, OrientationMath.headingFromMagnetometer(13.90f, -34.26f), 0.5f)
        assertEquals(0f, OrientationMath.headingFromMagnetometer(0f, 30f), eps) // field along +Y: facing North
    }

    @Test fun pitch_fromAccelerometer() {
        assertEquals(0f, OrientationMath.pitchFromAccelerometer(0f, 9.81f), eps)          // flat
        assertEquals(-90f, OrientationMath.pitchFromAccelerometer(9.81f, 0f), eps)        // upright
        assertEquals(-45f, OrientationMath.pitchFromAccelerometer(6.937f, 6.937f), 0.1f)
    }

    @Test fun magnitude_atRest_isGravity() {
        // slides: (0.04, 7.50, 6.35) -> ~9.83
        assertEquals(9.83f, OrientationMath.magnitude(0.04f, 7.50f, 6.35f), 0.01f)
    }

    @Test fun complementaryFilter_convergesToAccelerometerWithoutRotation() {
        var theta = 0f
        repeat(500) { theta = OrientationMath.complementary(theta, 0f, 0.01f, 30f) }
        assertEquals(30f, theta, 0.1f)
    }

    @Test fun complementaryFilter_followsGyroShortTerm() {
        // slides: 30 deg/s at 100 Hz -> 0.3 deg per sample
        val theta = OrientationMath.complementary(10f, 30f, 0.01f, 10f, alpha = 1f)
        assertEquals(10.3f, theta, eps)
    }

    @Test fun unwrap_avoidsJumpAcrossNorth() {
        var c = 359f
        c = OrientationMath.unwrap(c, 0f); assertEquals(360f, c, eps)
        c = OrientationMath.unwrap(c, 1f); assertEquals(361f, c, eps)
        c = OrientationMath.unwrap(c, 359f); assertEquals(359f, c, eps)
    }

    @Test fun lowPassAngle_handlesWrap() {
        val r = OrientationMath.lowPassAngle(350f, 10f, 0.5f)
        assertEquals(0f, if (r > 180) r - 360 else r, 0.5f)
    }

    @Test fun slope_fourPercentIsAbout2point3Degrees() {
        assertEquals(4f, OrientationMath.slopePercent(2.29f), 0.05f)
    }

    @Test fun cardinal_directions() {
        assertEquals("N", OrientationMath.cardinal(0f))
        assertEquals("E", OrientationMath.cardinal(90f))
        assertEquals("SW", OrientationMath.cardinal(225f))
        assertEquals("N", OrientationMath.cardinal(350f))
    }
}

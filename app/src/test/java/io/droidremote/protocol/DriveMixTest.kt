package io.droidremote.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveMixTest {
    private fun w(x: Float, y: Float, digital: Boolean = false, turn: Float = 0.45f) = DriveMix.arcade(x, y, turn, 0.08f, digital)

    @Test fun aSlightNudgeSidewaysDoesNotSpin() {
        // used to put both wheels at start power, opposite ways
        assertEquals(DriveMix.Wheels(0f, 0f), w(0.07f, 0f))
        // driving forward, a little sideways drift stays straight
        val fwd = w(0.15f, 0.9f)
        assertEquals(fwd.left, fwd.right, 1e-6f)
        assertTrue(fwd.left > 0.8f)
    }

    @Test fun turningIsScaled() {
        val spin = w(1f, 0f)
        assertEquals(0.45f, spin.left, 1e-4f)
        assertEquals(-0.45f, spin.right, 1e-4f)
        // full forward and full right: an arc, the inner wheel slower but still forward
        val arc = w(1f, 1f)
        assertEquals(1f, arc.left, 1e-4f)
        assertTrue(arc.right > 0.3f && arc.right < 0.45f)
    }

    @Test fun digitalIsEightButtons() {
        // under the threshold nothing happens, however far past the deadzone
        assertEquals(DriveMix.Wheels(0f, 0f), w(0f, 0.3f, digital = true))
        // past it, one speed whatever the push
        assertEquals(w(0f, 0.4f, digital = true), w(0f, 1f, digital = true))
        assertEquals(DriveMix.Wheels(1f, 1f), w(0.05f, 0.5f, digital = true))
        assertEquals(DriveMix.Wheels(-1f, -1f), w(0f, -0.6f, digital = true))
        val spin = w(-0.7f, 0.1f, digital = true)
        assertEquals(-0.45f, spin.left, 1e-4f); assertEquals(0.45f, spin.right, 1e-4f)
    }

    @Test fun proportionalStartsJustPastTheDeadzone() {
        val near = w(0f, 0.1f)
        assertTrue(near.left > 0f && near.left < 0.05f)
        assertEquals(1f, w(0f, 1f).left, 1e-4f)
    }

    @Test fun tankStick() {
        assertEquals(0f, DriveMix.tank(0.05f), 0f)
        assertEquals(1f, DriveMix.tank(-0.5f, digital = true) * -1f, 0f)
        assertEquals(0f, DriveMix.tank(0.3f, digital = true), 0f)
    }

    @Test fun calibrationIgnoresATap() {
        // a quick tap used to save start power 40, where the motors stall and hum
        assertEquals(null, Calibrate.result(Calibrate.FROM))
        assertEquals(null, Calibrate.result(Calibrate.FROM + 3 * Calibrate.STEP))
        // a real hold backs off a little for reaction time
        assertEquals(111, Calibrate.result(120))
        assertEquals(246, Calibrate.result(255))
    }
}

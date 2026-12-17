package io.droidremote.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveMixTest {
    private fun w(x: Float, y: Float, digital: Boolean = false, turn: Float = 0.45f) = DriveMix.arcade(x, y, turn, 0.08f, digital)

    @Test fun aSlightNudgeSidewaysDoesNotSpin() {
        // used to put both wheels at start power, opposite ways
        assertEquals(DriveMix.Wheels(0f, 0f), w(0.07f, 0f))
        // driving forward, a little sideways drift stays straight
        val fwd = w(0.1f, 0.9f)
        assertEquals(fwd.left, fwd.right, 1e-6f)
        assertTrue(fwd.left > 0.8f)
        assertFalse(fwd.arc)
    }

    @Test fun turningOnTheSpotIsScaled() {
        val spin = w(1f, 0f)
        assertEquals(0.45f, spin.left, 1e-4f)
        assertEquals(-0.45f, spin.right, 1e-4f)
        assertFalse(spin.arc)
    }

    @Test fun steeringWhileDrivingSlowsTheInsideWheel() {
        // full forward and full right: the outside wheel keeps its speed, the inside one drops to 30% of it
        val arc = w(1f, 1f)
        assertTrue(arc.arc)
        assertEquals(1f, arc.left, 1e-4f)
        assertEquals(0.3f, arc.right, 1e-4f)
        // full forward and full left, as two sticks give it: the same, mirrored
        assertEquals(DriveMix.Wheels(arc.right, arc.left, true), w(-1f, 1f))
        // a slight lean steers a little, and more lean steers more
        val slight = w(0.3f, 1f); val more = w(0.6f, 1f)
        assertTrue(slight.right < slight.left && more.right < slight.right && more.right > arc.right)
        // in reverse, pushing right still swings the nose clockwise, so the left wheel is the slow one
        val back = w(1f, -1f)
        assertEquals(-1f, back.right, 1e-4f)
        assertEquals(-0.3f, back.left, 1e-4f)
        // the sharpness is its own setting, apart from the turn on the spot
        assertEquals(0.6f, DriveMix.arcade(1f, 1f, 0.45f, 0.08f, false, 0.4f).right, 1e-4f)
        assertEquals(1f, DriveMix.arcade(1f, 1f, 0.45f, 0.08f, false, 0f).right, 1e-4f)
    }

    @Test fun theInsideWheelStopsRatherThanStall() {
        // start power 120, top speed 228: 30% of the outside wheel is 68, under start power, so it stops
        assertEquals(228 to 0, DriveMix.speeds(w(1f, 1f), 120, 228))
        assertEquals(0 to 228, DriveMix.speeds(w(-1f, 1f), 120, 228))
        assertEquals(0 to -228, DriveMix.speeds(w(1f, -1f), 120, 228))
        // a gentler setting keeps it turning: 60% of 228
        assertEquals(228 to 137, DriveMix.speeds(DriveMix.arcade(1f, 1f, 0.45f, 0.08f, false, 0.4f), 120, 228))
        // straight and on the spot map as they always did
        assertEquals(228 to 228, DriveMix.speeds(w(0f, 1f), 120, 228))
        assertEquals(169 to -169, DriveMix.speeds(w(1f, 0f), 120, 228))
        // the old mixing left the inside wheel at 161 of 228 here, which is why it barely turned
        val (outer, inner) = DriveMix.speeds(w(1f, 1f, digital = true), 120, 228)
        assertTrue(outer == 228 && inner < 161)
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

    @Test fun calibrationIgnoresATap() {
        // a quick tap used to save start power 40, where the motors stall and hum
        assertEquals(null, Calibrate.result(Calibrate.FROM))
        assertEquals(null, Calibrate.result(Calibrate.FROM + 3 * Calibrate.STEP))
        // a real hold backs off a little for reaction time
        assertEquals(111, Calibrate.result(120))
        assertEquals(246, Calibrate.result(255))
    }
}

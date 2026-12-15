package io.droidremote.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedCurveTest {
    @Test fun deadzoneIsZero() {
        assertEquals(0, SpeedCurve.map(0f, 120, 200))
        assertEquals(0, SpeedCurve.map(0.05f, 120, 200))
        assertEquals(0, SpeedCurve.map(-0.07f, 120, 200))
    }

    @Test fun firstMovementStartsAtStartPower() {
        val just = SpeedCurve.map(0.09f, 120, 200)
        assertTrue("got $just", just in 120..122)
        assertEquals(-SpeedCurve.map(0.09f, 120, 200), SpeedCurve.map(-0.09f, 120, 200))
    }

    @Test fun fullStickIsTop() {
        assertEquals(200, SpeedCurve.map(1f, 120, 200))
        assertEquals(-200, SpeedCurve.map(-1f, 120, 200))
    }

    @Test fun monotonicAcrossRange() {
        var last = 0
        for (i in 9..100) {
            val v = SpeedCurve.map(i / 100f, 120, 230)
            assertTrue("not monotonic at $i", v >= last)
            last = v
        }
    }

    @Test fun topBelowStartClampsToStart() = assertEquals(150, SpeedCurve.map(0.5f, 150, 100))

    @Test fun floorRaisesSlowRoutineSpeeds() {
        assertEquals(0, SpeedCurve.floor(0, 120))
        assertEquals(120, SpeedCurve.floor(60, 120))
        assertEquals(-120, SpeedCurve.floor(-60, 120))
        assertEquals(200, SpeedCurve.floor(200, 120))
    }

    @Test fun customDeadzone() {
        assertEquals(0, SpeedCurve.map(0.25f, 120, 200, deadzone = 0.3f))
        assertTrue(SpeedCurve.map(0.31f, 120, 200, deadzone = 0.3f) in 120..122)
        assertTrue(SpeedCurve.map(0.01f, 120, 200, deadzone = 0f) >= 120)
    }

    @Test fun expoShapesMidStick() {
        val linear = SpeedCurve.map(0.54f, 100, 200, deadzone = 0.08f, expo = 0f)
        val squared = SpeedCurve.map(0.54f, 100, 200, deadzone = 0.08f, expo = 1f)
        assertEquals(150, linear)
        assertEquals(125, squared)
        assertEquals(200, SpeedCurve.map(1f, 100, 200, expo = 1f))
    }

    @Test fun everyTopSettingChangesFullStick() {
        // The old scale (255 x slider) gave the same speed for every setting below start power.
        val start = 160
        val outs = (0..10).map { SpeedCurve.map(1f, start, SpeedCurve.top(start, it / 10f)) }
        assertEquals(start, outs.first())
        assertEquals(255, outs.last())
        assertEquals(outs.distinct(), outs)
        assertEquals(outs.sorted(), outs)
    }

    @Test fun oldTopSettingKeepsItsSpeed() {
        val start = 120
        val p = SpeedCurve.migrateTop(0.8f, start)
        assertEquals(204, SpeedCurve.top(start, p))
        assertEquals(0f, SpeedCurve.migrateTop(0.3f, start), 0f) // was below start power, so it ran at start power
        assertEquals(1f, SpeedCurve.migrateTop(1f, start), 0f)
    }

    @Test fun routinesAreCapped() {
        assertEquals(180, SpeedCurve.cap(255, 180))
        assertEquals(-180, SpeedCurve.cap(-255, 180))
        assertEquals(100, SpeedCurve.cap(100, 180))
    }
}

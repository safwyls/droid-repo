package io.droidremote.roster

import io.droidremote.protocol.RUnitLed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DomeLightsTest {
    @Test fun defaultsFollowTheBitNamesExceptALt() {
        assertEquals(
            mapOf(RUnitLed.HEAD_LEFT to LightSpot.LEFT, RUnitLed.HEAD_MIDDLE to LightSpot.MID, RUnitLed.HEAD_RIGHT to LightSpot.RIGHT),
            DomeLights.defaults(DomeStyle.R2),
        )
        assertEquals(LightSpot.NONE, DomeLights.defaults(DomeStyle.ALT)[RUnitLed.HEAD_RIGHT])
    }

    @Test fun aCheckReplacesTheGuessForThatDomeOnly() {
        // say an R5 shows bit 1 in the middle and bit 2 not at all
        val checked = mapOf(DomeStyle.R5 to mapOf(RUnitLed.HEAD_LEFT to LightSpot.MID, RUnitLed.HEAD_MIDDLE to LightSpot.NONE, RUnitLed.HEAD_RIGHT to LightSpot.RIGHT))
        val r5 = DomeLights.spots(DomeStyle.R5, checked)
        assertEquals(LightSpot.MID, r5[RUnitLed.HEAD_LEFT])
        assertEquals(LightSpot.NONE, r5[RUnitLed.HEAD_MIDDLE])
        assertEquals(DomeLights.defaults(DomeStyle.R2), DomeLights.spots(DomeStyle.R2, checked))
    }

    @Test fun roundTripAndBadDataFallsBack() {
        val m = mapOf(
            DomeStyle.ALT to mapOf(RUnitLed.HEAD_LEFT to LightSpot.LEFT, RUnitLed.HEAD_MIDDLE to LightSpot.MID, RUnitLed.HEAD_RIGHT to LightSpot.NONE),
            DomeStyle.C_FLAT to mapOf(RUnitLed.HEAD_LEFT to LightSpot.RIGHT),
        )
        assertEquals(m, DomeLights.decode(DomeLights.encode(m)))
        assertTrue(DomeLights.decode("not json").isEmpty())
        assertTrue(DomeLights.decode(null).isEmpty())
        // unknown domes, bits and spots are dropped
        assertEquals(
            mapOf(DomeStyle.R0 to mapOf(1 to LightSpot.LEFT)),
            DomeLights.decode("""{"R0":{"1":"LEFT","8":"MID","2":"UP"},"R9":{"1":"LEFT"},"R6":{}}"""),
        )
    }
}

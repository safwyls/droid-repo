package io.droidremote.ui

import androidx.compose.ui.geometry.Offset
import io.droidremote.protocol.RUnitLed
import io.droidremote.roster.Accessory
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.DroidLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HitZoneTest {
    private val r = DroidBuild()

    @Test fun domeLightsWinOverTheDome() {
        assertEquals(DroidZone.LED_LEFT, hitZone(r, Offset(39f, 34.5f)))
        assertEquals(DroidZone.LED_RIGHT, hitZone(r, Offset(62f, 35f)))
        assertEquals(DroidZone.DOME_LEFT, hitZone(r, Offset(34f, 27f)))
        assertEquals(DroidZone.DOME_RIGHT, hitZone(r, Offset(66f, 27f)))
        assertEquals(DroidZone.BODY, hitZone(r, Offset(50f, 62f)))
        assertNull(hitZone(r, Offset(3f, 5f)))
    }

    @Test fun accessoriesOnlyWhenFitted() {
        val p = Offset(12f, 72f)
        assertNull(hitZone(r, p))
        val jets = r.toggle(Accessory.JETS)
        assertEquals(DroidZone.ACC_LEFT, hitZone(jets, p))
        assertEquals(DroidZone.ACC_RIGHT, hitZone(jets, Offset(88f, 72f)))
        assertEquals(RUnitLed.ACCESSORY_LEFT, DroidZone.ACC_LEFT.ledMask)
        assertEquals(zonesFor(r).size + 2, zonesFor(jets).size)
    }

    @Test fun bbHasOneHeadLight() {
        val bb = DroidBuild.defaultFor(DroidLine.BB)
        assertEquals(DroidZone.LED_MID, hitZone(bb, Offset(59.5f, 37f)))
        assertEquals(DroidZone.BODY, hitZone(bb, Offset(50f, 80f)))
        assertEquals(listOf(DroidZone.LED_MID, DroidZone.DOME_LEFT, DroidZone.DOME_RIGHT, DroidZone.BODY), zonesFor(bb))
    }
}

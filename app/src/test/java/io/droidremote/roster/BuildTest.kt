package io.droidremote.roster

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildTest {
    @Test fun lineFromDefaultChips() {
        assertEquals(DroidLine.R, DroidLine.fromPersonality(0x01))
        assertEquals(DroidLine.BB, DroidLine.fromPersonality(0x02))
        assertEquals(DroidLine.C, DroidLine.fromPersonality(0x0B))
        assertEquals(DroidLine.ALT, DroidLine.fromPersonality(0x0F))
        // colour chips fit R and BB, so they don't name a line
        assertNull(DroidLine.fromPersonality(0x03))
        assertEquals(DroidLine.R, DroidBuild.forPersonality(0x05).line)
    }

    @Test fun changingLineSwapsShapesKeepsPaint() {
        val b = DroidBuild(dome = Paint("purple", "gold")).toggle(Accessory.JETS)
        val c = b.withLine(DroidLine.C)
        assertEquals(DomeStyle.FLAT, c.domeStyle)
        assertEquals(CenterStyle.WHEEL, c.centerStyle)
        assertEquals(Paint("purple", "gold"), c.dome)
        assertTrue(Accessory.JETS in c.accessories)
        // BB has no legs to bolt jets to
        assertFalse(Accessory.JETS in b.withLine(DroidLine.BB).accessories)
    }

    @Test fun roundTrip() {
        val b = DroidBuild.defaultFor(DroidLine.ALT).copy(dome = Paint("black", "red"), panelColor = "rosegold")
            .toggle(Accessory.BLASTERS).toggle(Accessory.PANELS)
        assertEquals(b, BuildCodec.decode(BuildCodec.encode(b)))
    }

    @Test fun badFieldsFallBack() {
        val o = JSONObject("""{"line":"C","dome":{"main":"plaid","trim":"red"},"legStyle":"TENTACLE","accessories":["JETS","HOVER"],"panelColor":"x"}""")
        val b = BuildCodec.decode(o)!!
        val d = DroidBuild.defaultFor(DroidLine.C)
        assertEquals(DroidLine.C, b.line)
        assertEquals(Paint(d.dome.main, "red"), b.dome)
        assertEquals(d.legStyle, b.legStyle)
        assertEquals(setOf(Accessory.JETS), b.accessories)
        assertEquals(d.panelColor, b.panelColor)
        assertNull(BuildCodec.decode(null))
    }

    @Test fun rosterKeepsBuildAndOldRostersStillLoad() {
        val b = DroidBuild.defaultFor(DroidLine.C)
        val r = Roster().upsert(SavedDroid("AA:BB", "C1-7K", personality = 0x0B, build = b))
        assertEquals(b, RosterCodec.decode(RosterCodec.encode(r)).droids.single().build)
        val old = """{"version":1,"active":"AA:BB","droids":[{"address":"AA:BB","name":"R2","personality":2}]}"""
        val d = RosterCodec.decode(old).droids.single()
        assertNull(d.build)
        assertEquals(DroidLine.BB, d.buildOrGuess.line)
    }

    @Test fun unknownSwatchIsWhite() {
        assertEquals("white", PartColors["nope"].id)
    }
}

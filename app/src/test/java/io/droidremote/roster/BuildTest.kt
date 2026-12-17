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

    @Test fun eachLineStartsFromStockParts() {
        val c = DroidBuild.defaultFor(DroidLine.C)
        assertEquals("dome-c-orange", PartsCatalog.fitted(c, Slot.DOME)?.id)
        assertEquals("body-c-white", PartsCatalog.fitted(c, Slot.BODY)?.id)
        assertEquals("legs-c-white", PartsCatalog.fitted(c, Slot.LEGS)?.id)
        assertEquals(CenterStyle.WHEEL, c.centerStyle)
        assertEquals(CenterStyle.NONE, DroidBuild.defaultFor(DroidLine.ALT).centerStyle)
        assertEquals("dome-r2-blue", PartsCatalog.fitted(DroidBuild.defaultFor(DroidLine.R), Slot.DOME)?.id)
    }

    @Test fun changingLineKeepsAccessoriesThatFit() {
        val b = DroidBuild().toggle(Accessory.JETS).withAccent(Accessory.PANELS, "gold")
        val c = b.withLine(DroidLine.C)
        assertEquals(DomeStyle.C_FLAT, c.domeStyle)
        assertTrue(Accessory.JETS in c.accessories)
        assertEquals("gold", c.accent(Accessory.PANELS))
        // BB has no legs to bolt jets to
        assertFalse(Accessory.JETS in b.withLine(DroidLine.BB).accessories)
    }

    @Test fun piecesOfAnAccessoryCanDifferAndColoursCanBeMixed() {
        val b = DroidBuild().toggle(Accessory.DETAIL)
        assertEquals("red", b.pieceColor(Accessory.DETAIL, 1))
        assertFalse(b.mixed(Accessory.DETAIL))
        val two = b.withPieceColor(Accessory.DETAIL, 2, "blue")
        assertEquals("red", two.pieceColor(Accessory.DETAIL, 1))
        assertEquals("blue", two.pieceColor(Accessory.DETAIL, 2))
        assertTrue(two.mixed(Accessory.DETAIL))
        // survives a save, and a change of line
        assertEquals(two, BuildCodec.decode(BuildCodec.encode(two)))
        assertEquals("blue", two.withLine(DroidLine.C).pieceColor(Accessory.DETAIL, 2))
        // one colour for the lot wipes the differences, and leaves other accessories' pieces alone
        val panels = two.toggle(Accessory.PANELS).withPieceColor(Accessory.PANELS, 5, "gold")
        val flat = panels.withAccent(Accessory.DETAIL, "black")
        assertFalse(flat.mixed(Accessory.DETAIL))
        assertEquals("gold", flat.pieceColor(Accessory.PANELS, 5))

        // a hand-mixed colour is its own id, anywhere a colour goes
        val teal = PartColors.custom(0x12AB9F)
        assertEquals("#12AB9F", teal)
        assertTrue(PartColors.known(teal) && PartColors.custom(teal))
        assertFalse(PartColors.custom("#12ab9f") || PartColors.custom("#12AB9") || PartColors.known("plaid"))
        assertEquals(0xFF12AB9F, PartColors[teal].argb)
        assertEquals("Custom and white", Paint(teal, "white").words)
        val painted = flat.copy(dome = Paint(teal, "white")).withAccent(Accessory.DETAIL, teal).withPieceColor(Accessory.DETAIL, 1, teal)
        assertEquals(teal, painted.accent(Accessory.DETAIL))
        assertNull(PartsCatalog.fitted(painted, Slot.DOME))
        assertEquals(painted, BuildCodec.decode(BuildCodec.encode(painted)))
        // junk in a saved sheet is dropped: unknown pieces, unknown colours
        val o = BuildCodec.encode(painted).put("pieces", org.json.JSONObject("""{"detail-1":"plaid","detail-9":"red","panels-5":"gold"}"""))
        assertEquals(mapOf("panels-5" to "gold"), BuildCodec.decode(o)!!.pieceColors)
    }

    @Test fun catalogPartsAreUniqueAndUseKnownColours() {
        assertEquals(PartsCatalog.ALL.size, PartsCatalog.ALL.map { it.id }.toSet().size)
        assertEquals(PartsCatalog.ALL.size, PartsCatalog.ALL.map { it.slot to it.paint to it.dome to it.body to it.legs }.toSet().size)
        PartsCatalog.ALL.forEach { p ->
            listOf(p.paint.main, p.paint.trim, p.centerPaint.main, p.centerPaint.trim).forEach { assertTrue("${p.id} $it", PartColors.known(it)) }
        }
        Accessory.entries.forEach { a -> a.colors.forEach { assertTrue("$a $it", PartColors.known(it)) } }
        assertEquals(23, PartsCatalog.of(Slot.DOME, DroidLine.R).size)
        assertEquals(7, PartsCatalog.of(Slot.BODY, DroidLine.R).size)
        assertEquals(7, PartsCatalog.of(Slot.LEGS, DroidLine.R).size)
        assertEquals(10, PartsCatalog.of(Slot.DOME, DroidLine.BB).size)
        assertEquals(9, PartsCatalog.of(Slot.BODY, DroidLine.BB).size)
        assertEquals(0, PartsCatalog.of(Slot.LEGS, DroidLine.BB).size)
    }

    @Test fun fittingAPartReplacesOnlyItsSlot() {
        val b = DroidBuild()
        val r = PartsCatalog.apply(b, "dome-r6-red")
        assertEquals(DomeStyle.R6, r.domeStyle)
        assertEquals(b.body, r.body)
        assertEquals("dome-r6-red", PartsCatalog.fitted(r, Slot.DOME)?.id)
        // repainting by hand leaves the catalog
        assertNull(PartsCatalog.fitted(r.copy(dome = Paint("red", "gold")), Slot.DOME))
        assertEquals("R6 dome, red and white", PartsCatalog["dome-r6-red"]!!.name)
        assertEquals("R3 dome, clear over orange", PartsCatalog["dome-r3-orange"]!!.name)
    }

    @Test fun legSetsBringTheirCenterPiece() {
        val b = PartsCatalog.apply(DroidBuild(), "legs-c-blue")
        assertEquals(CenterStyle.WHEEL, b.centerStyle)
        assertEquals(Paint("gray", "black"), b.center)
        assertEquals(CenterStyle.LEG, PartsCatalog.apply(b, "legs-r-red").centerStyle)
    }

    @Test fun accentsOnlyTakeTheirOwnColours() {
        val b = DroidBuild().withAccent(Accessory.ARMS, "purple")
        assertEquals("gray", b.accent(Accessory.ARMS))
        assertEquals("orange", b.withAccent(Accessory.ARMS, "orange").accent(Accessory.ARMS))
    }

    @Test fun roundTrip() {
        val b = PartsCatalog.apply(DroidBuild.defaultFor(DroidLine.ALT), "dome-r3-black", "body-r-red")
            .toggle(Accessory.BLASTERS).toggle(Accessory.PANELS).toggle(Accessory.ARMS)
            .withAccent(Accessory.PANELS, "rosegold").withAccent(Accessory.ARMS, "orange")
        assertEquals(b, BuildCodec.decode(BuildCodec.encode(b)))
    }

    @Test fun badFieldsFallBack() {
        val o = JSONObject(
            """{"line":"C","dome":{"main":"plaid","trim":"red"},"legStyle":"TENTACLE","bodyStyle":"BLOB",
               "accessories":["JETS","HOVER"],"accents":{"ARMS":"plaid","HOVER":"red","DETAIL":"blue"}}""",
        )
        val b = BuildCodec.decode(o)!!
        val d = DroidBuild.defaultFor(DroidLine.C)
        assertEquals(DroidLine.C, b.line)
        assertEquals(Paint(d.dome.main, "red"), b.dome)
        assertEquals(d.legStyle, b.legStyle)
        assertEquals(d.bodyStyle, b.bodyStyle)
        assertEquals(setOf(Accessory.JETS), b.accessories)
        assertEquals(mapOf(Accessory.DETAIL to "blue"), b.accents)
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

    @Test fun toolsRoundTripAndStayOnAstromechs() {
        val b = DroidBuild().toggle(RTool.UTILITY_SAW).toggle(RTool.ARTICULATED_ARM).toggle(Accessory.ANTENNA)
        val back = BuildCodec.decode(BuildCodec.encode(b))!!
        assertEquals(setOf(RTool.UTILITY_SAW, RTool.ARTICULATED_ARM), back.tools)
        assertTrue(Accessory.ANTENNA in back.accessories)
        assertEquals(b.tools, b.withLine(DroidLine.C).tools)
        assertTrue(b.withLine(DroidLine.BB).tools.isEmpty())
        // three a side, each in its own spot
        assertEquals(3, RTool.entries.count { it.left })
        RTool.entries.groupBy { it.left }.values.forEach { side -> assertEquals(setOf(0, 1, 2), side.map { it.slot }.toSet()) }
    }

    @Test fun jetsAndBlastersShareThePort() {
        val jets = DroidBuild().toggle(Accessory.DETAIL).toggle(Accessory.JETS)
        val blasters = jets.toggle(Accessory.BLASTERS)
        assertEquals(setOf(Accessory.DETAIL, Accessory.BLASTERS), blasters.accessories)
        assertEquals(setOf(Accessory.DETAIL), blasters.toggle(Accessory.BLASTERS).accessories)
        // anything else leaves the port alone
        assertEquals(setOf(Accessory.DETAIL, Accessory.BLASTERS, Accessory.TOW_CABLE), blasters.toggle(Accessory.TOW_CABLE).accessories)
        // a saved build with both keeps the jets
        val both = BuildCodec.encode(DroidBuild()).put("accessories", org.json.JSONArray(listOf("JETS", "BLASTERS")))
        assertEquals(setOf(Accessory.JETS), BuildCodec.decode(both)!!.accessories)
    }

    @Test fun bbUnitsTakeBbPartsOnly() {
        val bb = DroidBuild.defaultFor(DroidLine.BB)
        assertTrue(bb.domeStyle.bb && bb.bodyStyle.bb)
        assertTrue(PartsCatalog.of(Slot.DOME, DroidLine.BB).all { it.bb })
        assertTrue(PartsCatalog.of(Slot.BODY, DroidLine.R).none { it.bb })
        // a BB sheet saved before BB shapes existed comes back as the stock BB unit
        val old = BuildCodec.encode(bb).put("domeStyle", "R2").put("bodyStyle", "R").put("dome", org.json.JSONObject("{\"main\":\"white\",\"trim\":\"orange\"}"))
        val back = BuildCodec.decode(old)!!
        assertEquals(bb.domeStyle, back.domeStyle); assertEquals(bb.dome, back.dome); assertEquals(bb.bodyStyle, back.bodyStyle)
        // and an astromech can't keep a BB part
        assertFalse(BuildCodec.decode(BuildCodec.encode(DroidBuild()).put("domeStyle", "BB_ROUND"))!!.domeStyle.bb)
        // every BB part has its own colours, so no two look alike to the catalog
        PartsCatalog.ALL.filter { it.bb }.groupBy { Triple(it.slot, it.dome to it.body, it.paint) }.values.forEach { assertEquals(1, it.size) }
    }
}

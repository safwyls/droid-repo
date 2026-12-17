package io.droidremote.art

import io.droidremote.roster.Accessory
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.DroidLine
import io.droidremote.roster.PartsCatalog
import io.droidremote.roster.RTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** Puts droids together from the bundled drawings themselves. */
class AssemblyTest {
    private val dir = File("src/main/assets/part-art")
    private val marks: Map<String, ArtMarks> = dir.listFiles { f -> f.name.endsWith(".svg") }!!
        .associate { it.nameWithoutExtension.lowercase() to ArtMarks.parse(it.readText())!! }

    private fun find(key: ArtKey, id: String?): Pair<ArtKey, ArtMarks>? =
        (id?.let { marks[it] } ?: key.names.firstNotNullOfOrNull { marks[it.lowercase()] })?.let { key to it }

    private fun scene(b: DroidBuild) = Assembly.build(b, ::find) { it.second }!!

    @Test fun everyShapeShips() {
        val missing = ArtKey.entries.filter { k -> k.names.none { it.lowercase() in marks } }
        assertEquals(emptyList<ArtKey>(), missing)
        assertTrue("dome-alt-clear" in marks)
    }

    @Test fun everyCatalogDroidStandsOnTheGround() {
        for (line in listOf(DroidLine.R, DroidLine.C, DroidLine.ALT)) {
            val s = scene(DroidBuild.defaultFor(line))
            // legs and center pieces touch the ground; only the outline's stroke and the frame's padding
            // reach past it
            assertEquals(0f, s.bounds.bottom, 4.5f)
            assertTrue("$line dome above body", s.dome.bottom <= s.body.top + 4f)
            // symmetric about the centre line
            assertEquals(0f, (s.body.left + s.body.right) / 2f, 1f)
        }
    }

    @Test fun rLegsReachTheBodyTop() {
        // the R leg's shoulder tab on the body's bump puts the leg's top level with the body's
        val s = scene(DroidBuild())
        val leg = s.pieces.first { it.key == ArtKey.LEG_R && !it.mirror }.rect(marks["r-leg"]!!)
        val body = marks["r-body"]!!
        val bodyTop = body.mount("dome").bottom + s.pieces.first { it.key == ArtKey.BODY_R }.dy
        assertTrue("leg top ${leg.top} body top $bodyTop", abs(leg.top - bodyTop) < 15f)
        // the leg's shoulder tab lands on the body's bump
        val tab = s.pieces.first { it.key == ArtKey.LEG_R && !it.mirror }.place(marks["r-leg"]!!.mount("body"))
        assertEquals(body.mount("legs").left + s.pieces.first { it.key == ArtKey.BODY_R }.dx, tab.left, 0.5f)
    }

    @Test fun mixedPartsStillJoin() {
        // an A-LT dome on an R body and legs, the owner's R9-S3
        val b = PartsCatalog.apply(DroidBuild(), "dome-alt-white")
        val s = scene(b)
        // the dome's frame runs a little past its seat
        assertEquals(s.body.top, s.dome.bottom, 4f)
        val clear = scene(PartsCatalog.apply(DroidBuild(), "dome-alt-clear"))
        assertNotNull(clear.pieces.firstOrNull { it.item.second === marks["dome-alt-clear"] })
    }

    @Test fun jetsAndBlastersPlugIntoTheLeg() {
        for ((acc, key, name) in listOf(Triple(Accessory.JETS, ArtKey.JET, "jet"), Triple(Accessory.BLASTERS, ArtKey.BLASTER, "blaster"))) {
            val s = scene(DroidBuild().toggle(acc))
            val leg = s.pieces.first { it.key == ArtKey.LEG_R && !it.mirror }
            val edge = leg.place(marks["r-leg"]!!.mount("acc")).left
            val piece = s.pieces.first { it.key == key && !it.mirror }
            // the plug goes in whole: it starts at the leg's outer edge and ends inside the leg
            val plug = marks[name]!!.mount("leg")
            assertTrue("$name plug has a length", plug.width >= 10f)
            assertEquals(edge, plug.left + piece.dx, 0.5f)
            assertTrue(piece.place(plug).right > edge + plug.width * 0.8f)
            // the leg is drawn over it, so the plug doesn't show
            assertTrue(s.pieces.indexOf(piece) < s.pieces.indexOf(leg))
            // it leans in at the top: turned about the plug, the top of the drawing ends nearer the leg than its foot
            assertEquals(Assembly.ACC_LEAN, piece.turn, 0f)
            assertEquals(edge, piece.pivot.x, 0.5f)
            val upright = piece.copy(turn = 0f).rect(marks[name]!!)
            assertTrue(piece.rect(marks[name]!!).left < upright.left)
            // the right one mirrors it
            val other = s.pieces.first { it.key == key && it.mirror }
            assertEquals(-piece.rect(marks[name]!!).left, other.rect(marks[name]!!).right, 0.01f)
        }
        // an unturned piece lands exactly where it's shifted to
        val plain = Placed("x", ArtKey.JET, null, "", 10f, 20f)
        assertEquals(androidx.compose.ui.geometry.Rect(10f, 20f, 14f, 26f), plain.place(androidx.compose.ui.geometry.Rect(0f, 0f, 4f, 6f)))
    }

    @Test fun accessoriesOnlyWhenFitted() {
        val plain = scene(DroidBuild())
        assertNull(plain.accLeft)
        assertTrue(plain.glows.isEmpty())
        val kit = scene(DroidBuild().toggle(Accessory.JETS).toggle(Accessory.TOW_CABLE))
        val left = kit.accLeft!!; val right = kit.accRight!!
        assertEquals(-left.left, right.right, 0.5f)
        assertTrue(left.right <= kit.body.left)
        assertEquals(2, kit.glows.size)
        assertTrue(kit.pieces.any { it.key == ArtKey.TOW })
        // the crate sits on the ground
        val tow = kit.pieces.first { it.key == ArtKey.TOW }
        assertEquals(0f, tow.place(marks["tow-cable"]!!.mount("ground")).bottom, 0.5f)
    }

    @Test fun toolsStandInTheFrontPanels() {
        val s = scene(DroidBuild().copy(tools = RTool.entries.toSet()))
        val tools = s.pieces.filter { it.key.name.startsWith("TOOL_") }
        assertEquals(6, tools.size)
        val body = marks["r-body"]!!
        val bdy = s.pieces.first { it.key == ArtKey.BODY_R }.dy
        tools.forEach { t -> assertEquals(body.mount("tools-left").bottom + bdy, t.place(t.item.second.mount("body")).bottom, 0.5f) }
    }

    @Test fun armsAndAntennaPlugIntoTheDome() {
        val s = scene(DroidBuild.defaultFor(DroidLine.C).toggle(Accessory.ARMS).toggle(Accessory.ANTENNA))
        val antenna = s.pieces.first { it.key == ArtKey.ANTENNA }
        assertTrue(antenna.rect(marks["c-antenna"]!!).bottom <= s.dome.top + 10f)
        assertEquals(2, s.pieces.count { it.key == ArtKey.ARM_LEFT || it.key == ArtKey.ARM_RIGHT })
    }

    @Test fun extenderCoversTheSkirt() {
        val s = scene(DroidBuild().toggle(Accessory.EXTENDER))
        val ext = s.pieces.indexOfFirst { it.key == ArtKey.EXTENDER }
        val body = s.pieces.indexOfFirst { it.key == ArtKey.BODY_R }
        assertTrue("drawn over the body", ext > body)
        val skirtTop = marks["r-body"]!!.mount("extender").top + s.pieces[body].dy
        assertEquals(skirtTop, s.pieces[ext].place(marks["extender"]!!.mount("body")).top, 0.5f)
    }

    @Test fun everyBbPartHasItsOwnDrawing() {
        // BB parts are drawn whole, so every catalog part needs its drawing: its own file or its shape's
        PartsCatalog.ALL.filter { it.bb }.forEach { p ->
            val key = if (p.slot == io.droidremote.roster.Slot.DOME) ArtKey.dome(p.dome) else ArtKey.body(p.body)
            val m = marks[p.id] ?: key.names.firstNotNullOf { marks[it.lowercase()] }
            assertEquals(p.id, p.paint.main to p.paint.trim, m.main to m.trim)
        }
    }

    @Test fun bbHeadSitsOnTheSphere() {
        for (head in listOf("dome-bb-round-white", "dome-bb-flat-black", "dome-bb-tall-amber")) {
            val s = scene(PartsCatalog.apply(DroidBuild.defaultFor(DroidLine.BB), head, "body-bb-plain-blue"))
            assertEquals(2, s.pieces.size)
            assertEquals(0f, s.bounds.bottom, 4.5f)
            // seated a little into the top of the sphere, centred over it
            assertTrue(head, s.dome.bottom > s.body.top && s.dome.bottom < s.body.top + 0.06f * s.body.height)
            assertEquals(0f, s.dome.center.x, 2f)
        }
    }

    @Test fun framingKeepsTheDroidOnTheGrid() {
        for (b in listOf(DroidBuild(), DroidBuild().toggle(Accessory.TOW_CABLE).copy(tools = RTool.entries.toSet()))) {
            val f = Framed.of(scene(b))
            val all = f.grid(f.scene.bounds)
            assertTrue(all.left >= 1.9f && all.right <= 98.1f && all.top >= 1.9f)
            assertEquals(Framed.GROUND, all.bottom, 0.6f)
        }
    }
}

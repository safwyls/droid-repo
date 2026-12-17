package io.droidremote.art

import androidx.compose.ui.geometry.Rect
import io.droidremote.roster.Accessory
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.PartsCatalog
import io.droidremote.roster.Slot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtSpecTest {
    private val dome = """
        <svg xmlns="http://www.w3.org/2000/svg" width="1200" height="800" viewBox="0 0 120 80" data-main="silver" data-trim="blue">
          <path class="body" fill="#ABABAB" d="M1 79V61a59 59 0 0 1 118 0V79Z"/>
          <rect class="accent" fill="#253CE9" x="1" y="67" width="118" height="5"/>
          <rect id="mount-body" x="1" y="79" width="118" height="1" fill="none"/>
        </svg>
    """.trimIndent()

    @Test fun namesMatchShapesAliasesAndColourways() {
        assertEquals(ArtKey.DOME_C_FLAT, ArtKey.forName("C-taper"))
        assertEquals(ArtKey.DOME_C_FLAT, ArtKey.forName("c-flat"))
        assertEquals(ArtKey.BODY_ALT, ArtKey.forName("AL7-body"))
        assertEquals(ArtKey.JET, ArtKey.forName("jet-left"))
        assertTrue(ArtKey.accepts("dome-r6-red"))
        assertTrue(ArtKey.accepts("tool-utility-saw"))
        assertFalse(ArtKey.accepts("R2-v1"))
        assertFalse(ArtKey.accepts("../../evil"))
        // every name is unique across keys
        val names = ArtKey.entries.flatMap { it.names.map(String::lowercase) }
        assertEquals(names.size, names.toSet().size)
    }

    @Test fun readsViewBoxMountsAndColourway() {
        val m = ArtMarks.parse(dome)!!
        assertEquals(Rect(0f, 0f, 120f, 80f), m.viewBox)
        assertEquals(Rect(1f, 79f, 119f, 80f), m.mount("body"))
        assertEquals("silver", m.main); assertEquals("blue", m.trim)
        // an unmarked joint falls back to an edge of the drawing
        assertEquals(Rect(0f, 0f, 120f, 0f), m.mount("dome"))
        assertNull(ArtMarks.parse("<svg xmlns=\"http://www.w3.org/2000/svg\"/>"))
    }

    @Test fun drawnColourwayNeedsNoCss() {
        val m = ArtMarks.parse(dome)!!
        assertEquals("", ArtPaint.css("silver", "blue", m))
        val red = ArtPaint.css("red", "white", m)
        assertTrue(red.contains(".body, .main { fill: #C8342A }"))
        assertTrue(red.contains(".accent, .trim { fill: #E9E4D8 }"))
        // a clear part's plastic takes its trim colour
        assertTrue(ArtPaint.css("clear", "orange").contains(".body, .main { fill: #E08A26 }"))
        // accessory colours apply even to the drawn colourway
        assertEquals(".detail { fill: #2F5EA6 } ", ArtPaint.css("silver", "blue", m, mapOf("detail" to "blue")))
    }

    @Test fun bodyExtrasFollowFittedAccessories() {
        val b = DroidBuild().toggle(Accessory.DETAIL).withAccent(Accessory.DETAIL, "black").toggle(Accessory.STRIPS)
        assertEquals(
            mapOf("detail" to "black", "detail-1" to "black", "detail-2" to "black", "strips" to "red"),
            ArtPaint.bodyExtras(b),
        )
        assertTrue(ArtPaint.bodyExtras(DroidBuild()).isEmpty())
        // one piece painted differently, in a colour mixed by hand
        val mixed = b.withPieceColor(Accessory.DETAIL, 2, "#12AB9F")
        assertEquals("black", ArtPaint.bodyExtras(mixed)["detail-1"])
        assertEquals("#12AB9F", ArtPaint.bodyExtras(mixed)["detail-2"])
        assertTrue(ArtPaint.css("#12AB9F", "white", extras = ArtPaint.bodyExtras(mixed)).contains(".detail-2 { fill: #12AB9F }"))
        assertTrue(ArtPaint.css("#12AB9F", "white").contains(".body, .main { fill: #12AB9F }"))
    }

    @Test fun theRBodyDrawsEachPieceOnItsOwn() {
        val svg = java.io.File("src/main/assets/part-art/R-body.svg").readText()
        Accessory.entries.filter { it.pieces.isNotEmpty() }.forEach { a ->
            a.pieces.indices.forEach { i -> assertEquals("${a.cls}-${i + 1}", 1, Regex("class=\"${a.cls}-${i + 1}\"").findAll(svg).count()) }
        }
    }

    @Test fun colourwayFilesWinOverShapeFiles() {
        val b = PartsCatalog.apply(DroidBuild(), "dome-r6-red")
        assertEquals(ArtKey.DOME_R6 to "dome-r6-red", artFor(b, Slot.DOME))
        assertEquals(ArtKey.DOME_R6 to null, artFor(b.copy(dome = b.dome.copy(trim = "gold")), Slot.DOME))
    }
}

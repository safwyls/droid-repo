package io.droidremote.art

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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
        <svg xmlns="http://www.w3.org/2000/svg" width="120" height="80" viewBox="0 0 120 80">
          <g id="body" fill="#fff"><path d="M1 79V61a59 59 0 0 1 118 0V79Z"/></g>
          <g id="accent" fill="#fff"><rect x="1" y="67" width="118" height="5"/></g>
          <circle id="led-left" cx="30" cy="50" r="4"/>
          <rect id="led-mid" x="56" y="46" width="8" height="8"/>
          <circle id='led-right' cx='90' cy='50' r='4'/>
        </svg>
    """.trimIndent()

    @Test fun namesMatchShapesAliasesAndColourways() {
        assertEquals(ArtKey.DOME_C_FLAT, ArtKey.forName("C-taper"))
        assertEquals(ArtKey.DOME_C_FLAT, ArtKey.forName("c-flat"))
        assertEquals(ArtKey.BODY_ALT, ArtKey.forName("AL7-body"))
        assertTrue(ArtKey.accepts("dome-r6-red"))
        assertFalse(ArtKey.accepts("R2-v1"))
        assertFalse(ArtKey.accepts("../../evil"))
        // every name is unique across keys
        val names = ArtKey.entries.flatMap { it.names.map(String::lowercase) }
        assertEquals(names.size, names.toSet().size)
    }

    @Test fun readsViewBoxAndMarkers() {
        val m = ArtMarks.parse(dome)!!
        assertEquals(Rect(0f, 0f, 120f, 80f), m.viewBox)
        assertEquals(Offset(30f, 50f), m.leds["led-left"])
        assertEquals(Offset(60f, 50f), m.leds["led-mid"])
        assertEquals(Offset(90f, 50f), m.leds["led-right"])
        assertNull(m.anchor)
        assertFalse(m.hasGlass)
        assertNull(ArtMarks.parse("<svg><g/></svg>"))
        assertEquals(Rect(0f, 0f, 40f, 20f), ArtMarks.parse("""<svg width="40px" height="20"></svg>""")!!.viewBox)
    }

    @Test fun domeSitsOnTheBodyAcrossItsWidth() {
        val m = ArtMarks.parse(dome)!!
        val vp = ArtLayout.viewport(m, ArtKey.DOME_R2.place)
        assertEquals(29f, vp.left, 1e-3f)
        assertEquals(71f, vp.right, 1e-3f)
        assertEquals(40f, vp.bottom, 1e-3f)
        assertEquals(Offset(39.5f, 29.5f), ArtLayout.toGrid(m, vp, Offset(30f, 50f)).let { Offset(Math.round(it.x * 10) / 10f, Math.round(it.y * 10) / 10f) })
    }

    @Test fun anchorPicksThePartThatFillsTheSlot() {
        // a body drawn with a dome ring above it: the anchor says where the body itself is
        val m = ArtMarks.parse("""<svg viewBox="0 0 100 200"><rect id="anchor" x="10" y="40" width="80" height="160"/></svg>""")!!
        val vp = ArtLayout.viewport(m, ArtKey.BODY_R.place)
        val s = 42f / 80f
        assertEquals(29f - 10f * s, vp.left, 1e-3f)
        assertEquals(92f, vp.top + 200f * s, 1e-3f)
        assertEquals(92f - 160f * s, ArtLayout.toGrid(m, vp, Offset(0f, 40f)).y, 1e-3f)
    }

    @Test fun legsFitToHeightAndCentre() {
        val m = ArtMarks.parse("""<svg viewBox="0 0 50 100"></svg>""")!!
        val vp = ArtLayout.viewport(m, ArtKey.LEG_R.place)
        assertEquals(44f, vp.top, 1e-3f)
        assertEquals(101.5f, vp.bottom, 1e-3f)
        assertEquals(25f, (vp.left + vp.right) / 2f, 1e-3f)
    }

    @Test fun cssPaintsBodyAndAccent() {
        val css = ArtPaint.css("red", "white")
        assertTrue(css.contains("#body, #main, .body, .main { fill: #C8342A }"))
        assertTrue(css.contains("#accent, #trim, .accent, .trim { fill: #E9E4D8 }"))
        assertFalse(css.contains("#glass"))
        // a clear dome shows its base colour under the glass
        val clear = ArtPaint.css("clear", "blue")
        assertTrue(clear.contains("#body, #main, .body, .main { fill: #2F5EA6 }"))
        assertTrue(clear.contains("#glass { opacity: 0.45 }"))
    }

    @Test fun colourwayFilesWinOverShapeFiles() {
        val b = PartsCatalog.apply(DroidBuild(), "dome-r6-red")
        assertEquals(ArtKey.DOME_R6 to "dome-r6-red", artFor(b, Slot.DOME))
        assertEquals(ArtKey.DOME_R6 to null, artFor(b.copy(dome = b.dome.copy(trim = "gold")), Slot.DOME))
    }
}

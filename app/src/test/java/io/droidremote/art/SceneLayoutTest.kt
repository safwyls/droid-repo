package io.droidremote.art

import io.droidremote.roster.DroidLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneLayoutTest {
    private val corridor = Backdrops.photo("corridor")!!

    @Test fun anInchInThePhotoMatchesAnInchOfTheDroid() {
        val l = photoLayout(corridor, 1448, 1086, 1000f, 900f, feetX = 500f, feetY = 820f, pxPerInch = 20f)
        assertEquals(20f, corridor.perInch * 1086 * l.zoom, 0.001f)
        // the floor point lands under the feet
        assertEquals(500f, corridor.anchorX * 1448 * l.zoom - l.left, 0.5f)
        assertEquals(820f, corridor.anchorY * 1086 * l.zoom - l.top, 0.5f)
    }

    @Test fun thePhotoAlwaysCoversTheView() {
        for (p in Backdrops.PHOTOS) for ((w, h) in listOf(1000f to 900f, 1200f to 600f, 600f to 1100f, 3000f to 400f)) for (inch in listOf(1f, 8f, 30f)) {
            val l = photoLayout(p, 1448, 1086, w, h, w / 2, h * 0.9f, inch)
            assertTrue(p.id, l.left >= 0 && l.top >= 0)
            assertTrue(p.id, 1448 * l.zoom - l.left >= w - 0.5f && 1086 * l.zoom - l.top >= h - 0.5f)
        }
    }

    @Test fun aTinyDroidCantShrinkThePhotoPastTheView() {
        val l = photoLayout(corridor, 1448, 1086, 1000f, 900f, 500f, 800f, pxPerInch = 0.5f)
        assertEquals(maxOf(1000f / 1448, 900f / 1086), l.zoom, 0.001f)
    }

    @Test fun realHeights() {
        assertEquals(42.9f, Backdrops.realInches(DroidLine.R), 0.01f)
        assertEquals(Backdrops.realInches(DroidLine.R), Backdrops.realInches(DroidLine.ALT), 0f)
        assertTrue(Backdrops.realInches(DroidLine.BB) < Backdrops.realInches(DroidLine.C))
    }

    @Test fun everyPhotoHasASensibleScale() {
        for (p in Backdrops.PHOTOS) {
            // a real astromech is between a fifth and two fifths of the picture's height where it stands
            assertTrue(p.id, Backdrops.realInches(DroidLine.R) * p.perInch in 0.2f..0.4f)
            assertTrue(p.id, p.anchorX in 0f..1f && p.anchorY in 0.5f..0.98f && p.viewX in 0f..1f)
        }
    }
}

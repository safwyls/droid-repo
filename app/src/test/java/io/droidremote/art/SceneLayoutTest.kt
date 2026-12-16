package io.droidremote.art

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneLayoutTest {
    private val corridor = Backdrops.photo("corridor")!!

    @Test fun anRUnitFillsItsShareStandingOnTheAnchor() {
        val l = sceneLayout(corridor, 1448, 750, 1000f, 900f)
        assertEquals(Backdrops.SCENE_SHARE, Backdrops.REF_INCHES * l.pxPerInch / 900f, 0.001f)
        // feet on the floor point, near the bottom with room under them
        assertEquals(corridor.anchorX * 1448 * l.zoom - l.left, l.footX, 0.01f)
        assertEquals(900f * (1 - Backdrops.FOOT_ROOM), l.footY, 1f)
    }

    @Test fun thePhotoAlwaysCoversTheView() {
        for (p in Backdrops.PHOTOS) for ((w, h) in listOf(1000f to 900f, 1200f to 600f, 600f to 1100f, 3000f to 400f)) {
            val l = sceneLayout(p, 1448, 750, w, h)
            assertTrue(p.id, l.left >= 0 && l.top >= 0)
            assertTrue(p.id, 1448 * l.zoom - l.left >= w - 0.5f && 750 * l.zoom - l.top >= h - 0.5f)
            assertTrue(p.id, l.footX in 0f..w && l.footY in 0f..h)
        }
    }

    @Test fun aSmallPhotoIsntBlownUp() {
        val l = sceneLayout(corridor, 400, 200, 1000f, 2000f, share = 0.9f)
        // the cap holds unless covering the view needs more
        assertEquals(maxOf(Backdrops.MAX_ZOOM, 1000f / 400, 2000f / 200), l.zoom, 0.001f)
        val tight = sceneLayout(corridor, 1448, 750, 1000f, 900f, share = 0.9f)
        assertEquals(Backdrops.MAX_ZOOM, tight.zoom, 0.001f)
    }

    @Test fun theBuildSheetZoomsCloser() {
        val scene = sceneLayout(corridor, 1448, 750, 1000f, 700f)
        val build = sceneLayout(corridor, 1448, 750, 1000f, 700f, Backdrops.BUILD_SHARE)
        assertTrue(build.pxPerInch > scene.pxPerInch)
    }

    @Test fun everyPhotoHasASensibleScale() {
        for (p in Backdrops.PHOTOS) {
            // a 12 in droid is between 5% and 20% of the picture's height where it stands
            assertTrue(p.id, Backdrops.REF_INCHES * p.perInch in 0.05f..0.2f)
            assertTrue(p.id, p.anchorX in 0f..1f && p.anchorY in 0.5f..0.98f && p.viewX in 0f..1f)
        }
    }
}

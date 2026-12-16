package io.droidremote.art

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneLayoutTest {
    private val corridor = Backdrops.photo("corridor")!!
    /** A far-off spot, where a droid is small enough for the share and the zoom cap to apply. */
    private val distant = BackdropPhoto("test", "Test", anchorX = 0.5f, anchorY = 0.9f, perInch = 0.002f, viewX = 0.5f)

    @Test fun anRUnitFillsItsShareStandingOnTheAnchor() {
        val l = sceneLayout(distant, 1448, 1086, 1000f, 900f)
        assertEquals(Backdrops.SCENE_SHARE, Backdrops.REF_INCHES * l.pxPerInch / 900f, 0.001f)
        // feet on the floor point, near the bottom with room under them
        assertEquals(distant.anchorX * 1448 * l.zoom - l.left, l.footX, 0.01f)
        assertEquals(900f * (1 - Backdrops.FOOT_ROOM), l.footY, 1f)
        // where the droid is big in the photo, the view can't zoom out past the whole picture: it just covers the box
        val near = sceneLayout(corridor, 1448, 1086, 600f, 1000f)
        assertEquals(1000f / 1086, near.zoom, 0.001f)
    }

    @Test fun thePhotoAlwaysCoversTheView() {
        for (p in Backdrops.PHOTOS) for ((w, h) in listOf(1000f to 900f, 1200f to 600f, 600f to 1100f, 3000f to 400f)) {
            val l = sceneLayout(p, 1448, 750, w, h)
            assertTrue(p.id, l.left >= 0 && l.top >= 0)
            assertTrue(p.id, 1448 * l.zoom - l.left >= w - 0.5f && 1086 * l.zoom - l.top >= h - 0.5f)
            assertTrue(p.id, l.footX in 0f..w && l.footY in 0f..h)
        }
    }

    @Test fun aRealDroidIsTallerThanTheToy() {
        assertEquals(42.9f, Backdrops.realInches(io.droidremote.roster.DroidLine.R), 0.01f)
        assertTrue(Backdrops.realInches(io.droidremote.roster.DroidLine.BB) < Backdrops.realInches(io.droidremote.roster.DroidLine.C))
        assertEquals(Backdrops.realInches(io.droidremote.roster.DroidLine.R), Backdrops.realInches(io.droidremote.roster.DroidLine.ALT), 0f)
    }

    @Test fun aSmallPhotoIsntBlownUp() {
        val l = sceneLayout(distant, 400, 200, 1000f, 2000f, share = 0.9f)
        // the cap holds unless covering the view needs more
        assertEquals(maxOf(Backdrops.MAX_ZOOM, 1000f / 400, 2000f / 200), l.zoom, 0.001f)
        val tight = sceneLayout(distant, 1448, 1086, 1000f, 900f, share = 0.9f)
        assertEquals(Backdrops.MAX_ZOOM, tight.zoom, 0.001f)
    }

    @Test fun theBuildSheetZoomsCloser() {
        val scene = sceneLayout(corridor, 1448, 1086, 1000f, 700f)
        val build = sceneLayout(corridor, 1448, 1086, 1000f, 700f, Backdrops.BUILD_SHARE)
        assertTrue(build.pxPerInch > scene.pxPerInch)
    }

    @Test fun everyPhotoHasASensibleScale() {
        for (p in Backdrops.PHOTOS) {
            // a real astromech is between a fifth and two fifths of the picture's height where it stands
            assertTrue(p.id, Backdrops.REF_INCHES * p.perInch in 0.2f..0.4f)
            assertTrue(p.id, p.anchorX in 0f..1f && p.anchorY in 0.5f..0.98f && p.viewX in 0f..1f)
        }
    }
}

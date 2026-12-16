package io.droidremote.ui

import androidx.compose.ui.geometry.Offset
import io.droidremote.art.ArtKey
import io.droidremote.art.ArtMarks
import io.droidremote.art.Assembly
import io.droidremote.art.Framed
import io.droidremote.protocol.RUnitLed
import io.droidremote.roster.Accessory
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.DroidLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class HitZoneTest {
    private val marks: Map<String, ArtMarks> = File("src/main/assets/part-art").listFiles { f -> f.name.endsWith(".svg") }!!
        .associate { it.nameWithoutExtension.lowercase() to ArtMarks.parse(it.readText())!! }
    private fun frame(b: DroidBuild): Framed<ArtMarks> =
        Framed.of(Assembly.build(b, { k: ArtKey, id: String? -> id?.let { marks[it] } ?: k.names.firstNotNullOfOrNull { marks[it.lowercase()] } }) { it }!!)

    private val r = DroidBuild()

    @Test fun domeTurnsAndBodyPlays() {
        val f = frame(r)
        val dome = f.dome; val body = f.body
        assertEquals(DroidZone.DOME_LEFT, hitZone(r, f, Offset(dome.left + 3f, dome.center.y)))
        assertEquals(DroidZone.DOME_RIGHT, hitZone(r, f, Offset(dome.right - 3f, dome.center.y)))
        assertEquals(DroidZone.BODY, hitZone(r, f, body.center))
        assertNull(hitZone(r, f, Offset(3f, 5f)))
        assertEquals(listOf(DroidZone.DOME_LEFT, DroidZone.DOME_RIGHT, DroidZone.BODY), zonesFor(r))
    }

    @Test fun accessoriesOnlyWhenFitted() {
        val jets = r.toggle(Accessory.JETS)
        val f = frame(jets)
        val left = f.accLeft!!.center; val right = f.accRight!!.center
        assertNull(hitZone(r, frame(r), left))
        assertEquals(DroidZone.ACC_LEFT, hitZone(jets, f, left))
        assertEquals(DroidZone.ACC_RIGHT, hitZone(jets, f, right))
        assertEquals(RUnitLed.ACCESSORY_LEFT, DroidZone.ACC_LEFT.ledMask)
        assertEquals(zonesFor(r).size + 2, zonesFor(jets).size)
    }

    @Test fun bbHeadTurnsAndBodyPlays() {
        val bb = DroidBuild.defaultFor(DroidLine.BB)
        val f = frame(bb)
        assertEquals(DroidZone.DOME_RIGHT, hitZone(bb, f, Offset(f.dome.right - 3f, f.dome.center.y)))
        assertEquals(DroidZone.BODY, hitZone(bb, f, f.body.center))
        assertNull(hitZone(bb, null, f.body.center))
        assertEquals(listOf(DroidZone.DOME_LEFT, DroidZone.DOME_RIGHT, DroidZone.BODY), zonesFor(bb))
    }
}

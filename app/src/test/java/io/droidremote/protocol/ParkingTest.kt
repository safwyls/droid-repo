package io.droidremote.protocol

import io.droidremote.roster.Roster
import io.droidremote.roster.RosterCodec
import io.droidremote.roster.SavedDroid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ParkingTest {
    @Test fun wheelsAtSpeedAreHeld() {
        assertTrue(Parking.blocks(Frames.motor(Direction.FORWARD, Motor.LEFT, 160)))
        assertTrue(Parking.blocks(Frames.motor(Direction.BACKWARD, Motor.RIGHT, 1)))
    }

    @Test fun stopsAndTheDomeGoThrough() {
        // a zero must always reach the droid, or a wheel could keep running
        assertFalse(Parking.blocks(Frames.motor(Direction.FORWARD, Motor.LEFT, 0)))
        assertFalse(Parking.blocks(Frames.motor(Direction.BACKWARD, Motor.RIGHT, 0, 0)))
        assertFalse(Parking.blocks(Frames.motor(Direction.FORWARD, Motor.HEAD, 200)))
    }

    @Test fun scriptsAreHeldButTheConnectChirpIsNot() {
        assertTrue(Parking.blocks(Frames.script(8)))
        assertTrue(Parking.blocks(Frames.script(3)))
        assertFalse(Parking.blocks(Frames.script(0x11)))
    }

    @Test fun soundsLightsAndOddFramesGoThrough() {
        assertFalse(Parking.blocks(Frames.volume(20)))
        assertFalse(Parking.blocks(Frames.ledOn(RUnitLed.ALL)))
        assertFalse(Parking.blocks(byteArrayOf(0x20)))
        assertFalse(Parking.blocks(ByteArray(0)))
    }

    @Test fun parkedIsSavedWithTheDroid() {
        val r = Roster().upsert(SavedDroid("AA:BB", "R9-S3", parked = true))
        assertTrue(RosterCodec.decode(RosterCodec.encode(r)).droids.single().parked)
        assertFalse(RosterCodec.decode("""{"version":1,"droids":[{"address":"AA:BB","name":"R2"}]}""").droids.single().parked)
    }

    @Test fun scriptsSeenToStayPutGoThrough() {
        assertFalse(Parking.blocks(Frames.script(3), stillScripts = setOf(3, 5)))
        assertTrue(Parking.blocks(Frames.script(4), stillScripts = setOf(3, 5)))
    }

    @Test fun scriptAnswersAreSavedWithTheDroid() {
        val d = SavedDroid("AA:BB", "R9-S3", scriptMoves = mapOf(1 to false, 3 to true, 8 to false))
        assertEquals(setOf(1, 8), d.stillScripts)
        val back = RosterCodec.decode(RosterCodec.encode(Roster().upsert(d))).droids.single()
        assertEquals(d.scriptMoves, back.scriptMoves)
    }

    @Test fun shelfChatterNeverDrives() {
        val r = RoutineParser.parse(PRESET_ROUTINES.getValue("Shelf chatter"))
        assertTrue(r.ok)
        fun flat(s: List<Step>): List<Step> = s.flatMap { if (it is Step.Loop) flat(it.steps) else listOf(it) }
        assertTrue(flat(r.steps).none { it is Step.Drive || it is Step.Script })
    }
}

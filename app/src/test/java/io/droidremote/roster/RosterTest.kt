package io.droidremote.roster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RosterTest {
    private val a = SavedDroid("C2:B1:05:2B:1F:91", "R5-K7", 0x01, 1, Calibration(driveStart = 140, swapWheels = true, volume = 18), 10, 20)
    private val b = SavedDroid("D4:00:11:22:33:44", "BB-3X", 0x02, 5, Calibration(), 30, 40)

    @Test fun roundTrip() {
        val r = Roster(listOf(a, b), b.address)
        assertEquals(r, RosterCodec.decode(RosterCodec.encode(r)))
    }

    @Test fun badJsonIsEmptyRoster() {
        assertEquals(Roster(), RosterCodec.decode("{not json"))
        assertEquals(Roster(), RosterCodec.decode(null))
        assertEquals(Roster(), RosterCodec.decode(""))
    }

    @Test fun missingFieldsTakeDefaults() {
        val r = RosterCodec.decode("""{"droids":[{"address":"AA:BB"}],"active":"AA:BB"}""")
        assertEquals("AA:BB", r.active?.name)
        assertEquals(Calibration(), r.active?.calibration)
        assertEquals(-1, r.active?.affiliation)
    }

    @Test fun activeMustExist() {
        val r = RosterCodec.decode("""{"droids":[{"address":"AA:BB"}],"active":"ZZ:ZZ"}""")
        assertNull(r.activeAddress)
    }

    @Test fun upsertReplacesAndActivates() {
        val r = Roster(listOf(a, b), a.address).upsert(b.copy(name = "Sprocket"))
        assertEquals(2, r.droids.size)
        assertEquals("Sprocket", r.active?.name)
    }

    @Test fun removingActiveFallsBackToMostRecent() {
        val c = b.copy(address = "EE", lastConnectedAt = 5)
        val r = Roster(listOf(a, b, c), a.address).remove(a.address)
        assertEquals(b.address, r.activeAddress)
        assertTrue(Roster(listOf(a), a.address).remove(a.address).droids.isEmpty())
        assertNull(Roster(listOf(a), a.address).remove(a.address).activeAddress)
    }

    @Test fun addressMatchingIgnoresCase() {
        val r = Roster(listOf(a), null)
        assertEquals(a, r.find(a.address.lowercase()))
        assertEquals(a.address, r.setActive(a.address.lowercase()).activeAddress)
        assertEquals(r, r.setActive("nope"))
    }

    @Test fun updateCalibration() {
        val r = Roster(listOf(a, b), a.address).update(a.address) { it.copy(calibration = it.calibration.copy(domeStart = 99)) }
        assertEquals(99, r.active?.calibration?.domeStart)
        assertEquals(b, r.find(b.address))
    }

    @Test fun migrationKeepsLegacyCalibration() {
        val legacy = Calibration(driveStart = 133, domeStart = 101, invertDome = true, volume = 12)
        val r = RosterCodec.migrate("C2:B1", legacy, 1000)
        assertEquals(1, r.droids.size)
        assertEquals(legacy, r.active?.calibration)
        assertEquals("C2:B1", r.activeAddress)
        assertTrue(RosterCodec.migrate(null, legacy, 1000).droids.isEmpty())
    }

    @Test fun designationsFollowTheLineAndAvoidCanon() {
        val rnd = Random(42)
        repeat(300) {
            val r = Designations.suggest(0x01, rnd)
            assertTrue(r, Regex("R[234579]-[A-Z0-9]{2,3}").matches(r))
            assertFalse(r in setOf("R2-D2", "R5-D4", "R2-Q5"))
            assertTrue(Designations.suggest(0x02, rnd).startsWith("BB-"))
            assertTrue(Designations.suggest(0x09, rnd).startsWith("CB-"))
            assertFalse(Designations.suggest(0x09, rnd) == "CB-23")
        }
    }

    @Test fun rssiMapping() {
        assertEquals(0.22f, rssiToRadius(-30), 0.001f)
        assertEquals(0.5f, rssiToRadius(-70), 0.001f)
        assertEquals(1f, rssiToRadius(-120), 0.001f)
        assertTrue(rssiToRadius(-50) < rssiToRadius(-80))
    }
}

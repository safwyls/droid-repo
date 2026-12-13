package io.droidremote.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Expected bytes are copied from the reference implementations:
 *  PDD = pyDroidDepot tests/test_commands.py, DTB = Droid-Toolbox.ino, MED = baptistelaget's write-up.
 */
class ProtocolTest {
    private fun hex(b: ByteArray) = b.toHex()

    @Test fun login() = assertEquals("222001", hex(Frames.LOGIN)) // PDD, DTB, MED

    @Test fun selectGroupAndPlayTrack() {
        // DTB connect sequence: group 8 (wire 0x07), track 1 (wire 0x00)
        assertEquals(listOf("27420f4444001f07", "27420f4444001800"), Frames.playTrack(8, 1).map(::hex))
        // PDD: bank 1, sound 2
        assertEquals(listOf("27420f4444001f00", "27420f4444001801"), Frames.playTrack(1, 2).map(::hex))
    }

    @Test fun randomFromGroup() = assertEquals("27420f4444001002", hex(Frames.playRandom(3))) // PDD

    @Test fun cycle() = assertEquals("26420f4344001c", hex(Frames.cycleTrack())) // DTB + PDD

    @Test fun volume() {
        assertEquals("27420f4444000e1f", hex(Frames.volume(31))) // DTB max
        assertEquals("27420f4444000e1f", hex(Frames.volume(99))) // clamped
        assertEquals("27420f4444000e00", hex(Frames.volume(-3)))
    }

    @Test fun leds() {
        assertEquals("27420f4444004a1f", hex(Frames.disableHeadLeds(31))) // PDD
        assertEquals("27420f4444004b10", hex(Frames.enableHeadLeds(16))) // PDD
        assertEquals("27420f4444004807", hex(Frames.ledOn(7)))
    }

    @Test fun scripts() {
        assertEquals("25000c421102", hex(Frames.script(0x11))) // PDD pairing chirp
        assertEquals("25000c420702", hex(Frames.script(7))) // PDD
        assertEquals("25000c420a02", hex(Frames.script(10))) // PDD
    }

    @Test(expected = IllegalArgumentException::class)
    fun fullThrottleScriptBlocked() { Frames.script(13) }

    @Test fun heartbeat() = assertEquals("23000e40", hex(Frames.heartbeat())) // PDD

    @Test fun motorFrameMatchesKnownLayout() {
        // MED documents 2942 0546 80FF 012C 0000 (motor 0, backward, full, ramp 0x012C).
        // PDD sends the same with byte 2 = 0x00; both are reported to work on hardware.
        val f = Frames.motor(Direction.BACKWARD, Motor.LEFT, 255, 300)
        assertEquals("2900054680ff012c0000", hex(f))
        assertEquals("2900054601a0012c0000", hex(Frames.motor(Direction.FORWARD, Motor.RIGHT, 160, 300)))
        assertEquals("2900054682000000" + "0000", hex(Frames.motor(Direction.BACKWARD, Motor.HEAD, 0, 0)))
    }

    @Test fun headRotate() {
        // PDD layout: dir (00 left / ff right), speed, ramp, 0000
        assertEquals("2b420f48440200a0012c0000", hex(Frames.rotateHead(left = true, speed = 160, rampMs = 300)))
        assertEquals("2b420f484402ff0000000000", hex(Frames.rotateHead(left = false, speed = 0, rampMs = 0)))
        assertEquals("27420f444401ff00", hex(Frames.centerHead()))
    }

    @Test fun lengthByteAlwaysMatches() {
        val frames = listOf(Frames.heartbeat(), Frames.volume(3), Frames.cycleTrack(), Frames.centerHead(),
            Frames.motor(Direction.FORWARD, Motor.LEFT, 10), Frames.rotateHead(true, 1), Frames.script(1))
        for (f in frames) {
            assertEquals((f.size - 1) or 0x20, f[0].toInt() and 0xFF)
            assertEquals((f.size - 4) or 0x40, f[3].toInt() and 0xFF)
        }
    }

    @Test fun locationBeacon() {
        // PDD official beacon list: DL Droid Depot area = 0A040318BA01 (react 0x18 = 2 min, rssi 0xBA = -58 dBm)
        assertEquals("0a040318ba01", hex(Beacons.location(3, reactMinutes = 2, minRssi = 58)))
        // DTB default location payload body
        assertEquals("0a04010ca601", hex(Beacons.location(1, reactMinutes = 1, minRssi = 38)))
    }

    @Test fun droidBeacon() {
        // DTB default droid beacon: 03 04 44 81 82 01 (R-series, scoundrel, paired)
        assertEquals("030444818201", hex(Beacons.droid(0x01, 1, paired = true)))
        assertEquals("030444019202", hex(Beacons.droid(0x02, 9, paired = false)))
    }

    @Test fun parseAdvert() {
        val a = DroidAdvert.parse("030444818201".hexToBytesOrNull())!!
        assertEquals(1, a.personality)
        assertEquals("R-Series", a.personalityName)
        assertEquals("Scoundrel", a.affiliationName)
        assertTrue(a.pairedWithRemote)
        assertNull(DroidAdvert.parse(byteArrayOf(1, 2)))
    }

    @Test fun parseNotification() {
        // firmware response as PDD expects: 4b1001444411110100000000 payload with header
        val payload = "4b1001444411110100000000".hexToBytesOrNull()!!
        val frame = byteArrayOf((payload.size + 4 + 0x1F).toByte(), 0x00, 0x81.toByte(), 0x4C) + payload
        val n = DroidNotification.parse(frame)!!
        assertEquals(CommandId.FIRMWARE_INFO_RESPONSE, n.commandId)
        assertEquals("4b1001444411110100000000", n.data.toHex())
        assertNull(DroidNotification.parse(byteArrayOf(0x30, 0, 0, 0)))
    }

    @Test fun hexParsing() {
        assertEquals("27420f44", "27 42 0F 44".hexToBytesOrNull()!!.toHex())
        assertEquals("abcd", "0xab:cd".hexToBytesOrNull()!!.toHex())
        assertNull("abc".hexToBytesOrNull())
        assertNull("zz".hexToBytesOrNull())
        assertFalse("".hexToBytesOrNull() != null)
    }
}

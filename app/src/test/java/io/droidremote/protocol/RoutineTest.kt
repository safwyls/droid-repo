package io.droidremote.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineTest {
    @Test fun presetsAllParse() {
        PRESET_ROUTINES.forEach { (name, body) ->
            val r = RoutineParser.parse(body)
            assertTrue("$name: ${r.errors}", r.ok)
            assertTrue(r.steps.isNotEmpty())
        }
    }

    @Test fun basicCommands() {
        val r = RoutineParser.parse(
            """
            forward 100 500   # comment
            back 80 200
            spin left 120 300
            spin right 120 300
            drive -50 60 100
            dome left 90 400
            dome center
            sound 2
            sound 3 4
            volume 20
            led on all
            led off 4
            leds auto
            script 7
            wait 250
            stop
            raw 23 00 0e 40
            """.trimIndent()
        )
        assertTrue(r.errors.toString(), r.ok)
        val s = r.steps
        assertEquals(Step.Drive(100, 100, 500), s[0])
        assertEquals(Step.Drive(-80, -80, 200), s[1])
        assertEquals(Step.Drive(-120, 120, 300), s[2])
        assertEquals(Step.Drive(120, -120, 300), s[3])
        assertEquals(Step.Drive(-50, 60, 100), s[4])
        assertEquals(Step.Dome(-90, 400), s[5])
        assertEquals(Step.DomeCenter, s[6])
        assertEquals(Step.Sound(2, null), s[7])
        assertEquals(Step.Sound(3, 4), s[8])
        assertEquals(Step.Volume(20), s[9])
        assertEquals(Step.Led(true, 31), s[10])
        assertEquals(Step.Led(false, 4), s[11])
        assertEquals(Step.LedAuto(true, 31), s[12])
        assertEquals(Step.Script(7), s[13])
        assertEquals(Step.Wait(250), s[14])
        assertEquals(Step.Stop, s[15])
        assertEquals("23000e40", (s[16] as Step.Raw).bytes.toHex())
    }

    @Test fun nestedLoopsAndDuration() {
        val r = RoutineParser.parse("loop 2\n  forward 100 500\n  loop 3\n    wait 100\n  end\nend")
        assertTrue(r.ok)
        val outer = r.steps.single() as Step.Loop
        assertEquals(2, outer.count)
        assertEquals(2 * (500 + 3 * 100L), RoutineParser.duration(r.steps))
    }

    @Test fun errorsAreReportedWithLineNumbers() {
        val r = RoutineParser.parse("forward 300 100\nspin up 10 10\nscript 13\nloop 2\nbogus")
        assertFalse(r.ok)
        assertTrue(r.errors.any { it.startsWith("line 1") })
        assertTrue(r.errors.any { it.startsWith("line 2") })
        assertTrue(r.errors.any { it.contains("blocked") })
        assertTrue(r.errors.any { it.contains("unknown command 'bogus'") })
        assertTrue(r.errors.any { it.contains("missing 'end'") })
    }

    @Test fun strayEnd() {
        val r = RoutineParser.parse("end")
        assertFalse(r.ok)
    }
}

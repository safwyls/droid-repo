package io.droidremote

import io.droidremote.protocol.Frames
import io.droidremote.protocol.Motor
import io.droidremote.protocol.RUnitLed
import io.droidremote.roster.Accessory
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.Roster
import io.droidremote.roster.SavedDroid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ButtonModeTest : VmHarness() {
    private fun withBuild(b: DroidBuild?) = Roster(listOf(SavedDroid(R5, "R5-K7", 0x01, 1, build = b)), R5)
    private fun buttons(roster: Roster = twoDroids()) { make(roster); vm.updateSettings { it.copy(mix = MixMode.BUTTONS, digitalDrive = false) }; connected() }
    private fun last(m: Motor) = link.motors().lastOrNull { it.first == m.id }

    @Test fun forwardDrivesBothWheelsAtTheRemotesSpeed() {
        buttons()
        vm.holdPad(Pad.FORWARD, true); advance(200)
        val l = last(Motor.LEFT)!!; val r = last(Motor.RIGHT)!!
        assertTrue(l.second && r.second)
        // one fixed speed, whatever the stick setting says
        assertEquals(l.third, r.third)
        assertEquals(setOf(Pad.FORWARD), vm.pads.value)
        vm.holdPad(Pad.FORWARD, false); advance(200)
        assertEquals(0, last(Motor.LEFT)!!.third)
        assertTrue(vm.pads.value.isEmpty())
    }

    @Test fun twoKeysArcAndOppositeKeysCancel() {
        buttons()
        vm.holdPad(Pad.FORWARD, true); vm.holdPad(Pad.LEFT, true); advance(200)
        // a clear turn: the outside wheel drives, and the inside one, which would be under start power, stays stopped
        val r = last(Motor.RIGHT)!!
        assertTrue(r.second && r.third > 0)
        assertEquals(0, last(Motor.LEFT)?.third ?: 0)
        vm.holdPad(Pad.LEFT, false); vm.holdPad(Pad.FORWARD, false)
        vm.holdPad(Pad.LEFT, true); vm.holdPad(Pad.RIGHT, true); advance(200)
        assertEquals(0, last(Motor.LEFT)?.third ?: 0)
        assertEquals(0, last(Motor.RIGHT)!!.third)
        vm.holdPad(Pad.RIGHT, false); advance(200)
        // left alone spins in place: right wheel forward, left back
        assertTrue(last(Motor.RIGHT)!!.second && !last(Motor.LEFT)!!.second)
    }

    @Test fun parkedKeysDontTurnTheWheels() {
        make(twoDroids(parked = true)); vm.updateSettings { it.copy(mix = MixMode.BUTTONS) }; connected()
        vm.holdPad(Pad.BACK, true); advance(300)
        assertTrue(link.motors().none { it.first != Motor.HEAD.id && it.third > 0 })
    }

    @Test fun domeKeys() {
        buttons()
        vm.holdDome(1, true); advance(200)
        val turned = link.sent.size
        assertTrue(turned > 0)
        vm.holdDome(-1, true); advance(200) // both: they cancel, the dome stops
        vm.holdDome(1, false); vm.holdDome(-1, false); advance(200)
        assertTrue(link.sent.size > turned)
    }

    @Test fun accessoryKeyFollowsTheBuild() {
        make(withBuild(null)); assertEquals(12, vm.accessoryGroup())
        make(withBuild(DroidBuild().toggle(Accessory.JETS))); assertEquals(12, vm.accessoryGroup())
        make(withBuild(DroidBuild().toggle(Accessory.BLASTERS))); assertEquals(11, vm.accessoryGroup())
        make(withBuild(DroidBuild())); assertNull(vm.accessoryGroup())
        connected(); vm.fireAccessory(); advance(10)
        assertTrue(link.sent.isEmpty())
    }

    @Test fun firingFlashesTheLightsThenHandsThemBack() {
        buttons(withBuild(DroidBuild().toggle(Accessory.BLASTERS)))
        val lights = RUnitLed.ACCESSORY_LEFT or RUnitLed.ACCESSORY_RIGHT
        vm.fireAccessory(); advance(10)
        assertTrue(link.has(Frames.playRandom(11)))
        assertTrue(link.has(Frames.ledOn(lights)))
        assertFalse(link.has(Frames.ledOff(lights)))
        advance(ACCESSORY_FLASH_MS)
        assertTrue(link.has(Frames.ledOff(lights)))
        assertTrue(link.has(Frames.enableHeadLeds(lights)))
    }

    @Test fun lightsTheOwnerSwitchedOnStayOn() {
        buttons(withBuild(DroidBuild().toggle(Accessory.JETS)))
        vm.toggleLed(RUnitLed.ACCESSORY_LEFT); advance(10); link.sent.clear()
        vm.fireAccessory(); advance(ACCESSORY_FLASH_MS + 10)
        assertTrue(link.has(Frames.playRandom(12)))
        assertFalse(link.has(Frames.ledOff(RUnitLed.ACCESSORY_LEFT or RUnitLed.ACCESSORY_RIGHT)))
    }

    @Test fun theStickDoesntWipeOutAHeldKey() {
        buttons()
        vm.holdPad(Pad.FORWARD, true)
        vm.onGamepadSticks(0f, 0f, 0f, 0f); advance(200)   // a motion event with the sticks at rest
        assertTrue(last(Motor.LEFT)!!.let { it.second && it.third > 0 })
        vm.holdPad(Pad.FORWARD, false); vm.onGamepadSticks(0f, 1f, 0f, 0f); advance(200)
        assertTrue(last(Motor.LEFT)!!.let { !it.second && it.third > 0 }) // no key held: the stick drives
    }

    @Test fun stoppingForgetsHeldKeys() {
        buttons()
        vm.holdPad(Pad.FORWARD, true); vm.holdDome(1, true); advance(200)
        vm.emergencyStop(); advance(10)
        assertTrue(vm.pads.value.isEmpty())
        vm.onGamepadSticks(0f, 0f, 0f, 0f); advance(200)
        assertEquals(0, last(Motor.LEFT)!!.third)
    }

    @Test fun aGamepadDrivesLikeOneStick() {
        buttons()
        vm.onGamepadSticks(0f, -1f, 0f, 0f); advance(200)
        assertTrue(last(Motor.LEFT)!!.let { it.second && it.third > 0 })
        assertEquals(MixMode.BUTTONS, make(null).settings.value.mix)
    }
}

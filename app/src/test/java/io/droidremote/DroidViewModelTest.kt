package io.droidremote

import io.droidremote.ble.LinkState
import io.droidremote.protocol.Beacons
import io.droidremote.protocol.Calibrate
import io.droidremote.protocol.CommandId
import io.droidremote.protocol.DroidNotification
import io.droidremote.protocol.Frames
import io.droidremote.protocol.Motor
import io.droidremote.protocol.PRESET_ROUTINES
import io.droidremote.protocol.RUnitLed
import io.droidremote.roster.Calibration
import io.droidremote.roster.DOME_LIGHT_BITS
import io.droidremote.roster.DomeStyle
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.LightSpot
import io.droidremote.roster.Roster
import io.droidremote.roster.RosterCodec
import io.droidremote.roster.SavedDroid
import io.droidremote.roster.SilentTracks.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ConnectionTest : VmHarness() {
    @Test fun connectsToTheActiveDroidAndSendsItsVolume() {
        make()
        vm.connectActive()
        advance(10)
        assertEquals(1, link.connects)
        assertEquals(R5, link.device?.address)
        assertEquals("R5-K7", vm.connectedName.value)
        assertTrue(link.has(Frames.volume(24)))
        assertTrue(vm.roster.value.active!!.lastConnectedAt > 2)
    }

    @Test fun noDroidNoConnection() {
        make(Roster())
        vm.connectActive()
        assertEquals(0, link.connects)
    }

    @Test fun bluetoothOffIsLogged() {
        make()
        radio.on = false
        vm.connectActive()
        assertEquals(0, link.connects)
        assertTrue(vm.log.value.last().endsWith("Bluetooth is off"))
    }

    @Test fun disconnectStopsEveryMotorFirst() {
        make(); connected()
        vm.disconnect(); advance(10)
        assertEquals(LinkState.DISCONNECTED, link.state.value)
        for (m in Motor.entries) assertTrue(link.motors().any { it.first == m.id && it.third == 0 })
    }

    @Test fun shortScanStopsItself() {
        make()
        vm.startScan()
        assertTrue(vm.scanning.value)
        radio.find(BB, rssi = -80); radio.find(R5, rssi = -40); radio.find(BB, rssi = -30)
        assertEquals(listOf(BB, R5), vm.found.value.map { it.address })
        advance(12_100)
        assertFalse(vm.scanning.value)
        assertFalse(radio.scanning)
    }

    @Test fun continuousScanKeepsGoing() {
        make()
        vm.startScan(continuous = true)
        advance(30_000)
        assertTrue(vm.scanning.value)
        vm.stopScan()
        assertFalse(vm.scanning.value)
    }

    @Test fun scanFailsWithBluetoothOff() {
        make(); radio.on = false
        vm.startScan()
        assertFalse(vm.scanning.value)
    }

    @Test fun notificationsAreLogged() {
        make()
        hw.notify(DroidNotification(CommandId.R_HEAD_EVENT, 0, 0, byteArrayOf(0, 1)))
        assertTrue(vm.log.value.last().contains("Dome:"))
        hw.notify(DroidNotification(0x0F, 0, 0, byteArrayOf(1)))
        assertTrue(vm.log.value.last().contains("←"))
    }

    @Test fun settingsReachTheLink() {
        make()
        vm.updateSettings { it.copy(chirpOnConnect = false, logWrites = true) }
        assertFalse(link.chirpOnConnect)
        assertTrue(link.logWrites)
        val again = make(null)
        assertFalse(again.settings.value.chirpOnConnect)
        assertTrue(again.settings.value.logWrites)
    }
}

@RunWith(RobolectricTestRunner::class)
class RosterVmTest : VmHarness() {
    @Test fun selectingADroidAppliesItsCalibration() {
        make(Roster(listOf(SavedDroid(R5, "A"), SavedDroid(BB, "B", calibration = Calibration(driveStart = 150, volume = 9))), R5))
        connected()
        vm.selectDroid(BB); advance(10)
        assertEquals(BB, vm.roster.value.activeAddress)
        assertEquals(150, vm.settings.value.driveStart)
        assertEquals(9, vm.volume.value)
        assertEquals(LinkState.DISCONNECTED, link.state.value)
        vm.selectDroid(BB.lowercase()) // already active: nothing happens
        assertEquals(BB, vm.roster.value.activeAddress)
    }

    @Test fun renameTrimsAndRefusesBlank() {
        make(); connected()
        vm.renameDroid(R5, "  Artoo  ")
        assertEquals("Artoo", vm.roster.value.active!!.name)
        assertEquals("Artoo", vm.connectedName.value)
        vm.renameDroid(R5, "   ")
        assertEquals("Artoo", vm.roster.value.active!!.name)
        vm.renameDroid(BB, "x".repeat(40))
        assertEquals(24, vm.roster.value.find(BB)!!.name.length)
    }

    @Test fun releasingTheConnectedDroidDisconnects() {
        make(); connected()
        vm.releaseDroid(R5); advance(10)
        assertNull(vm.roster.value.find(R5))
        assertEquals(BB, vm.roster.value.activeAddress)
        assertEquals(LinkState.DISCONNECTED, link.state.value)
    }

    @Test fun rosterSurvivesARestart() {
        make()
        vm.renameDroid(BB, "Beebee")
        assertEquals("Beebee", make(null).roster.value.find(BB)!!.name)
    }

    @Test fun legacySingleDroidSettingsBecomeARoster() {
        make(null) {
            putString("last_address", R5); putInt("drive_start", 140); putInt("volume", 12)
        }
        val d = vm.roster.value.active!!
        assertEquals(R5, d.address)
        assertEquals(140, d.calibration.driveStart)
        assertNotNull(prefs.getString("roster", null))
    }

    @Test fun oldTopSpeedsMoveToTheNewScaleOnce() {
        make(null) { putFloat("max_power", 1f); putInt("drive_start", 120) }
        assertTrue(prefs.getBoolean("top_from_start", false))
        assertEquals(1f, vm.settings.value.maxPower, 0.001f)
        vm.updateSettings { it.copy(maxPower = 0.5f) }
        assertEquals(0.5f, make(null).settings.value.maxPower, 0.001f)
    }

    @Test fun buildSheetEditing() {
        make()
        vm.editBuild("nope")
        assertNull(vm.buildEdit.value)
        vm.editBuild(R5)
        val start = vm.buildEdit.value!!
        assertEquals("R5-K7", start.name)
        vm.editBuildChange(start.build.copy(domeStyle = DomeStyle.entries.first { !it.bb && it != start.build.domeStyle }))
        vm.editBuildCancel()
        assertNull(vm.roster.value.active!!.build)
        vm.editBuild(R5)
        val changed = vm.buildEdit.value!!.build.toggle(io.droidremote.roster.Accessory.JETS)
        vm.editBuildChange(changed)
        vm.editBuildSave()
        assertEquals(changed, vm.roster.value.active!!.build)
        assertNull(vm.buildEdit.value)
    }
}

@RunWith(RobolectricTestRunner::class)
class ClaimTest : VmHarness() {
    @Test fun fullClaimSavesTheDroid() {
        make(Roster())
        vm.beginClaim()
        assertEquals(ClaimStep.SCAN, vm.claim.value!!.step)
        assertTrue(radio.scanning)
        val d = radio.find("AA:BB:CC:DD:EE:FF", personality = 5)
        vm.claimPick(d); advance(10)
        assertFalse(radio.scanning)
        assertEquals(ClaimStep.IDENTIFY, vm.claim.value!!.step)
        assertEquals(LinkState.READY, link.state.value)

        vm.claimChirp(); vm.claimFlash(); advance(2_000)
        assertTrue(link.has(Frames.playRandom(2)))
        assertTrue(link.count(Frames.ledOn(RUnitLed.ALL)) == 4)
        assertTrue(link.has(Frames.enableHeadLeds(0xFF)))

        vm.claimConfirm()
        assertEquals(ClaimStep.BOLT, vm.claim.value!!.step)
        vm.claimBoltSeated(); vm.claimBoltSeated()
        advance(10)
        assertEquals(1, link.count(Frames.script(8)))
        advance(2_500)
        assertEquals(ClaimStep.BUILD, vm.claim.value!!.step)

        val b = vm.claim.value!!.build.toggle(io.droidremote.roster.Accessory.JETS)
        vm.claimSetBuild(b)
        vm.claimBuildDone()
        assertEquals(ClaimStep.TAG, vm.claim.value!!.step)
        vm.claimSetName("x".repeat(30))
        assertEquals(24, vm.claim.value!!.name.length)
        vm.claimSuggestName()
        assertTrue(vm.claim.value!!.name.isNotBlank())
        vm.claimSetName("  ")
        vm.claimSave()
        assertNull(vm.claim.value)
        val saved = vm.roster.value.active!!
        assertEquals("AA:BB:CC:DD:EE:FF", saved.address)
        assertEquals(5, saved.personality)
        assertTrue(saved.name.isNotBlank())
        assertEquals(b, saved.build)
    }

    @Test fun buildFirstThenClaim() {
        make(Roster())
        vm.planDroid()
        val plan = vm.roster.value.active!!
        assertFalse(plan.claimed)
        assertTrue(plan.name.isNotBlank())
        // its build sheet opens straight away, and what's saved there is the droid's build
        val b = vm.buildEdit.value!!.build.toggle(io.droidremote.roster.Accessory.JETS)
        vm.editBuildChange(b); vm.editBuildSave()
        assertEquals(b, vm.roster.value.active!!.build)
        // it survives a restart, still unclaimed, and can't be connected to
        assertFalse(io.droidremote.roster.RosterCodec.decode(prefs.getString("roster", null)).active!!.claimed)
        vm.connectActive(); advance(10)
        assertEquals(0, link.connects)
        vm.renameDroid(plan.address, "Patch")

        // claiming for it: the real droid takes its name and build, and the stand-in is gone
        vm.beginClaim(plan.address)
        assertEquals(plan.address, vm.claim.value!!.planFor)
        vm.claimPick(radio.find("AA:BB:CC:DD:EE:01", personality = 5)); advance(10)
        vm.claimReject()
        assertEquals(plan.address, vm.claim.value!!.planFor)
        vm.claimPick(radio.find("AA:BB:CC:DD:EE:FF", personality = 5)); advance(10)
        assertEquals("Patch", vm.claim.value!!.name)
        assertEquals(b, vm.claim.value!!.build)
        vm.claimSkipBuild()
        vm.claimSave()
        val r = vm.roster.value
        assertEquals(1, r.droids.size)
        assertEquals("AA:BB:CC:DD:EE:FF", r.active!!.address)
        assertTrue(r.active!!.claimed)
        assertEquals("Patch", r.active!!.name)
        assertEquals(b, r.active!!.build)
        assertEquals(5, r.active!!.personality)
    }

    @Test fun anOrdinaryClaimLeavesABuildAlone() {
        make(Roster())
        vm.planDroid(); vm.editBuildCancel()
        val plan = vm.roster.value.active!!
        // a claim that isn't for the build, or names a claimed droid, adds a droid beside it
        vm.beginClaim("nobody")
        assertNull(vm.claim.value!!.planFor)
        vm.claimPick(radio.find("AA:BB:CC:DD:EE:FF")); advance(10)
        vm.claimSetName("Zed"); vm.claimSave()
        assertEquals(2, vm.roster.value.droids.size)
        assertNotNull(vm.roster.value.find(plan.address))
        vm.beginClaim("AA:BB:CC:DD:EE:FF")
        assertNull(vm.claim.value!!.planFor)
    }

    @Test fun skippingTheBuildSavesNone() {
        make(Roster())
        vm.beginClaim()
        vm.claimPick(radio.find("AA:BB:CC:DD:EE:FF"))
        vm.claimSkipBuild()
        vm.claimSetName("Zed")
        vm.claimSave()
        assertNull(vm.roster.value.active!!.build)
        assertEquals("Zed", vm.connectedName.value)
    }

    @Test fun pickingAClaimedDroidJustConnects() {
        make()
        vm.beginClaim()
        vm.claimPick(radio.find(BB)); advance(10)
        assertNull(vm.claim.value)
        assertEquals(BB, vm.roster.value.activeAddress)
        assertEquals(BB, link.device?.address)
    }

    @Test fun backWalksTheStepsAndThenCloses() {
        make(Roster())
        vm.beginClaim()
        vm.claimPick(radio.find("AA:BB:CC:DD:EE:FF")); advance(10)
        vm.claimConfirm(); vm.claimBoltSeated(); advance(3_000)
        vm.claimBuildDone()
        vm.claimBack(); assertEquals(ClaimStep.BUILD, vm.claim.value!!.step)
        vm.claimBack(); assertEquals(ClaimStep.IDENTIFY, vm.claim.value!!.step)
        vm.claimBack(); advance(10)
        assertEquals(ClaimStep.SCAN, vm.claim.value!!.step)
        assertEquals(LinkState.DISCONNECTED, link.state.value)
        vm.claimBack()
        assertNull(vm.claim.value)
    }

    @Test fun backFromBuildSkipsTheSeatedBoltAndForwardReturns() {
        make(Roster())
        vm.beginClaim()
        vm.claimPick(radio.find("AA:BB:CC:DD:EE:FF")); advance(10)
        vm.claimConfirm(); assertEquals(ClaimStep.BOLT, vm.claim.value!!.step)
        vm.claimBack(); assertEquals(ClaimStep.IDENTIFY, vm.claim.value!!.step)
        vm.claimConfirm(); vm.claimBoltSeated(); advance(3_000)
        assertEquals(ClaimStep.BUILD, vm.claim.value!!.step)
        vm.claimBack(); assertEquals(ClaimStep.IDENTIFY, vm.claim.value!!.step)
        vm.claimConfirm(); assertEquals(ClaimStep.BUILD, vm.claim.value!!.step)
    }

    @Test fun backWhileTheBoltWakesTheDroidStillLeavesAWayForward() {
        make(Roster())
        vm.beginClaim()
        vm.claimPick(radio.find("AA:BB:CC:DD:EE:FF")); advance(10)
        vm.claimConfirm(); vm.claimBoltSeated()
        vm.claimBack(); advance(3_000)
        assertEquals(ClaimStep.IDENTIFY, vm.claim.value!!.step)
        vm.claimConfirm(); assertEquals(ClaimStep.BUILD, vm.claim.value!!.step)
    }

    @Test fun cancellingAnUnclaimedDroidDropsTheLink() {
        make(Roster())
        vm.beginClaim()
        vm.claimPick(radio.find("AA:BB:CC:DD:EE:FF")); advance(10)
        vm.claimCancel(); advance(10)
        assertNull(vm.claim.value)
        assertEquals(LinkState.DISCONNECTED, link.state.value)
    }

    @Test fun retryReconnects() {
        make(Roster())
        vm.beginClaim()
        link.answers = false
        vm.claimPick(radio.find("AA:BB:CC:DD:EE:FF"))
        assertEquals(LinkState.CONNECTING, link.state.value)
        link.answers = true
        vm.claimRetryLink()
        assertEquals(2, link.connects)
        assertEquals(LinkState.READY, link.state.value)
    }

    @Test fun nothingToSaveWithoutATarget() {
        make(Roster())
        vm.claimSave(); vm.claimBoltSeated(); vm.claimRetryLink()
        vm.beginClaim(); vm.claimSave()
        assertTrue(vm.roster.value.droids.isEmpty())
    }
}

@RunWith(RobolectricTestRunner::class)
class DriveTest : VmHarness() {
    private fun wheels() = link.motors().filter { it.first != Motor.HEAD.id && it.third > 0 }

    @Test fun nothingIsSentWhileDisconnected() {
        make()
        vm.setArcade(0f, 1f); advance(500)
        assertTrue(link.sent.isEmpty())
    }

    @Test fun forwardDrivesBothWheelsForward() {
        make(); connected()
        vm.setArcade(0f, 1f); advance(200)
        val w = wheels()
        assertTrue(w.any { it.first == Motor.LEFT.id && it.second })
        assertTrue(w.any { it.first == Motor.RIGHT.id && it.second })
        link.sent.clear()
        vm.setArcade(0f, 0f); advance(200)
        assertTrue(link.motors().filter { it.first != Motor.HEAD.id }.all { it.third == 0 })
        assertTrue(link.motors().isNotEmpty())
    }

    @Test fun twoSticksHardOverTurnWhileDriving() {
        make(); vm.updateSettings { it.copy(mix = MixMode.SPLIT) }; connected()
        // full forward on one stick, full left on the other: the right wheel drives and the left one doesn't
        vm.setSplit(1f, null); vm.setSplit(null, -1f); advance(200)
        val w = wheels()
        assertTrue(w.any { it.first == Motor.RIGHT.id && it.second })
        assertTrue(w.none { it.first == Motor.LEFT.id })
        // easing the steering off brings the left wheel back in
        vm.setSplit(null, 0f); advance(200)
        assertTrue(wheels().any { it.first == Motor.LEFT.id && it.second })
        // a gentler setting keeps both wheels turning through the arc, the inside one slower
        vm.updateSettings { it.copy(arcTurn = 0.3f) }
        link.sent.clear()
        vm.setSplit(null, -1f); advance(200)
        val left = link.motors().last { it.first == Motor.LEFT.id }
        assertTrue(left.second && left.third >= vm.settings.value.driveStart)
        assertEquals(0.3f, make(null).settings.value.arcTurn, 0.001f)
    }

    @Test fun reversingStopsTheOldDirectionFirst() {
        make(); connected()
        vm.setArcade(0f, 1f); advance(200); link.sent.clear()
        vm.setArcade(0f, -1f); advance(200)
        val left = link.motors().filter { it.first == Motor.LEFT.id }
        assertEquals(Triple(Motor.LEFT.id, true, 0), left.first())
        assertTrue(left.last().let { !it.second && it.third > 0 })
    }

    @Test fun aQuickReversePausesAtStop() {
        make(); connected()
        vm.setArcade(0f, 1f); advance(200); link.sent.clear()
        vm.setArcade(0f, -1f); advance(80)
        // stopped at once, and not yet thrown the other way
        val soon = link.motors().filter { it.first == Motor.LEFT.id }
        assertEquals(listOf(Triple(Motor.LEFT.id, true, 0)), soon)
        advance(120)
        assertTrue(link.motors().last { it.first == Motor.LEFT.id }.let { !it.second && it.third > 0 })
        // going back to the way it was rolling doesn't wait
        vm.setArcade(0f, 0f); advance(40); link.sent.clear()
        vm.setArcade(0f, -1f); advance(80)
        assertTrue(link.motors().any { it.first == Motor.LEFT.id && !it.second && it.third > 0 })
        // with the pause at zero it reverses in one pass, and the setting is kept
        vm.updateSettings { it.copy(reversePauseMs = 0) }
        link.sent.clear()
        vm.setArcade(0f, 1f); advance(40)
        assertTrue(link.motors().any { it.first == Motor.LEFT.id && it.second && it.third > 0 })
        assertEquals(0, make(null).settings.value.reversePauseMs)
    }

    @Test fun aNewRoutineStartsWithAScriptThatRuns() {
        make()
        vm.newRoutine()
        val parsed = io.droidremote.protocol.RoutineParser.parse(vm.draft.value.text)
        assertTrue(parsed.errors.toString(), parsed.ok)
        // it shows the commands rather than a blank page
        for (word in listOf("volume", "sound", "dome left", "dome center", "leds manual", "led on", "loop", "end", "forward", "back", "spin", "drive", "wait", "stop", "script")) {
            assertTrue(word, vm.draft.value.text.contains(word))
        }
        assertTrue(parsed.steps.size > 12)
    }

    @Test fun holdingStillSendsNothingMore() {
        make(); connected()
        vm.setArcade(0f, 1f); advance(200)
        val n = link.sent.size
        advance(1_000)
        assertEquals(n, link.sent.size)
    }

    @Test fun aSavedTankModeBecomesOneStick() {
        make { putString("mix", "TANK") }
        assertEquals(MixMode.ARCADE, vm.settings.value.mix)
    }

    @Test fun theDomeKeysTurnItWhileHeld() {
        make(); connected()
        vm.updateSettings { it.copy(domeViaMotor2 = true) }
        vm.holdDome(-1, true); advance(200)
        assertEquals(-1, vm.domeHeld.value)
        assertTrue(link.motors().any { it.first == Motor.HEAD.id && it.third > 0 })
        vm.holdDome(-1, false); advance(400)
        assertEquals(0, vm.domeHeld.value)
        vm.holdDome(1, true); vm.emergencyStop(); advance(50)
        assertEquals(0, vm.domeHeld.value)
    }

    @Test fun splitModeMixesTwoSticks() {
        make(); connected()
        vm.updateSettings { it.copy(mix = MixMode.SPLIT) }
        vm.setSplit(1f, null); vm.setSplit(null, 0f); advance(200)
        assertEquals(2, wheels().map { it.first }.toSet().size)
    }

    @Test fun swappedWheelsAndInvertedDome() {
        make(); connected()
        vm.updateSettings { it.copy(swapWheels = true, invertDome = true, digitalDrive = false) }
        vm.setArcade(1f, 0f); advance(200)
        // turning right normally drives the left wheel forward; swapped, the right one goes forward
        assertTrue(wheels().any { it.first == Motor.RIGHT.id && it.second })
        link.sent.clear()
        vm.setArcade(0f, 0f); vm.setDome(1f); advance(200)
        assertTrue(link.sent.any { it.contentEquals(Frames.rotateHead(left = true, speed = it.getOrElse(7) { 0 }.toInt() and 0xFF, rampMs = 150)) })
    }

    @Test fun domeViaMotorTwoUsesTheMotorCommand() {
        make(); connected()
        vm.updateSettings { it.copy(domeViaMotor2 = true) }
        vm.setDome(-1f); advance(200)
        assertTrue(link.motors().any { it.first == Motor.HEAD.id && !it.second && it.third > 0 })
    }

    @Test fun nudgeTurnsTheDomeBriefly() {
        make(); connected()
        vm.nudgeDome(1); advance(200)
        val turned = link.sent.size
        assertTrue(turned > 0)
        advance(400)
        assertTrue(link.sent.size > turned) // the stop
        vm.nudgeDome(-1); vm.nudgeDome(-1); advance(600)
    }

    @Test fun parkingLocksTheWheelsButNotTheDome() {
        make(); connected()
        vm.setArcade(0f, 1f); advance(200)
        vm.setParked(true); advance(200)
        assertTrue(vm.roster.value.active!!.parked)
        link.sent.clear()
        vm.setArcade(0f, 1f); vm.setDome(1f); advance(200)
        assertTrue(wheels().isEmpty())
        assertTrue(link.sent.isNotEmpty())
        // a wheel frame that slips through the loop is still held by the gate
        assertFalse(link.gate(Frames.motor(io.droidremote.protocol.Direction.FORWARD, Motor.LEFT, 200)))
        vm.setParked(false)
        assertFalse(vm.roster.value.active!!.parked)
        make(Roster()).setParked(true) // no droid: nothing to park
    }

    @Test fun emergencyStopZeroesEverything() {
        make(); connected()
        vm.setArcade(0f, 1f); advance(200); link.sent.clear()
        vm.emergencyStop(); advance(10)
        assertEquals(6, link.motors().count { it.third == 0 })
        assertTrue(link.has(Frames.rotateHead(true, 0, 0)))
    }

    @Test fun gamepadFollowsTheMixMode() {
        make(); connected()
        vm.onGamepadSticks(0f, -1f, 0.5f, 0f); vm.onGamepadTriggers(0f, 1f); advance(200)
        assertEquals(2, wheels().map { it.first }.toSet().size)
        vm.updateSettings { it.copy(mix = MixMode.SPLIT, domeViaMotor2 = true) }
        vm.onGamepadSticks(0f, 0f, 0f, 0f); vm.onGamepadTriggers(0f, 0f); advance(400)
        link.sent.clear()
        // two sticks: the right one steers, so only a trigger is left to turn the dome
        vm.onGamepadSticks(0f, -1f, 1f, 0f); advance(200)
        assertTrue(wheels().isNotEmpty())
        assertTrue(link.motors().none { it.first == Motor.HEAD.id && it.third > 0 })
        vm.onGamepadTriggers(1f, 0f); advance(200)
        assertTrue(link.motors().any { it.first == Motor.HEAD.id && it.third > 0 })
    }

    @Test fun gamepadButtonsDoWhatTheyAreBoundTo() {
        make(); connected()
        assertEquals(PadBindings.DEFAULT, vm.padBindings.value)
        // out of the box L1 stops everything
        vm.setArcade(0f, 1f); advance(200); link.sent.clear()
        vm.padKey(PadButton.L1, true); vm.padKey(PadButton.L1, false); advance(10)
        assertEquals(PadButton.L1, vm.padPressed.value)
        assertTrue(link.has(Frames.rotateHead(true, 0, 0)))
        // rebound to hold the dome left, it turns the dome for as long as it's down
        vm.bindPad(PadButton.L1, PadAction.DOME_LEFT)
        link.sent.clear()
        vm.padKey(PadButton.L1, true); advance(200)
        assertEquals(-1, vm.domeHeld.value)
        vm.padKey(PadButton.L1, false); advance(400)
        assertEquals(0, vm.domeHeld.value)
        // a drive action holds a direction key
        vm.bindPad(PadButton.A, PadAction.FORWARD)
        vm.padKey(PadButton.A, true); advance(200)
        assertTrue(Pad.FORWARD in vm.pads.value)
        vm.padKey(PadButton.A, false); advance(200)
        assertTrue(vm.pads.value.isEmpty())
        // every one-shot action runs without complaint, bound to one button in turn
        PadAction.entries.filterNot { it.hold }.forEach { a ->
            vm.bindPad(PadButton.B, a); vm.padKey(PadButton.B, true); vm.padKey(PadButton.B, false); advance(50)
        }
        assertEquals(PadAction.STOP_ROUTINE, vm.padBindings.value[PadButton.B])
    }

    @Test fun gamepadBindingsAreKeptAndCanBeReset() {
        make()
        vm.bindPad(PadButton.Y, PadAction.PARK)
        assertEquals(PadAction.PARK, make(null).padBindings.value[PadButton.Y])
        assertEquals(PadBindings.DEFAULT[PadButton.A], vm.padBindings.value[PadButton.A])
        vm.resetPadBindings()
        assertEquals(PadBindings.DEFAULT, make(null).padBindings.value)
        // a mangled or outdated entry falls back to that button's default, not the whole map
        assertEquals(PadBindings.DEFAULT, PadBindings.decode("Y=WARP;NOPE=STOP;garbage"))
        assertEquals(PadAction.PARK, PadBindings.decode(PadBindings.encode(PadBindings.DEFAULT + (PadButton.Y to PadAction.PARK)))[PadButton.Y])
        assertEquals(PadButton.A, PadButton.ofKey(android.view.KeyEvent.KEYCODE_BUTTON_A))
        assertNull(PadButton.ofKey(android.view.KeyEvent.KEYCODE_SPACE))
    }

    @Test fun inButtonsModeTheDpadDrivesWhateverItIsBoundTo() {
        make(); connected()
        vm.updateSettings { it.copy(mix = MixMode.BUTTONS) }
        vm.padKey(PadButton.UP, true); advance(200)
        assertTrue(Pad.FORWARD in vm.pads.value)
        vm.padKey(PadButton.UP, false); advance(200)
        assertTrue(vm.pads.value.isEmpty())
    }
}

@RunWith(RobolectricTestRunner::class)
class CalibrationVmTest : VmHarness() {
    @Test fun needsAConnection() {
        make()
        vm.startCalibration(DroidViewModel.CalTarget.DRIVE)
        assertNull(vm.calibration.value)
        assertEquals("Connect to a droid first.", vm.calibrationNote.value)
    }

    @Test fun refusesDriveWhileParked() {
        make(twoDroids(parked = true)); connected()
        vm.startCalibration(DroidViewModel.CalTarget.DRIVE)
        assertNull(vm.calibration.value)
        assertTrue(vm.calibrationNote.value!!.startsWith("Unpark"))
        vm.startCalibration(DroidViewModel.CalTarget.DOME)
        advance(50)
        assertNotNull(vm.calibration.value)
    }

    @Test fun holdingRampsUpAndLettingGoSaves() {
        make(); connected()
        vm.startCalibration(DroidViewModel.CalTarget.DRIVE)
        advance(Calibrate.STEP_MS * 20 + 10)
        val at = vm.calibration.value!!.second
        assertTrue(at > Calibrate.FROM)
        // spins in place: left forward, right backward
        assertTrue(link.motors().any { it.first == Motor.LEFT.id && it.second && it.third > 0 })
        assertTrue(link.motors().any { it.first == Motor.RIGHT.id && !it.second && it.third > 0 })
        vm.finishCalibration()
        assertEquals(Calibrate.result(at), vm.settings.value.driveStart)
        assertEquals(Calibrate.result(at), vm.roster.value.active!!.calibration.driveStart)
        assertTrue(vm.calibrationNote.value!!.startsWith("Drive start power set"))
    }

    @Test fun domeCalibrationSetsDomeStart() {
        make(); connected()
        vm.startCalibration(DroidViewModel.CalTarget.DOME)
        advance(Calibrate.STEP_MS * 15 + 10)
        vm.finishCalibration()
        assertTrue(vm.settings.value.domeStart > Calibrate.FROM)
    }

    @Test fun aTapSavesNothing() {
        make(); connected()
        vm.startCalibration(DroidViewModel.CalTarget.DRIVE)
        advance(10)
        vm.finishCalibration()
        assertEquals(120, vm.settings.value.driveStart)
        assertTrue(vm.calibrationNote.value!!.startsWith("Let go too soon"))
        vm.finishCalibration() // nothing running
    }

    @Test fun neverTurningLeavesTheOldValue() {
        make(); connected()
        vm.startCalibration(DroidViewModel.CalTarget.DOME)
        advance(Calibrate.STEP_MS * 80)
        assertNull(vm.calibration.value)
        assertEquals(110, vm.settings.value.domeStart)
        assertTrue(vm.calibrationNote.value!!.contains("didn't turn"))
    }

    @Test fun parkingCancelsDriveCalibration() {
        make(); connected()
        vm.startCalibration(DroidViewModel.CalTarget.DRIVE); advance(200)
        vm.setParked(true)
        assertNull(vm.calibration.value)
    }
}

@RunWith(RobolectricTestRunner::class)
class SoundLightTest : VmHarness() {
    @Test fun soundsAndVolume() {
        make(); connected()
        vm.playRandom(3); vm.playTrack(2, 4); vm.cycleTrack(); vm.requestFirmware(); vm.centerDome()
        vm.setVolume(99); advance(10)
        assertTrue(link.has(Frames.playRandom(3)))
        Frames.playTrack(2, 4).forEach { assertTrue(link.has(it)) }
        assertTrue(link.has(Frames.cycleTrack()))
        assertTrue(link.has(Frames.firmwareInfo()))
        assertTrue(link.has(Frames.centerHead()))
        assertTrue(link.has(Frames.volume(31)))
        assertEquals(31, vm.volume.value)
        assertEquals(31, vm.roster.value.active!!.calibration.volume)
    }

    @Test fun silentTracksAreKeptPerChip() {
        make()
        vm.toggleSilent(1, 5)
        assertTrue(vm.silentTracks.value.isSilent(1, 1, 5))
        assertFalse(vm.silentTracks.value.isSilent(2, 1, 5))
        assertTrue(make(null).silentTracks.value.of(1).contains(Track(1, 5)))
        vm.toggleSilent(1, 5)
        assertFalse(vm.silentTracks.value.isSilent(1, 1, 5))
        make(Roster()).toggleSilent(1, 1)
        assertTrue(vm.silentTracks.value.byChip.isEmpty())
    }

    @Test fun ledsToggleAndReturnToAuto() {
        make(); connected()
        vm.toggleLed(RUnitLed.HEAD_LEFT); advance(10)
        assertEquals(RUnitLed.HEAD_LEFT, vm.ledsOn.value)
        assertTrue(link.has(Frames.ledOn(RUnitLed.HEAD_LEFT)))
        vm.toggleLed(RUnitLed.HEAD_LEFT); advance(10)
        assertEquals(0, vm.ledsOn.value)
        assertTrue(link.has(Frames.ledOff(RUnitLed.HEAD_LEFT)))
        vm.toggleLed(RUnitLed.HEAD_LEFT); vm.allLedsManual(); vm.ledsAuto(); advance(10)
        assertEquals(0, vm.ledsOn.value)
        assertTrue(link.has(Frames.enableHeadLeds(0xFF)))
        assertTrue(link.has(Frames.disableHeadLeds(0xFF)))
    }

    @Test fun rawHex() {
        make(); connected()
        assertFalse(vm.sendRaw("zz"))
        assertTrue(vm.sendRaw("27 42 0f"))
        advance(10)
        assertTrue(link.has(byteArrayOf(0x27, 0x42, 0x0f)))
    }

    @Test fun lightCheckWalksEachLight() {
        make(); connected()
        vm.startLightCheck(); advance(10)
        val check = vm.lightCheck.value!!
        assertEquals(DOME_LIGHT_BITS.first(), check.bit)
        assertTrue(link.has(Frames.ledOn(DOME_LIGHT_BITS.first())))
        vm.lightCheckBack() // already at the first light
        assertEquals(0, vm.lightCheck.value!!.step)
        vm.answerLightCheck(LightSpot.LEFT)
        vm.lightCheckBack()
        assertEquals(0, vm.lightCheck.value!!.step)
        vm.answerLightCheck(LightSpot.LEFT); vm.answerLightCheck(LightSpot.MID); advance(400)
        vm.saveLightCheck() // not done yet
        assertNotNull(vm.lightCheck.value)
        vm.answerLightCheck(LightSpot.NONE); advance(10)
        assertTrue(vm.lightCheck.value!!.done)
        vm.answerLightCheck(LightSpot.LEFT) // past the end: ignored
        vm.saveLightCheck()
        assertNull(vm.lightCheck.value)
        val saved = vm.domeLights.value[check.dome]!!
        assertEquals(LightSpot.NONE, saved[DOME_LIGHT_BITS.last()])
        assertEquals(saved, make(null).domeLights.value[check.dome])
        vm.forgetDomeLights(check.dome)
        assertNull(vm.domeLights.value[check.dome])
    }

    @Test fun lightCheckNeedsAnAstromechAndALink() {
        make()
        vm.startLightCheck()
        assertNull(vm.lightCheck.value)
        make(Roster(listOf(SavedDroid(BB, "BB", 0x02, build = DroidBuild.defaultFor(io.droidremote.roster.DroidLine.BB))), BB)); connected()
        vm.startLightCheck()
        assertNull(vm.lightCheck.value)
        make(Roster()); vm.startLightCheck()
        assertNull(vm.lightCheck.value)
    }

    @Test fun cancellingTheCheckRestoresTheLights() {
        make(); connected()
        vm.startLightCheck(); advance(1_000)
        vm.cancelLightCheck(); advance(10)
        assertNull(vm.lightCheck.value)
        assertTrue(link.has(Frames.enableHeadLeds(0xFF)))
        vm.answerLightCheck(LightSpot.LEFT); vm.lightCheckBack(); vm.saveLightCheck()
    }
}

@RunWith(RobolectricTestRunner::class)
class ScriptTest : VmHarness() {
    @Test fun anUnknownScriptAsksWhetherTheWheelsMoved() {
        make(); connected()
        vm.runScript(4); advance(10)
        assertTrue(link.has(Frames.script(4)))
        assertEquals(4, vm.scriptAsk.value)
        vm.markScript(4, false)
        assertNull(vm.scriptAsk.value)
        assertEquals(setOf(4), vm.roster.value.active!!.stillScripts)
        vm.runScript(4)
        assertNull(vm.scriptAsk.value) // known now
        vm.markScript(4, null)
        assertTrue(vm.roster.value.active!!.scriptMoves.isEmpty())
        vm.runScript(5); vm.dismissScriptAsk()
        assertNull(vm.scriptAsk.value)
    }

    @Test fun parkedOnlyRunsStillScripts() {
        make(twoDroids(parked = true, moves = mapOf(4 to false, 6 to true))); connected()
        vm.runScript(6); advance(10)
        assertFalse(link.has(Frames.script(6)))
        assertTrue(vm.log.value.last().contains("parked"))
        vm.runScript(4); advance(10)
        assertTrue(link.has(Frames.script(4)))
        assertNull(vm.scriptAsk.value)
    }

    @Test fun markWithoutADroidIsIgnored() {
        make(Roster())
        vm.markScript(1, true)
        assertTrue(vm.roster.value.droids.isEmpty())
    }
}

@RunWith(RobolectricTestRunner::class)
class RoutineVmTest : VmHarness() {
    @Test fun oldTextBecomesMyRoutine() {
        make(seed = { putString("routine_text", "sound 1\n") })
        assertEquals(listOf("My routine"), vm.routines.value.saved.map { it.name })
        assertEquals("My routine", vm.draft.value.source)
        assertFalse(prefs.contains("routine_text"))
    }

    @Test fun aPresetLeftInTheOldBoxIsDropped() {
        make(seed = { putString("routine_text", PRESET_ROUTINES.values.first()) })
        assertTrue(vm.routines.value.saved.isEmpty())
        assertEquals(PRESET_ROUTINES.keys.first(), vm.draft.value.source)
    }

    @Test fun editSaveReopenDelete() {
        make()
        vm.newRoutine()
        assertNull(vm.draft.value.source)
        vm.setDraftName("Spin")
        vm.setDraftText("forward 150 300\n")
        assertTrue(vm.saveDraft())
        assertEquals("Spin", vm.draft.value.source)
        assertFalse(vm.draft.value.dirty(vm.routines.value))
        // survives a restart, and reopens where it was
        val again = make(null)
        assertEquals("Spin", again.draft.value.source)
        assertEquals("forward 150 300\n", again.routines.value.find("Spin")!!.text)

        vm.setDraftName("x".repeat(80))
        assertEquals(io.droidremote.protocol.RoutineBook.MAX_NAME, vm.draft.value.name.length)
        vm.setDraftName(PRESET_ROUTINES.keys.first())
        assertFalse(vm.saveDraft())
        assertTrue(vm.log.value.last().substringAfter("  ").startsWith("Can't save"))

        vm.openRoutine("Spin")
        vm.deleteDraft()
        assertNull(vm.routines.value.find("Spin"))
        assertNull(vm.draft.value.source)
        vm.deleteDraft() // nothing of the owner's open
    }

    @Test fun deleteOpensTheNextOwnRoutine() {
        make()
        vm.newRoutine(); vm.setDraftName("A"); vm.saveDraft()
        vm.newRoutine(); vm.setDraftName("B"); vm.saveDraft()
        vm.deleteDraft()
        assertEquals("A", vm.draft.value.source)
    }

    @Test fun aPresetOpensAsACopy() {
        make()
        val preset = PRESET_ROUTINES.keys.first()
        vm.openRoutine(preset)
        assertEquals("$preset (mine)", vm.draft.value.name)
        assertTrue(vm.saveDraft())
        assertNotNull(vm.routines.value.find("$preset (mine)"))
        vm.openRoutine("no such routine")
        assertEquals("$preset (mine)", vm.draft.value.source)
    }

    @Test fun runningARoutineSendsItsSteps() {
        make(); connected()
        vm.runRoutine("t", """
            sound 2
            sound 3 4
            volume 10
            led on 1
            led off all
            leds auto
            leds manual 2
            script 4
            raw 27 42 0f
            dome center
            loop 2
              wait 50
            end
            forward 160 200
            back 160 200
            spin left 160 200
            drive 150 -150 200
            dome left 150 200
            stop
        """.trimIndent())
        assertEquals("t", vm.routineRunning.value)
        advance(5_000)
        assertNull(vm.routineRunning.value)
        assertTrue(link.has(Frames.playRandom(2)))
        Frames.playTrack(3, 4).forEach { assertTrue(link.has(it)) }
        assertTrue(link.has(Frames.volume(10)))
        assertEquals(10, vm.volume.value)
        assertTrue(link.has(Frames.script(4)))
        assertTrue(link.has(Frames.centerHead()))
        assertTrue(link.has(byteArrayOf(0x27, 0x42, 0x0f)))
        assertTrue(link.motors().any { it.first == Motor.LEFT.id && it.third > 0 })
    }

    @Test fun badRoutinesAndNoLinkDoNothing() {
        make()
        vm.runRoutine("bad", "fly away")
        assertTrue(vm.log.value.last().substringAfter("  ").startsWith("Routine:"))
        vm.runRoutine("ok", "sound 1")
        assertNull(vm.routineRunning.value)
        assertEquals("Connect to a droid first", vm.log.value.last().substringAfter("  "))
    }

    @Test fun runSavedTestDraftAndStop() {
        make(); connected()
        vm.runSaved("missing")
        assertNull(vm.routineRunning.value)
        vm.runSaved(PRESET_ROUTINES.keys.first())
        assertEquals(PRESET_ROUTINES.keys.first(), vm.routineRunning.value)
        vm.stopRoutine(); advance(10)
        assertNull(vm.routineRunning.value)
        vm.newRoutine(); vm.setDraftName(" "); vm.setDraftText("wait 5000")
        vm.testDraft()
        assertEquals("Routine", vm.routineRunning.value)
        vm.startCalibration(DroidViewModel.CalTarget.DOME) // calibrating stops a routine
        assertNull(vm.routineRunning.value)
    }
}

@RunWith(RobolectricTestRunner::class)
class BeaconArtTest : VmHarness() {
    @Test fun beacons() {
        make()
        vm.startLocationBeacon(3, 2, 60)
        assertEquals("Location 3", vm.beaconActive.value)
        assertTrue(radio.beacons.last().contentEquals(Beacons.location(3, 2, 60)))
        vm.stopBeacon()
        assertNull(vm.beaconActive.value)
        vm.startDroidBeacon(0x0B, 5)
        assertEquals("Droid 0x0b", vm.beaconActive.value)
        radio.beaconOk = false
        vm.startDroidBeacon(1, 1)
        assertNull(vm.beaconActive.value)
        vm.startLocationBeacon(1, 1, 1)
        assertNull(vm.beaconActive.value)
    }

    @Test fun bundledArtLoads() {
        make()
        repeat(100) { if (vm.drawingArt.value.pieces.isEmpty()) { Thread.sleep(50); settle() } }
        assertTrue(vm.drawingArt.value.pieces.isNotEmpty())
    }

    @Test fun usingOwnArtIsRemembered() {
        make()
        vm.setUseArt(false)
        assertFalse(vm.useArt.value)
        assertFalse(make(null).useArt.value)
        vm.importArt(emptyList())
        assertNull(vm.artReport.value)
    }

    @Test fun clearingArtReports() {
        make()
        vm.clearArt()
        repeat(100) { if (vm.artReport.value == null) { Thread.sleep(20); settle() } }
        assertTrue(vm.artReport.value!!.contains("removed"))
        assertTrue(vm.partArt.value.pieces.isEmpty())
    }

    @Test fun importingArtFromFiles() {
        make()
        val dir = java.io.File(app.cacheDir, "in").apply { mkdirs() }
        val good = java.io.File(dir, "dome-r.svg").apply { writeText("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 10 10"><rect class="body" width="10" height="10"/></svg>""") }
        val bad = java.io.File(dir, "notes.txt").apply { writeText("hi") }
        vm.importArt(listOf(android.net.Uri.fromFile(good), android.net.Uri.fromFile(bad)))
        repeat(100) { if (vm.artReport.value == null) { Thread.sleep(20); settle() } }
        val report = vm.artReport.value!!
        assertTrue(report, report.contains("Added 1") || report.contains("Skipped"))
    }
}

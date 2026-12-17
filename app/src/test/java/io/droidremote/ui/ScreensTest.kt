package io.droidremote.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import io.droidremote.BB
import io.droidremote.DroidViewModel
import io.droidremote.MixMode
import io.droidremote.R5
import io.droidremote.ble.LinkState
import io.droidremote.protocol.Beacons
import io.droidremote.protocol.Frames
import io.droidremote.protocol.Motor
import io.droidremote.protocol.PRESET_ROUTINES
import io.droidremote.protocol.RUnitLed
import io.droidremote.roster.DOME_LIGHT_BITS
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.DroidLine
import io.droidremote.roster.Roster
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val PHONE = "w411dp-h891dp-xxhdpi"

/** Taps the first node with this text, scrolling a plain scrolling column to it. */
private fun UiHarness.tapFirst(text: String) {
    val n = rule.onAllNodesWithText(text).onFirst()
    runCatching { n.performScrollTo() }
    n.performClick(); idle()
}

/** Picks a drive mode from the drop-down on the Drive screen. */
private fun UiHarness.driveMode(label: String) {
    rule.onNodeWithContentDescription("Drive mode:", substring = true).performScrollTo().performClick(); idle()
    rule.onNodeWithText(label).performClick(); idle()
}

private fun UiHarness.back() { rule.onNodeWithContentDescription("Back").performClick(); idle() }

private fun UiHarness.gauge(label: String, value: Float) {
    rule.onNodeWithContentDescription(label).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
    idle()
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class DroidsTabTest : UiHarness() {
    @Test fun firstRunLandsOnClaim() {
        make(Roster()); show(null)
        rule.onNodeWithText("No droids yet", substring = true).assertIsDisplayed()
        rule.onAllNodesWithText("Claim a droid").onFirst().performClick(); idle()
        assertNotNull(vm.claim.value)
    }

    @Test fun withoutPermissionTheButtonsAsk() {
        var asked = 0
        make(); show(Dest.Droids, permissionsOk = false) { asked++ }
        rule.onNodeWithText("Bluetooth and location access", substring = true).assertIsDisplayed()
        tap("Allow")
        tapFirst("Connect")
        tapFirst("Claim a droid")
        tap("Who's nearby?")
        assertEquals(4, asked)
        assertEquals(0, link.connects)
    }

    @Test fun selectExpandRenameRelease() {
        make(); show(Dest.Droids)
        tap("BB-3X")
        assertEquals(BB, vm.roster.value.activeAddress)
        rule.onNodeWithText("Start power", substring = true).assertIsDisplayed()
        // Rename's dialog holds a text field, and Robolectric never goes idle with one in a dialog window;
        // renaming itself is covered in RosterVmTest.
        vm.renameDroid(BB, "BEEBEE"); idle()
        tap("Release")
        rule.onNodeWithText("Release BEEBEE?").assertIsDisplayed()
        tap("Keep it")
        assertNotNull(vm.roster.value.find(BB))
        tap("Release"); rule.onAllNodesWithText("Release")[1].performClick(); idle()
        assertNull(vm.roster.value.find(BB))
    }

    @Test fun connectFromARowAndNearbyScan() {
        make(); show(Dest.Droids)
        tap("Who's nearby?")
        assertTrue(radio.scanning)
        radio.find(BB, rssi = -40); idle()
        rule.onNodeWithText("In range", substring = true).assertIsDisplayed()
        rule.onAllNodesWithText("Connect")[1].performClick(); idle()
        assertEquals(BB, link.device?.address)
        rule.onNodeWithText("Connected", substring = true).assertIsDisplayed()
        rule.onAllNodesWithText("Disconnect")[0].performClick(); idle()
        assertEquals(LinkState.DISCONNECTED, link.state.value)
        link.answers = false
        vm.connectActive(); idle()
        rule.onAllNodesWithText("Connecting", substring = true).onFirst().assertIsDisplayed()
    }

    @Test fun buildSheetFromTheRow() {
        make(roster(build = DroidBuild())); show(Dest.Droids)
        tap("R5-K7")
        tap("Edit build")
        rule.onNodeWithText("Build sheet").assertIsDisplayed()
        tap("Cancel")
        assertNull(vm.buildEdit.value)
        // back on the list, the droid's row is still open
        tap("Edit build")
        rule.onNode(hasText("Jet attachments")).performSemanticsAction(SemanticsActions.OnClick); idle()
        tap("Save build")
        assertTrue(io.droidremote.roster.Accessory.JETS in vm.roster.value.active!!.build!!.accessories)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class DriveTabTest : UiHarness() {
    @Test fun buttonsAndSticks() {
        make(); show(Dest.Drive); connect()
        listOf("Center dome", "Chatter", "Happy", "Scared", "Alert").forEach(::tap)
        assertTrue(link.has(Frames.centerHead()))
        listOf(1, 2, 7, 5).forEach { assertTrue(link.has(Frames.playRandom(it))) }
        rule.onNodeWithContentDescription("Drive stick").performTouchInput { down(center); moveTo(topCenter) }
        idleFor(300)
        assertTrue(link.motors().any { it.first == Motor.LEFT.id && it.second && it.third > 0 })
        rule.onNodeWithContentDescription("Drive stick").performTouchInput { up() }
        idleFor(300)
        rule.onNodeWithContentDescription("Dome stick").performTouchInput { down(center); moveTo(centerRight); up() }
        tapFirst("Stop")
        assertTrue(link.motors().count { it.third == 0 } >= 6)
    }

    @Test fun parkedLocksTheSticks() {
        make(); show(Dest.Drive)
        rule.onNodeWithText("Parked").performClick(); idle()
        assertTrue(vm.roster.value.active!!.parked)
        rule.onNodeWithText("Wheels locked", substring = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("Drive stick, locked while parked").assertIsDisplayed()
        rule.onNodeWithText("Not connected, parked").assertIsDisplayed()
        connect()
        rule.onNodeWithText("Connected, parked").assertIsDisplayed()
    }

    @Test fun mixModesChangeTheSticks() {
        make(); show(Dest.Drive)
        driveMode("Split")
        assertEquals(MixMode.SPLIT, vm.settings.value.mix)
        rule.onNodeWithContentDescription("Steer stick").assertIsDisplayed()
        rule.onNodeWithContentDescription("Forward and back stick").performTouchInput { down(center); moveTo(topCenter); up() }
        rule.onNodeWithContentDescription("Steer stick").performTouchInput { down(center); moveTo(centerLeft); up() }
        driveMode("Tank")
        rule.onNodeWithContentDescription("Left wheel stick").performTouchInput { down(center); moveTo(topCenter); up() }
        rule.onNodeWithContentDescription("Right wheel stick").performTouchInput { down(center); moveTo(bottomCenter); up() }
        rule.onAllNodes(hasContentDescription("Dome stick")).onFirst().performTouchInput { down(center); moveTo(centerLeft); up() }
        gauge("Top speed", 0.5f)
        assertEquals(0.5f, vm.settings.value.maxPower, 0.01f)
    }

    @Test fun buttonMode() {
        make(roster(build = DroidBuild().toggle(io.droidremote.roster.Accessory.JETS))); show(Dest.Drive); connect()
        driveMode("Buttons")
        assertEquals(MixMode.BUTTONS, vm.settings.value.mix)
        val fwd = rule.onNodeWithContentDescription("Forward")
        fwd.performTouchInput { down(center) }; idleFor(300)
        assertTrue(link.motors().any { it.first == Motor.LEFT.id && it.second && it.third > 0 })
        assertEquals(setOf(io.droidremote.Pad.FORWARD), vm.pads.value)
        fwd.performTouchInput { up() }; idleFor(300)
        assertTrue(vm.pads.value.isEmpty())
        rule.onNodeWithContentDescription("Turn dome left").performTouchInput { down(center) }; idleFor(200)
        rule.onNodeWithContentDescription("Turn dome left").performTouchInput { up() }; idle()
        tapFirst("Sound")
        assertTrue(link.has(Frames.playRandom(1)))
        tapFirst("Fire jets")
        assertTrue(link.has(Frames.playRandom(12)))
        vm.setParked(true); idle()
        rule.onNodeWithContentDescription("Forward, locked while parked").assertExists()
    }

    @Test fun buttonModeWithoutAnAccessory() {
        make(roster(build = DroidBuild())) { putString("mix", "BUTTONS") }; show(Dest.Drive)
        rule.onAllNodesWithText("No accessory").onFirst().assertIsNotEnabled()
    }

    @Test fun routineNameOnTheStopKey() {
        make(); show(Dest.Drive); connect()
        vm.runSaved(PRESET_ROUTINES.keys.first()); idle()
        rule.onNodeWithText("Stop ${PRESET_ROUTINES.keys.first()}").assertIsDisplayed()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w800dp-h411dp-xxhdpi")
class LandscapeTest : UiHarness() {
    @Test fun driveSideways() {
        make(); show(Dest.Drive)
        rule.onNodeWithContentDescription("Drive stick").assertIsDisplayed()
        driveMode("Tank")
        rule.onNodeWithContentDescription("Left wheel stick").assertIsDisplayed()
    }

    @Test fun sidewaysTheBarIsARailAndLightsSplit() {
        make(); show(Dest.Drive)
        rule.onNodeWithText("Lights").performClick(); idle()
        rule.onNodeWithContentDescription("Drawing of R5-K7", substring = true).assertIsDisplayed()
        // the keys sit beside the drawing rather than under it
        rule.onNodeWithText("Dome").assertIsDisplayed()
        tapFirst("Left")
        assertEquals(DOME_LIGHT_BITS.first(), vm.ledsOn.value and DOME_LIGHT_BITS.first())
    }

    @Test fun buildSheetSideways() {
        make(); show(Dest.Droids)
        tap("R5-K7"); tap("Fill in its build")
        rule.onNodeWithText("Save build").assertIsDisplayed()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class SoundTabTest : UiHarness() {
    @Test fun tracksPlayAndLongPressMarksSilent() {
        make(); show(Dest.Sounds); connect()
        tap("Next track in the last group played")
        assertTrue(link.has(Frames.cycleTrack()))
        rule.onAllNodesWithText("Random").onFirst().performClick(); idle()
        assertTrue(link.has(Frames.playRandom(1)))
        rule.onAllNodesWithText("3").onFirst().performClick(); idle()
        Frames.playTrack(1, 3).forEach { assertTrue(link.has(it)) }
        rule.onAllNodesWithText("6").onFirst().performTouchInput { longClick() }; idle()
        assertTrue(vm.silentTracks.value.isSilent(1, 1, 6))
        rule.onNode(androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "silent on this chip")).assertExists()
        gauge("Volume", 10f)
        assertEquals(10, vm.volume.value)
        rule.find("Thruster accessory").assertExists()
    }
}

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class LightsTabTest : UiHarness() {
    @Test fun lightsAndFigure() {
        make(); show(Dest.Lights); connect()
        rule.onNodeWithText("This drawing is a guess", substring = true).assertIsDisplayed()
        tapFirst("Left")
        assertEquals(DOME_LIGHT_BITS.first(), vm.ledsOn.value and DOME_LIGHT_BITS.first())
        tapFirst("Unmapped bits")
        tapFirst("Bit 32")
        rule.onNodeWithText("All lights").performScrollTo().performClick(); idle()
        assertEquals(RUnitLed.ALL, vm.ledsOn.value and RUnitLed.ALL)
        rule.onNodeWithText("All lights").performScrollTo().performClick(); idle()
        assertEquals(0, vm.ledsOn.value and RUnitLed.ALL)
        tapFirst("Freeze animation"); tapFirst("Auto")
        assertTrue(link.has(Frames.enableHeadLeds(0xFF)))
        val fig = rule.onNodeWithContentDescription("Drawing of R5-K7", substring = true)
        fig.performCustomAccessibilityActionWithLabel("Play a sound")
        assertTrue(link.has(Frames.playRandom(1)))
        fig.performCustomAccessibilityActionWithLabel("Turn dome left")
        fig.performTouchInput { click(center) }
        idleFor(500)
        tapFirst("Fill in its build")
        assertNotNull(vm.buildEdit.value)
    }

    @Test fun domeLightCheck() {
        make(roster(build = DroidBuild())); show(Dest.Lights)
        rule.onNodeWithText("Not checked on", substring = true).assertExists()
        tapFirst("Dome light check")
        rule.onNodeWithText("Connect to run the check.").assertExists()
        connect()
        tapFirst("Check this dome's lights")
        rule.onNodeWithText("Light 1 of 3").assertIsDisplayed()
        tapFirst("Middle")
        tapFirst("Back")
        tapFirst("Left"); tapFirst("Middle"); tapFirst("Nothing")
        rule.onNodeWithText("What the", substring = true).assertIsDisplayed()
        tapFirst("Start over"); tapFirst("Left"); tapFirst("Middle"); tapFirst("Right")
        tapFirst("Save")
        rule.onNodeWithText("Checked on", substring = true).assertExists()
        tapFirst("Dome light check")
        tapFirst("Check again"); tapFirst("Cancel")
        tapFirst("Dome light check")
        tapFirst("Forget")
        assertTrue(vm.domeLights.value.isEmpty())
    }

    @Test fun bbShowsEveryBit() {
        make(Roster(listOf(io.droidremote.roster.SavedDroid(BB, "BB", 0x02, build = DroidBuild.defaultFor(DroidLine.BB))), BB)); show(Dest.Lights)
        rule.onNodeWithText("Bit ${DOME_LIGHT_BITS.first()}").assertIsDisplayed()
        rule.onNodeWithText("Which lights a BB's head shows", substring = true).assertIsDisplayed()
    }

    @Test fun twoLightsInOneSpotGetTheirBits() {
        make(roster(build = DroidBuild()))
        val dome = DroidBuild().domeStyle
        prefs.edit().putString("dome_lights", io.droidremote.roster.DomeLights.encode(mapOf(dome to DOME_LIGHT_BITS.associateWith { io.droidremote.roster.LightSpot.MID }))).commit()
        make(null); show(Dest.Lights)
        rule.onNodeWithText("Middle (${DOME_LIGHT_BITS.first()})").assertIsDisplayed()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class RoutinesTabTest : UiHarness() {
    @Test fun runViewPlaysOnce() {
        make(); show(Dest.Routines)
        rule.onAllNodesWithText("Run").onFirst().assertIsDisplayed()
        connect()
        rule.onNodeWithText("None yet", substring = true).assertIsDisplayed()
        rule.onAllNodesWithText("Run")[0].performClick(); idle()
        assertEquals(PRESET_ROUTINES.keys.first(), vm.routineRunning.value)
        rule.onNodeWithText("Running").assertIsDisplayed()
        // the strip under every screen but Drive names it and stops it
        rule.onNodeWithText("Running ${PRESET_ROUTINES.keys.first()}").assertIsDisplayed()
        rule.onNodeWithContentDescription("Stop routine").performClick(); idle()
        assertNull(vm.routineRunning.value)
    }

    @Test fun storedScriptsAskAboutTheWheels() {
        make(); show(Dest.Routines); connect()
        tapFirst("Reactions")
        rule.onAllNodesWithText("Play").onFirst().performScrollTo().performClick(); idle()
        rule.onNodeWithText("Did the wheels move?").performScrollTo().assertIsDisplayed()
        tapFirst("Stayed put")
        rule.onAllNodesWithText("Stays put").onFirst().assertExists()
        rule.onAllNodesWithText("Play")[1].performScrollTo().performClick(); idle()
        tapFirst("Moved")
        rule.onAllNodesWithText("Play")[2].performScrollTo().performClick(); idle()
        tapFirst("Not sure")
        tapFirst("Forget answers")
        assertTrue(vm.roster.value.active!!.scriptMoves.isEmpty())
        vm.setParked(true); idle()
        rule.onAllNodesWithText("Not checked, held while parked").onFirst().assertExists()
    }

    @Test fun editPickSaveTestDelete() {
        make(); show(Dest.Routines)
        // a preset opens as a copy, on the editor's own page
        rule.onNodeWithText("Presets").assertExists()
        rule.onNodeWithContentDescription("Copy Shelf chatter").performScrollTo().performClick(); idle()
        assertEquals("Shelf chatter", vm.draft.value.source)
        rule.onNodeWithText("Edit routine").assertIsDisplayed()
        rule.onNodeWithText("Presets stay as they ship", substring = true).assertIsDisplayed()
        tapFirst("Commands")
        rule.onNodeWithText("loop <n> ... end", substring = true).assertExists()
        tapFirst("Hide help")
        rule.onNodeWithText("As the preset ships", substring = true).assertExists()
        rule.onAllNodesWithText("Save").onFirst().assertIsNotEnabled()
        rule.onAllNodes(hasSetTextAction())[1].performTextReplacement(PRESET_ROUTINES.getValue("Shelf chatter") + "\nsound 3\n"); idle()
        tapFirst("Save")
        assertNotNull(vm.routines.value.find("Shelf chatter (mine)"))
        // back in the list it's one of yours; going into it again keeps what's there
        back()
        rule.onNodeWithContentDescription("Edit Shelf chatter (mine)").performClick(); idle()
        assertEquals("Shelf chatter (mine)", vm.draft.value.source)
        back()
        tapFirst("New routine")
        assertNull(vm.draft.value.source)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextReplacement("Wiggle")
        fields[1].performTextReplacement("spin left 150 300\nsound 2\n"); idle()
        rule.onNodeWithText("Not saved", substring = true).assertExists()
        connect()
        tapFirst("Test")
        assertEquals("Wiggle", vm.routineRunning.value)
        tapFirst("Stop"); idle()
        tapFirst("Save")
        assertEquals("Wiggle", vm.draft.value.source)
        rule.onNodeWithText("Saved", substring = true).assertExists()
        tapFirst("Delete")
        tapFirst("Delete for good")
        assertNull(vm.routines.value.find("Wiggle"))
        // deleting leaves the editor
        rule.onNodeWithText("Presets").assertExists()
    }

    @Test fun errorsAndBadNamesShow() {
        make(); show(Dest.Routines)
        tapFirst("New routine")
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[1].performTextReplacement("fly away"); idle()
        rule.onNodeWithText("unknown command", substring = true).assertExists()
        rule.onAllNodesWithText("Test").onFirst().assertIsNotEnabled()
        fields[0].performTextReplacement(PRESET_ROUTINES.keys.first()); idle()
        rule.onAllNodesWithText("Save").onFirst().assertIsNotEnabled()
        back()
        rule.onAllNodesWithText("Has errors", substring = true).onFirst().assertDoesNotExist()
    }

    @Test fun aBrokenSavedRoutineSaysSoInRun() {
        make(seed = { putString("routine_text", "fly away") }); show(Dest.Routines)
        rule.onNodeWithText("Has errors: fix it in Edit").assertExists()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class BeaconsConsoleSetupTest : UiHarness() {
    @Test fun beacons() {
        make(); show(Dest.Beacons)
        tapFirst(Beacons.LOCATIONS.last().second)
        gauge("React at most every", 5f)
        gauge("Only react closer than", 40f)
        tapFirst("Broadcast location")
        assertEquals("Location ${Beacons.LOCATIONS.last().first}", vm.beaconActive.value)
        rule.onNodeWithText("Broadcasting", substring = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("Stop beacon").performClick(); idle()
        assertNull(vm.beaconActive.value)
        tapFirst("Another droid")
        tapFirst("Resistance")
        tapFirst("Broadcast droid")
        assertTrue(radio.beacons.last().contentEquals(Beacons.droid(0x01, 5)))
    }

    @Test fun console() {
        make(); show(Dest.Console)
        rule.onNodeWithText("Nothing yet", substring = true).assertIsDisplayed()
        connect()
        rule.onNode(hasSetTextAction()).performTextReplacement("zz"); idle()
        tap("Send")
        rule.onNodeWithText("That isn't valid hex", substring = true).assertIsDisplayed()
        tap("Example"); tap("Send")
        assertTrue(link.has(byteArrayOf(0x27, 0x42, 0x0f, 0x44, 0x44, 0x00, 0x1f, 0x00)))
        tap("Firmware info")
        assertTrue(link.has(Frames.firmwareInfo()))
        tap("Log every write")
        assertTrue(vm.settings.value.logWrites)
    }

    @Test fun sticksPage() {
        make(); show(Dest.Sticks)
        tapFirst("Tank")
        assertEquals(MixMode.TANK, vm.settings.value.mix)
        rule.onNodeWithText("One stick per wheel", substring = true).assertExists()
        tapFirst("Drive like the remote")
        assertFalse(vm.settings.value.digitalDrive)
        rule.onNodeWithText("Speed follows how far", substring = true).assertExists()
        gauge("Turn speed", 0.6f); gauge("Deadzone", 0.1f); gauge("Response", 0f); gauge("Top speed", 0.4f); gauge("Dome top speed", 0.5f)
        gauge("Drive ramp", 300f); gauge("Dome ramp", 200f)
        val s = vm.settings.value
        assertEquals(0.6f, s.turnPower, 0.01f)
        assertEquals(0f, s.expo, 0.01f)
        assertEquals(0.4f, s.maxPower, 0.01f)
        assertEquals(300, s.driveRampMs)
    }

    @Test fun motorsPage() {
        make(); show(Dest.Motors)
        rule.onNodeWithText("Saved with R5-K7", substring = true).assertIsDisplayed()
        gauge("Drive start power", 130f); gauge("Dome start power", 100f)
        assertEquals(130, vm.settings.value.driveStart)
        listOf("Swap left and right wheels", "Reverse dome direction", "Drive dome as motor 2").forEach(::tapFirst)
        val t = vm.settings.value
        assertTrue(t.swapWheels); assertTrue(t.invertDome); assertTrue(t.domeViaMotor2)
    }

    @Test fun workshopMenuOpensEachPage() {
        make(); show(Dest.Workshop)
        rule.onNodeWithText("2 claimed, R5-K7 selected").assertIsDisplayed()
        tapFirst("Chirp on connect")
        assertFalse(vm.settings.value.chirpOnConnect)
        listOf(
            "Your droids" to "Who's nearby?", "Motors and wiring" to "Hold to calibrate drive", "Sticks" to "Drive like the remote",
            "Gamepad" to "Start, Select", "Backdrop" to "Use your own photo", "Part art" to "Load SVG or ZIP files",
            "Beacons" to "Broadcast location", "Console" to "Firmware info",
        ).forEach { (row, onPage) ->
            tap(row)
            rule.onNodeWithText(onPage).assertExists()
            // a page has no navigation bar, only its back key
            rule.onNodeWithText("Lights").assertDoesNotExist()
            back()
            rule.onNodeWithText("Lights").assertIsDisplayed()
        }
    }

    @Test fun calibrationByHolding() {
        make(); show(Dest.Motors)
        val key = rule.onNodeWithText("Hold to calibrate drive").performScrollTo()
        key.performTouchInput { down(center) }; idle()
        rule.onNodeWithText("Connect to a droid first.").assertExists()
        key.performTouchInput { up() }; idle()
        connect()
        rule.onNodeWithText("Hold to calibrate dome").performScrollTo().performTouchInput { down(center) }
        idleFor(io.droidremote.protocol.Calibrate.STEP_MS * 12)
        rule.onNodeWithText("Dome at", substring = true).performTouchInput { up() }; idle()
        assertTrue(vm.settings.value.domeStart != 110)
        rule.onNodeWithText("Dome start power set", substring = true).assertExists()
    }

    @Test fun backdropPicker() {
        make(); show(Dest.Backdrop)
        rule.onNodeWithText("Backdrop").assertIsDisplayed()
        rule.onNodeWithContentDescription("Backdrop: None").performSemanticsAction(SemanticsActions.OnClick); idle()
        assertEquals(io.droidremote.art.Backdrops.NONE, vm.backdrop.value.id)
        rule.onNodeWithContentDescription("Backdrop: Speeder workshop").performSemanticsAction(SemanticsActions.OnClick); idle()
        assertEquals("workshop", vm.backdrop.value.id)
        rule.onNodeWithText("Use your own photo").assertExists()
        // with a photo of your own, it gets a tile and can be removed
        val f = java.io.File(app.cacheDir, "mine.png")
        f.outputStream().use { android.graphics.Bitmap.createBitmap(40, 30, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        vm.importBackdrop(android.net.Uri.fromFile(f))
        repeat(100) { if (!vm.hasOwnBackdrop.value) { Thread.sleep(20); idle() } }
        rule.onNodeWithContentDescription("Backdrop: Your photo").performSemanticsAction(SemanticsActions.OnClick); idle()
        assertEquals(io.droidremote.art.Backdrops.OWN, vm.backdrop.value.id)
        tapFirst("Remove your photo")
        assertFalse(vm.hasOwnBackdrop.value)
        tapFirst("Use your own photo")
    }

    @Test fun ownPartArt() {
        val dir = java.io.File(app.filesDir, "part-art").apply { mkdirs() }
        java.io.File(dir, "dome-r.svg").writeText("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 10 10"><rect class="body" width="10" height="10"/></svg>""")
        make(); show(Dest.PartArt)
        rule.onNodeWithText("Load SVG or ZIP files").performScrollTo().assertIsDisplayed()
        tapFirst("File names")
        rule.onAllNodesWithText(".svg", substring = true).onFirst().assertExists()
        tapFirst("File names")
        repeat(100) { if (vm.partArt.value.isEmpty) { Thread.sleep(20); idle() } }
        rule.onNodeWithText("Use my part drawings").performScrollTo().performClick(); idle()
        assertFalse(vm.useArt.value)
        tapFirst("Remove all")
        repeat(100) { if (vm.artReport.value == null) { Thread.sleep(20); idle() } }
        rule.onNodeWithText("Your part drawings are removed", substring = true).assertExists()
    }
}

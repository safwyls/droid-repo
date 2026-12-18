package io.droidremote.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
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

/** Picks how to drive from the three keys on the Drive screen: 1 stick, 2 sticks or Buttons. */
private fun UiHarness.driveMode(label: String) = tapFirst(label)

private fun UiHarness.headTurning() = link.motors().any { it.first == Motor.HEAD.id && it.third > 0 }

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

    @Test fun buildOneBeforeClaiming() {
        make(Roster()); show(null)
        tapFirst("Build one first")
        // the build sheet opens for a droid that now exists, unclaimed
        val plan = vm.roster.value.active!!
        assertFalse(plan.claimed)
        tapFirst("Save build")
        rule.onNodeWithText("Not claimed yet").assertIsDisplayed()
        rule.onNodeWithText("Connect").assertDoesNotExist()
        // the key on the bar claims a real droid for it
        tapFirst("Claim it")
        assertEquals(plan.address, vm.claim.value!!.planFor)
        rule.onNodeWithText("Claim ${plan.name}").assertIsDisplayed()
        rule.onNodeWithText("becomes ${plan.name}", substring = true).assertIsDisplayed()
    }

    @Test fun anUnclaimedDroidInTheList() {
        make(); vm.planDroid(); vm.editBuildCancel()
        val plan = vm.roster.value.active!!
        show(Dest.Droids)
        rule.onNodeWithText("Not claimed yet", substring = true).assertExists()
        rule.onNodeWithText(plan.name).performScrollTo().performClick(); idle()
        rule.onNodeWithText("A build with no droid behind it yet", substring = true).assertExists()
        rule.onNodeWithText("Claim it").performScrollTo().performClick(); idle()
        assertEquals(plan.address, vm.claim.value!!.planFor)
        assertEquals(0, link.connects)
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

    @Test fun eachDetailPieceTakesItsOwnPaintIncludingAMixedOne() {
        val detail = io.droidremote.roster.Accessory.DETAIL
        make(roster(build = DroidBuild().toggle(detail))); show(Dest.Droids)
        tap("R5-K7"); tap("Edit build")
        rule.onNodeWithText("Lower piece").assertDoesNotExist()
        rule.onNode(hasText("A color for each piece")).performSemanticsAction(SemanticsActions.OnClick); idle()
        rule.onNodeWithText("Upper piece").assertExists()
        // the lower piece's row is the last one on the sheet with a blue in it
        rule.onAllNodes(hasContentDescription("Blue")).onLast().performSemanticsAction(SemanticsActions.OnClick); idle()
        var b = vm.buildEdit.value!!.build
        assertEquals("blue", b.pieceColor(detail, 2))
        assertEquals("red", b.pieceColor(detail, 1))
        // and a colour that isn't on the shelf
        rule.onNodeWithContentDescription("Mix your own upper piece").performSemanticsAction(SemanticsActions.OnClick); idle()
        rule.onNodeWithText("Mix a color").assertIsDisplayed()
        listOf("Hue" to 120f, "Strength" to 1f, "Brightness" to 1f).forEach { (g, v) ->
            rule.onNodeWithContentDescription(g).performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; idle()
        }
        rule.onNodeWithText("Use this color").performClick(); idle()
        b = vm.buildEdit.value!!.build
        assertEquals("#00FF00", b.pieceColor(detail, 1))
        rule.onNodeWithText("Custom #00FF00").assertExists()
        // one colour for all of it again
        rule.onNode(hasText("A color for each piece")).performSemanticsAction(SemanticsActions.OnClick); idle()
        assertFalse(vm.buildEdit.value!!.build.mixed(detail))
        // the dome's own paint can be mixed too; cancelling leaves it alone
        rule.onAllNodesWithText("Paint\nyour own").onFirst().performSemanticsAction(SemanticsActions.OnClick); idle()
        rule.onAllNodes(hasContentDescription("Mix your own color")).onFirst().performSemanticsAction(SemanticsActions.OnClick); idle()
        rule.onNodeWithText("Mix a color").assertIsDisplayed()
        // the dialog's own Cancel, over the sheet's
        rule.onAllNodesWithText("Cancel").onLast().performClick(); idle()
        rule.onNodeWithText("Mix a color").assertDoesNotExist()
        assertNotNull(vm.buildEdit.value)
        assertEquals(DroidBuild().dome, vm.buildEdit.value!!.build.dome)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class DriveTabTest : UiHarness() {
    @Test fun buttonsAndSticks() {
        make(); show(Dest.Drive); connect()
        rule.onNodeWithContentDescription("Center dome").performClick(); idle()
        listOf("Chatter", "Happy", "Scared", "Alert").forEach(::tap)
        assertTrue(link.has(Frames.centerHead()))
        listOf(1, 2, 7, 5).forEach { assertTrue(link.has(Frames.playRandom(it))) }
        rule.onNodeWithContentDescription("Drive stick").performTouchInput { down(center); moveTo(topCenter) }
        idleFor(300)
        assertTrue(link.motors().any { it.first == Motor.LEFT.id && it.second && it.third > 0 })
        rule.onNodeWithContentDescription("Drive stick").performTouchInput { up() }
        idleFor(300)
        // the dome is three keys in every mode: hold a side to turn it
        rule.onNodeWithContentDescription("Dome stick").assertDoesNotExist()
        vm.updateSettings { it.copy(domeViaMotor2 = true) }
        link.sent.clear()
        rule.onNodeWithContentDescription("Turn dome right").performTouchInput { down(center) }; idleFor(300)
        assertEquals(1, vm.domeHeld.value)
        assertTrue(headTurning())
        rule.onNodeWithContentDescription("Turn dome right").performTouchInput { up() }; idleFor(300)
        assertEquals(0, vm.domeHeld.value)
        tapFirst("Stop")
        assertTrue(link.motors().count { it.third == 0 } >= 6)
    }

    @Test fun parkedLocksTheSticks() {
        make(); show(Dest.Drive)
        val speedAt = { rule.onNodeWithText("Top speed").fetchSemanticsNode().boundsInRoot.top }
        val before = speedAt()
        rule.onNodeWithText("Parked").performClick(); idle()
        assertTrue(vm.roster.value.active!!.parked)
        // nothing is added above the speed bar when parking, so it stays where it was
        rule.onNodeWithText("Wheels locked", substring = true).assertDoesNotExist()
        assertEquals(before, speedAt())
        rule.onNodeWithContentDescription("Drive stick, locked while parked").assertIsDisplayed()
        rule.onNodeWithText("Not connected, parked").assertIsDisplayed()
        connect()
        rule.onNodeWithText("Connected, parked").assertIsDisplayed()
    }

    @Test fun mixModesChangeTheSticks() {
        make(); show(Dest.Drive)
        rule.onNodeWithContentDescription("Drive stick").assertIsDisplayed()
        driveMode("2 sticks")
        assertEquals(MixMode.SPLIT, vm.settings.value.mix)
        rule.onNodeWithContentDescription("Steer stick").assertIsDisplayed()
        rule.onNodeWithContentDescription("Forward and back stick").performTouchInput { down(center); moveTo(topCenter); up() }
        rule.onNodeWithContentDescription("Steer stick").performTouchInput { down(center); moveTo(centerLeft); up() }
        // the dome keys stay put whichever way the wheels are driven
        rule.onNodeWithContentDescription("Turn dome left").assertIsDisplayed()
        driveMode("Buttons")
        rule.onNodeWithContentDescription("Forward").assertIsDisplayed()
        rule.onNodeWithContentDescription("Turn dome left").assertIsDisplayed()
        rule.onNodeWithText("Tank").assertDoesNotExist()
        driveMode("1 stick")
        assertEquals(MixMode.ARCADE, vm.settings.value.mix)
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
        tapFirst("Chatter")
        assertTrue(link.has(Frames.playRandom(1)))
        tapFirst("Fire jets")
        assertTrue(link.has(Frames.playRandom(12)))
        vm.setParked(true); idle()
        rule.onNodeWithContentDescription("Forward, locked while parked").assertExists()
    }

    @Test fun buttonModeWithoutAnAccessory() {
        make(roster(build = DroidBuild())) { putString("mix", "BUTTONS") }; show(Dest.Drive)
        // nothing to fire, so no key for it
        rule.onNodeWithContentDescription("Forward").assertIsDisplayed()
        rule.onNodeWithText("Fire jets").assertDoesNotExist()
        rule.onNodeWithText("Fire blasters").assertDoesNotExist()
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
        // one stick: the stick on the left, the dome keys on the right, everything on screen at once
        rule.onNodeWithContentDescription("Drive stick").assertIsDisplayed()
        listOf("Turn dome left", "Turn dome right", "Center dome").forEach { rule.onNodeWithContentDescription(it).assertIsDisplayed() }
        rule.onNodeWithText("Stop").assertIsDisplayed()
        fun at(d: String) = rule.onNodeWithContentDescription(d).fetchSemanticsNode().boundsInRoot
        // Center sits over the two turn keys
        assertTrue(at("Center dome").bottom <= at("Turn dome left").top)
        driveMode("2 sticks")
        listOf("Forward and back stick", "Steer stick", "Turn dome left", "Center dome").forEach { rule.onNodeWithContentDescription(it).assertIsDisplayed() }
        driveMode("Buttons")
        listOf("Forward", "Back", "Turn left", "Turn right", "Turn dome right").forEach { rule.onNodeWithContentDescription(it).assertIsDisplayed() }
        // buttons: forward over back on the left; on the right Center, the dome keys, then steering under them
        assertTrue(at("Forward").bottom <= at("Back").top)
        assertTrue(at("Back").right <= at("Turn left").left)
        assertTrue(at("Center dome").bottom <= at("Turn dome left").top)
        assertTrue(at("Turn dome left").bottom <= at("Turn left").top)
        assertEquals(at("Turn dome right").left, at("Turn right").left, 1f)
        rule.onNodeWithContentDescription("Turn right").performTouchInput { down(center) }; idleFor(200)
        assertTrue(io.droidremote.Pad.RIGHT in vm.pads.value)
        rule.onNodeWithContentDescription("Turn right").performTouchInput { up() }; idle()
    }

    @Test fun sidewaysTheBarIsARailAndTheDroidSplits() {
        make(); show(Dest.Drive)
        rule.onNodeWithText("Droid").performClick(); idle()
        rule.onNodeWithContentDescription("Drawing of R5-K7", substring = true).assertIsDisplayed()
        // the keys sit beside the drawing rather than under it
        rule.onNodeWithContentDescription("Turn dome left").assertIsDisplayed()
        connect()
        rule.onNodeWithContentDescription("Run Look around").performScrollTo().performClick(); idle()
        assertEquals("Look around", vm.routineRunning.value)
    }

    @Test fun soundsSideways() {
        make(); show(Dest.Sounds)
        rule.onNodeWithText("Market").assertIsDisplayed()
        rule.onNodeWithContentDescription("Track 6").performScrollTo().assertIsDisplayed()
        tap("Lights")
        tapFirst("Left")
        assertEquals(DOME_LIGHT_BITS.first(), vm.ledsOn.value and DOME_LIGHT_BITS.first())
    }

    @Test fun shareSideways() {
        make(); show(Dest.Share)
        rule.onNodeWithContentDescription("Card for R5-K7", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Share R5-K7").assertIsDisplayed()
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
        // one set of keys, for whichever bank is picked; the first bank to start with
        tap("Next track")
        assertTrue(link.has(Frames.cycleTrack()))
        rule.onNodeWithContentDescription("Random from", substring = true).performScrollTo().performClick(); idle()
        assertTrue(link.has(Frames.playRandom(1)))
        rule.onNodeWithContentDescription("Track 3").performScrollTo().performClick(); idle()
        Frames.playTrack(1, 3).forEach { assertTrue(link.has(it)) }
        assertEquals(1, rule.onAllNodes(hasContentDescription("Track 3")).fetchSemanticsNodes().size)
        // another bank: the same keys now play from it
        tap("Resistance")
        rule.onNodeWithContentDescription("Track 2").performScrollTo().performClick(); idle()
        Frames.playTrack(3, 2).forEach { assertTrue(link.has(it)) }
        rule.onNodeWithContentDescription("Track 6").performScrollTo().performTouchInput { longClick() }; idle()
        assertTrue(vm.silentTracks.value.isSilent(1, 3, 6))
        rule.onNode(androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "silent on this chip")).assertExists()
        gauge("Volume", 10f)
        assertEquals(10, vm.volume.value)
        tap("Thruster")
        rule.onNodeWithText("Thruster accessory").assertExists()
        rule.onNodeWithContentDescription("Random from Thruster accessory").performScrollTo().performClick(); idle()
        assertTrue(link.has(Frames.playRandom(12)))
    }

    @Test fun theLightsAreTheOtherSide() {
        make(); show(Dest.Sounds); connect()
        tap("Lights")
        rule.onNodeWithContentDescription("Volume").assertDoesNotExist()
        tapFirst("Left")
        assertEquals(DOME_LIGHT_BITS.first(), vm.ledsOn.value and DOME_LIGHT_BITS.first())
        // the probe keys for unmapped bits live in the Workshop
        rule.onNodeWithText("Bit 32").assertDoesNotExist()
        rule.onNodeWithText("All lights").performScrollTo().performClick(); idle()
        assertEquals(RUnitLed.ALL, vm.ledsOn.value and RUnitLed.ALL)
        rule.onNodeWithText("All lights").performScrollTo().performClick(); idle()
        assertEquals(0, vm.ledsOn.value and RUnitLed.ALL)
        // the port's two lights are named for what's plugged in; with no build sheet that's unknown
        rule.onNodeWithText("Left port").performScrollTo().performClick(); idle()
        assertEquals(RUnitLed.ACCESSORY_LEFT, vm.ledsOn.value and RUnitLed.ACCESSORY_LEFT)
        tapFirst("Freeze"); tapFirst("Auto")
        assertTrue(link.has(Frames.enableHeadLeds(0xFF)))
        // and back to the sounds, where they were left
        tap("Sounds")
        rule.onNodeWithContentDescription("Volume").assertIsDisplayed()
        rule.onNodeWithText("All lights").assertDoesNotExist()
    }
}

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class DroidTabTest : UiHarness() {
    @Test fun routineKeys() {
        make(); show(Dest.Droid); connect()
        // the light keys moved to Sound & light; routines sit here in their place
        rule.onNodeWithText("All lights").assertDoesNotExist()
        rule.onNodeWithContentDescription("Run Look around").performScrollTo().performClick(); idle()
        assertEquals("Look around", vm.routineRunning.value)
        // the running one is its own stop key
        rule.onNodeWithContentDescription("Stop Look around").performScrollTo().performClick(); idle()
        assertNull(vm.routineRunning.value)
        // Patrol drives the droid off, so it isn't here until it's picked
        rule.onNodeWithContentDescription("Run Patrol").assertDoesNotExist()
        rule.onNodeWithContentDescription("Choose routines").performScrollTo().performClick(); idle()
        rule.onNodeWithText("None yet. Write one", substring = true).assertExists()
        rule.onNode(hasText("Patrol") and isToggleable()).performClick(); idle()
        rule.onNode(hasText("Alarm") and isToggleable()).performClick(); idle()
        rule.onNodeWithText("Done").performClick(); idle()
        assertEquals(listOf("Look around", "Shelf chatter", "Happy wiggle", "Patrol"), vm.droidRoutines.value)
        rule.onNodeWithContentDescription("Run Patrol").assertExists()
        rule.onNodeWithContentDescription("Run Alarm").assertDoesNotExist()
        // one of the owner's own goes there the same way, follows a rename, and goes when it's deleted
        vm.newRoutine(); vm.setDraftName("Greet"); vm.setDraftText("sound 1\n"); assertTrue(vm.saveDraft())
        rule.onNodeWithContentDescription("Choose routines").performScrollTo().performClick(); idle()
        rule.onNode(hasText("Greet") and isToggleable()).performClick(); idle()
        rule.onNodeWithText("Done").performClick(); idle()
        rule.onNodeWithContentDescription("Run Greet").assertExists()
        vm.setDraftName("Hello"); assertTrue(vm.saveDraft()); idle()
        rule.onNodeWithContentDescription("Run Hello").assertExists()
        // the choice is kept between launches
        assertEquals(vm.droidRoutines.value, DroidViewModel(app, io.droidremote.FakeHardware()).droidRoutines.value)
        vm.deleteDraft(); idle()
        rule.onNodeWithContentDescription("Run Hello").assertDoesNotExist()
        listOf("Look around", "Shelf chatter", "Happy wiggle", "Patrol").forEach { vm.pinRoutine(it, false) }; idle()
        rule.onNodeWithText("None picked.", substring = true).assertExists()
    }

    @Test fun theFigure() {
        make(); show(Dest.Droid); connect()
        rule.onNodeWithText("This drawing is a guess", substring = true).assertIsDisplayed()
        val fig = rule.onNodeWithContentDescription("Drawing of R5-K7", substring = true)
        fig.performCustomAccessibilityActionWithLabel("Play a sound")
        assertTrue(link.has(Frames.playRandom(1)))
        fig.performCustomAccessibilityActionWithLabel("Turn dome left")
        idleFor(600)
        // a finger across the drawing turns the dome for as long as it's held off-centre
        vm.updateSettings { it.copy(domeViaMotor2 = true) }
        link.sent.clear()
        fig.performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(width / 3f, 0f)) }
        idleFor(300)
        assertTrue(headTurning())
        fig.performTouchInput { up() }
        idleFor(500)
        // and the same three keys as on Drive sit under it
        rule.onNodeWithContentDescription("Center dome").performScrollTo().performClick(); idle()
        assertTrue(link.has(Frames.centerHead()))
        // the build is edited right here: the parts take the keys' place, and the rest of the app stays put
        tapFirst("Fill in its build")
        assertTrue(vm.buildEdit.value!!.inPlace)
        rule.onNodeWithText("Build sheet").assertDoesNotExist()
        rule.onNodeWithText("Sound & light").assertIsDisplayed()
        rule.onNodeWithContentDescription("Center dome").assertDoesNotExist()
        tapFirst("C")
        rule.onNodeWithText("Save build").performClick(); idle()
        assertNull(vm.buildEdit.value)
        assertEquals(io.droidremote.roster.DroidLine.C, vm.roster.value.active!!.build!!.line)
        rule.onNodeWithContentDescription("Center dome").assertExists()
        // and Cancel leaves it as it was
        tapFirst("Edit build"); tapFirst("BB")
        rule.onNodeWithText("Cancel").performClick(); idle()
        assertEquals(io.droidremote.roster.DroidLine.C, vm.roster.value.active!!.build!!.line)
    }

    @Test fun shareFromTheDroidScreen() {
        make(roster(build = DroidBuild().toggle(io.droidremote.roster.Accessory.DETAIL))); show(Dest.Droid)
        // the share key sits on the picture, in the backdrop's top corner beside the droid, not down among the keys
        val drawing = rule.onNodeWithContentDescription("Drawing of R5-K7", substring = true).fetchSemanticsNode().boundsInRoot
        val key = rule.onNodeWithContentDescription("Share").fetchSemanticsNode().boundsInRoot
        assertTrue(key.bottom < drawing.center.y && key.left > drawing.center.x)
        rule.onNodeWithText("Share").assertDoesNotExist()
        rule.onNodeWithContentDescription("Share").performClick(); idle()
        rule.onNodeWithText("Share your droid").assertIsDisplayed()
        val card = rule.onNodeWithContentDescription("Card for R5-K7", substring = true)
        card.assertIsDisplayed()
        card.assert(hasContentDescription("Dome: R2, silver and blue", substring = true))
        card.assert(hasContentDescription("Fitted: Body detail pieces", substring = true))
        card.assert(hasContentDescription("Registry BSO-", substring = true))
        tapFirst("Backdrop"); tapFirst("Hologram")
        rule.onNodeWithText("Thrown up by a projector.").assertExists()
        // the picture can't be rendered off a device, so here the key either opens the share sheet or says why not
        tapFirst("Share R5-K7"); idleFor(200)
        val sent = org.robolectric.Shadows.shadowOf(app).nextStartedActivity
        assertTrue(sent != null || rule.onAllNodesWithText("Couldn't make the picture", substring = true).fetchSemanticsNodes().isNotEmpty())
        back()
        rule.onNodeWithContentDescription("Share").assertExists()
    }

    @Test fun theCardIsSentAsAPicture() {
        make(roster(build = DroidBuild()))
        val record = DroidRecord.of(vm.roster.value.active!!) { "today" }
        // the registry number is the droid's own, steady, and says nothing of its address
        assertEquals(record.registry, DroidRecord.of(vm.roster.value.active!!) { "today" }.registry)
        assertTrue(Regex("BSO-[0-9A-Z]{3}-[0-9A-Z]{3}").matches(record.registry))
        assertFalse(record.spoken.contains(R5))
        // a BB unit has a head and no legs; an unclaimed date is left off
        val bb = DroidRecord.of(vm.roster.value.find(BB)!!) { "today" }
        assertTrue(bb.lines.any { it.label == "Head" })
        assertTrue(bb.lines.none { it.label == "Legs" || it.label == "Claimed" })
        assertEquals("today", DroidRecord.of(vm.roster.value.active!!.copy(claimedAt = 5)) { "today" }.lines.last().value)
        // FileProvider matches paths by "/", so the hand-off itself only runs where that's the separator (CI, a phone)
        org.junit.Assume.assumeTrue(java.io.File.separatorChar == '/')
        sendCard(app, android.graphics.Bitmap.createBitmap(40, 50, android.graphics.Bitmap.Config.ARGB_8888), record)
        val chooser = org.robolectric.Shadows.shadowOf(app).nextStartedActivity
        assertEquals(android.content.Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<android.content.Intent>(android.content.Intent.EXTRA_INTENT)!!
        assertEquals("image/png", send.type)
        @Suppress("DEPRECATION")
        val uri = send.getParcelableExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM)!!
        assertTrue(uri.toString().endsWith("/share/droid-card.png"))
        assertTrue(java.io.File(app.cacheDir, "share/droid-card.png").length() > 0)
    }

    @Test fun domeLightCheck() {
        make(roster(build = DroidBuild())); show(Dest.Sounds); tap("Lights")
        rule.onNodeWithText("Not checked on", substring = true).assertExists()
        // the check is a Workshop page, a key away from the lights it sorts out
        tapFirst("Check the lights")
        rule.onNodeWithText("Dome lights").assertIsDisplayed()
        rule.onNodeWithText("Connect to run the check.").assertExists()
        tapFirst("Bit 32")
        assertEquals(32, vm.ledsOn.value and 32)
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
        tapFirst("Check again"); tapFirst("Cancel")
        // once checked, the light keys stop being called a guess
        back()
        rule.onNodeWithText("Not checked on", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Check the lights").assertDoesNotExist()
    }

    @Test fun aCheckedDomeCanBeForgotten() {
        make(roster(build = DroidBuild()))
        val dome = DroidBuild().domeStyle
        prefs.edit().putString("dome_lights", io.droidremote.roster.DomeLights.encode(mapOf(dome to DOME_LIGHT_BITS.associateWith { io.droidremote.roster.LightSpot.MID }))).commit()
        make(null); show(Dest.DomeLights)
        tapFirst("Forget")
        assertTrue(vm.domeLights.value.isEmpty())
    }

    @Test fun bbShowsEveryBit() {
        make(Roster(listOf(io.droidremote.roster.SavedDroid(BB, "BB", 0x02, build = DroidBuild.defaultFor(DroidLine.BB))), BB)); show(Dest.Sounds); tap("Lights")
        rule.onNodeWithText("Bit ${DOME_LIGHT_BITS.first()}").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Check the lights").assertDoesNotExist()
    }

    @Test fun bbHasNoDomeCheck() {
        make(Roster(listOf(io.droidremote.roster.SavedDroid(BB, "BB", 0x02, build = DroidBuild.defaultFor(DroidLine.BB))), BB)); show(Dest.DomeLights)
        rule.onNodeWithText("Which lights a BB's head shows", substring = true).assertIsDisplayed()
    }

    @Test fun withNoDroidTheDroidScreenOffersToClaimOne() {
        make(Roster()); show(Dest.Droid)
        rule.onNodeWithText("No droids yet", substring = true).assertIsDisplayed()
    }

    @Test fun twoLightsInOneSpotGetTheirBits() {
        make(roster(build = DroidBuild()))
        val dome = DroidBuild().domeStyle
        prefs.edit().putString("dome_lights", io.droidremote.roster.DomeLights.encode(mapOf(dome to DOME_LIGHT_BITS.associateWith { io.droidremote.roster.LightSpot.MID }))).commit()
        make(null); show(Dest.Sounds); tap("Lights")
        rule.onNodeWithText("Middle (${DOME_LIGHT_BITS.first()})").performScrollTo().assertIsDisplayed()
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
        gauge("Ignore a signal weaker than", 40f)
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
        tapFirst("2 sticks")
        assertEquals(MixMode.SPLIT, vm.settings.value.mix)
        rule.onNodeWithText("another to steer", substring = true).assertExists()
        rule.onNodeWithText("Tank").assertDoesNotExist()
        tapFirst("Drive like the remote")
        assertFalse(vm.settings.value.digitalDrive)
        rule.onNodeWithText("Speed follows how far", substring = true).assertExists()
        gauge("Turn speed", 0.6f); gauge("Turn while driving", 0.5f); assertEquals(0.5f, vm.settings.value.arcTurn, 0.01f); gauge("Deadzone", 0.1f); gauge("Response", 0f); gauge("Top speed", 0.4f); gauge("Dome top speed", 0.5f)
        gauge("Drive ramp", 300f); gauge("Reverse pause", 200f); assertEquals(200, vm.settings.value.reversePauseMs); gauge("Dome ramp", 200f)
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
            "Your droids" to "Who's nearby?", "Motors and wiring" to "Hold to calibrate drive", "Dome lights" to "Unmapped bits",
            "Driving" to "Drive like the remote", "Gamepad" to "Sticks and triggers", "Backdrop" to "Use your own photo",
            "Part art" to "Load SVG or ZIP files", "Beacons" to "Broadcast location", "Console" to "Firmware info",
        ).forEach { (row, onPage) ->
            tap(row)
            rule.onNodeWithText(onPage).assertExists()
            // a page has no navigation bar, only its back key
            rule.onNodeWithText("Sound & light").assertDoesNotExist()
            back()
            rule.onNodeWithText("Sound & light").assertIsDisplayed()
        }
    }

    @Test fun gamepadButtonsCanBeRebound() {
        make(); show(Dest.Gamepad)
        rule.onNodeWithText("Turn the dome, left and right").assertExists()
        // nothing changed yet, so nothing to put back
        rule.onNodeWithText("Back to the usual layout").performScrollTo().assertIsNotEnabled()
        rule.onNodeWithContentDescription("L1: Stop everything", substring = true).performScrollTo().performClick(); idle()
        rule.onNodeWithText("Park or unpark").performClick(); idle()
        assertEquals(io.droidremote.PadAction.PARK, vm.padBindings.value[io.droidremote.PadButton.L1])
        rule.onNodeWithContentDescription("L1: Park or unpark", substring = true).assertExists()
        // a press on the pad lights its row, and does the new job
        vm.padKey(io.droidremote.PadButton.L1, true); vm.padKey(io.droidremote.PadButton.L1, false); idle()
        assertTrue(vm.roster.value.active!!.parked)
        tapFirst("Back to the usual layout")
        assertEquals(io.droidremote.PadBindings.DEFAULT, vm.padBindings.value)
        // in Buttons mode the page says the D-pad is taken
        vm.updateSettings { it.copy(mix = MixMode.BUTTONS) }; idle()
        rule.onNodeWithText("You're driving with buttons", substring = true).assertExists()
        vm.updateSettings { it.copy(mix = MixMode.SPLIT) }; idle()
        rule.onNodeWithText("Steers").assertExists()
    }

    @Test fun workshopSumsUpTheGamepadAndTheDome() {
        make(roster(build = DroidBuild())); show(Dest.Workshop)
        rule.find("Not checked on R2 domes yet").assertExists()
        rule.find("What each button does; the usual layout").assertExists()
        vm.bindPad(io.droidremote.PadButton.A, io.droidremote.PadAction.PARK); idle()
        rule.find("What each button does; 1 changed").assertExists()
    }

    @Test fun beaconsCarryTheFlagsWhenAsked() {
        make(); show(Dest.Beacons)
        tapFirst("Broadcast location")
        assertFalse(radio.beaconFlags)
        // the most forgiving settings to start from
        assertTrue(radio.beacons.last().contentEquals(Beacons.location(2, 1, 80)))
        tapFirst("If the droid doesn't react")
        tapFirst("Send the flags field too")
        tapFirst("Broadcast location")
        assertTrue(radio.beaconFlags)
        tapFirst("Another droid"); tapFirst("Broadcast droid")
        assertTrue(radio.beaconFlags)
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

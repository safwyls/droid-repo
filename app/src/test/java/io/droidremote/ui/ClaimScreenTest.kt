package io.droidremote.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import io.droidremote.ClaimStep
import io.droidremote.ble.LinkState
import io.droidremote.protocol.Frames
import io.droidremote.roster.Roster
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val NEW = "AA:BB:CC:DD:EE:FF"

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ClaimScreenTest : UiHarness() {
    private fun press(text: String) { rule.onAllNodesWithText(text).onFirst().also { runCatching { it.performScrollTo() } }.performClick(); idle() }

    private fun start() {
        make(Roster()); show(null)
        press("Claim a droid")
        rule.onNodeWithText("Listening for droids").assertIsDisplayed()
    }

    @Test fun claimStepByStep() {
        start()
        radio.find(NEW, personality = 5, rssi = -40); radio.find("AA:BB:CC:DD:EE:01", personality = 1, rssi = -90); idle()
        rule.onNodeWithText("2 droids in range").assertIsDisplayed()
        rule.onNodeWithText("Faint").assertExists()
        rule.onNodeWithContentDescription("Droid scanner", substring = true).assertExists()
        rule.onAllNodesWithText("Right here").onFirst().performClick(); idle()
        assertEquals(ClaimStep.IDENTIFY, vm.claim.value!!.step)
        rule.onNodeWithText("Linked").assertIsDisplayed()

        press("Make it chirp"); press("Flash its lights")
        assertTrue(link.has(Frames.playRandom(2)))
        press("That's my droid")
        rule.onNodeWithText("Fit a restraining bolt").assertIsDisplayed()
        rule.onNodeWithContentDescription("Restraining bolt. Press and hold to seat it.").performSemanticsAction(SemanticsActions.OnClick)
        idle()
        rule.onNodeWithText("Bolt seated").assertIsDisplayed()
        idleFor(2_500)
        assertEquals(ClaimStep.BUILD, vm.claim.value!!.step)
        press("That's how it looks")
        assertTrue(vm.claim.value!!.name.isNotBlank()) // a designation is suggested up front
        rule.onNode(hasSetTextAction()).performTextReplacement(""); idle()
        rule.onNodeWithText("Unnamed").assertExists()
        rule.onAllNodesWithText("Save to your droids").onFirst().assertIsNotEnabled()
        press("Suggest a designation")
        rule.onNode(hasSetTextAction()).performTextReplacement("R2-Q5"); idle()
        press("Save to your droids")
        assertNull(vm.claim.value)
        assertEquals("R2-Q5", vm.roster.value.active!!.name)
        rule.onAllNodesWithText("R2-Q5", substring = true).onFirst().assertExists()
    }

    @Test fun holdingTheBoltSeatsIt() {
        start()
        radio.find(NEW); idle()
        press("Right here"); press("That's my droid")
        rule.onNodeWithContentDescription("Restraining bolt", substring = true).performTouchInput { down(center) }
        idle()
        rule.mainClock.advanceTimeBy(2_000)
        rule.onNodeWithContentDescription("Restraining bolt", substring = true).performTouchInput { up() }
        idle()
        assertTrue(vm.claim.value!!.boltSeated)
    }

    @Test fun lettingGoEarlyUnwinds() {
        start()
        radio.find(NEW); idle()
        press("Right here"); press("That's my droid")
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Restraining bolt", substring = true).performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(300)
        rule.onNodeWithContentDescription("Restraining bolt", substring = true).performTouchInput { up() }
        rule.mainClock.advanceTimeBy(2_000)
        rule.mainClock.autoAdvance = true
        idle()
        assertTrue(!vm.claim.value!!.boltSeated)
    }

    @Test fun boltWaitsForTheLink() {
        start()
        link.answers = false
        radio.find(NEW, rssi = -65); idle()
        rule.onNodeWithText("Close").assertExists()
        press("Close")
        rule.onNodeWithText("Linking").assertIsDisplayed()
        vm.claimConfirm(); idle()
        rule.onNodeWithText("Waiting for the link", substring = true).assertIsDisplayed()
        press("Back")
        link.disconnect(); idle()
        rule.onNodeWithText("Link lost").assertIsDisplayed()
        link.answers = true
        press("Try again")
        assertEquals(LinkState.READY, link.state.value)
    }

    @Test fun skipBuildAndWalkBack() {
        start()
        radio.find(NEW, personality = 0x0B, rssi = -80); idle()
        press("Nearby")
        press("That's my droid")
        vm.claimBoltSeated(); idleFor(2_500)
        press("Skip for now")
        rule.onNodeWithText("Save to your droids").assertExists()
        press("Back"); press("Back")
        assertEquals(ClaimStep.IDENTIFY, vm.claim.value!!.step)
        press("That's my droid")
        assertEquals(ClaimStep.BUILD, vm.claim.value!!.step)
        press("Back")
        assertEquals(ClaimStep.IDENTIFY, vm.claim.value!!.step)
        press("Not this one")
        assertEquals(ClaimStep.SCAN, vm.claim.value!!.step)
        vm.stopScan(); idle()
        rule.onNodeWithText("Scanner off").assertIsDisplayed()
        press("Scan again")
        assertTrue(vm.scanning.value)
        press("Cancel")
        assertNull(vm.claim.value)
    }

    @Test fun aClaimedDroidSaysSo() {
        make(); show(Dest.Droids)
        press("Claim a droid")
        radio.find(io.droidremote.BB); idle()
        rule.onNodeWithText("Already yours. Tap to connect.").assertIsDisplayed()
        press("BB-3X")
        assertNull(vm.claim.value)
        assertEquals(io.droidremote.BB, link.device?.address)
    }

    @Test fun reducedMotionRadar() {
        make(Roster())
        rule.setContent {
            DroidRemoteTheme {
                ClaimScreen(
                    ClaimView(ClaimStep.SCAN, "Droid", "", "", false, io.droidremote.roster.DroidBuild(), false, 0),
                    listOf(Blip(NEW, "Blue", "Resistance", -50, null)), scanning = true, link = LinkState.DISCONNECTED,
                    actions = ClaimActions(), reducedMotion = true,
                )
            }
        }
        rule.onNodeWithText("1 droid in range").assertIsDisplayed()
    }
}

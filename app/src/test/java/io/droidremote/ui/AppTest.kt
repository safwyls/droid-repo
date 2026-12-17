package io.droidremote.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.droidremote.BB
import io.droidremote.protocol.Frames
import io.droidremote.protocol.PRESET_ROUTINES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class AppTest : UiHarness() {
    @Test fun connectFromTheTopBar() {
        make(); show(null)
        // someone with a droid lands on it, drawn, with its name over the screen
        rule.onNodeWithText("R5-K7").assertIsDisplayed()
        rule.onNodeWithText("Not connected").assertIsDisplayed()
        tap("Connect")
        rule.onNodeWithText("Disconnect").assertIsDisplayed()
        rule.onNodeWithText("Connected").assertIsDisplayed()
        tap("Chatter")
        assertTrue(link.has(Frames.playRandom(1)))
    }

    @Test fun theBarSwitchesScreens() {
        make(); show(null)
        // the app opens on the droid itself
        rule.onNode(hasText("Droid") and isSelectable()).assertIsSelected()
        rule.onNodeWithContentDescription("Drawing of R5-K7", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Sound & light").performClick(); idle()
        rule.onNodeWithContentDescription("Volume").assertIsDisplayed()
        rule.onNode(hasText("Drive") and isSelectable()).performClick(); idle()
        rule.onNodeWithContentDescription("Drive stick").assertIsDisplayed()
        rule.onNodeWithText("Lights").assertDoesNotExist()
        rule.onNodeWithText("Routines").performClick(); idle()
        rule.onNodeWithText("New routine").assertIsDisplayed()
        rule.onNodeWithText("Workshop").performClick(); idle()
        rule.onNodeWithText("Motors and wiring").assertIsDisplayed()
        rule.onNodeWithText("Workshop").assertIsSelected()
    }

    @Test fun theDroidNameOpensTheDroids() {
        make(); show(Dest.Sounds)
        rule.onNodeWithText("R5-K7").performClick(); idle()
        rule.onNodeWithText("Your droids").assertIsDisplayed()
        tap("BB-3X")
        assertEquals(BB, vm.roster.value.activeAddress)
        rule.onNodeWithContentDescription("Back").performClick(); idle()
        // back where it was opened from, now with the other droid
        rule.onNodeWithContentDescription("Volume").assertIsDisplayed()
        rule.onNodeWithText("BB-3X").assertIsDisplayed()
    }

    @Test fun stickSettingsOpenFromDrive() {
        make(); show(Dest.Drive)
        rule.onNodeWithContentDescription("Driving settings").performClick(); idle()
        rule.onNodeWithText("Driving").assertIsDisplayed()
        rule.onNodeWithContentDescription("Back").performClick(); idle()
        rule.onNodeWithContentDescription("Drive stick").assertIsDisplayed()
    }

    @Test fun aRunningRoutineCanBeStoppedFromAnyScreen() {
        make(); show(Dest.Sounds); connect()
        vm.runSaved(PRESET_ROUTINES.keys.first()); idle()
        rule.onNodeWithText("Running ${PRESET_ROUTINES.keys.first()}").assertIsDisplayed()
        rule.onNodeWithContentDescription("Stop routine").performClick(); idle()
        assertNull(vm.routineRunning.value)
        // a beacon shows the same way, from wherever it was started
        vm.startDroidBeacon(1, 1); idle()
        rule.onNodeWithText("Broadcasting", substring = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("Stop beacon").performClick(); idle()
        assertNull(vm.beaconActive.value)
    }
}

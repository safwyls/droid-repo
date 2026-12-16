package io.droidremote.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import io.droidremote.protocol.Frames
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class AppTest : UiHarness() {
    @Test fun connectFromTheTopBar() {
        make(); show(1)
        rule.onNodeWithText("R5-K7, not connected").assertIsDisplayed()
        tap("Connect")
        rule.onNodeWithText("Disconnect").assertIsDisplayed()
        tap("Chatter")
        assertTrue(link.has(Frames.playRandom(1)))
    }
}

package io.droidremote.ui

import android.content.Context
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import io.droidremote.DroidViewModel
import io.droidremote.FakeHardware
import io.droidremote.R5
import io.droidremote.BB
import io.droidremote.roster.Roster
import io.droidremote.roster.RosterCodec
import io.droidremote.roster.SavedDroid
import org.junit.Rule
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import android.os.Looper

/**
 * Screens on Robolectric against the fake droid. The view model runs on the real main looper, so a tap
 * reaches the fake link at once; the drive loop only runs when [idleFor] moves the clock.
 */
abstract class UiHarness {
    @get:Rule val rule = createComposeRule()
    lateinit var hw: FakeHardware
    lateinit var vm: DroidViewModel
    val link get() = hw.link
    val radio get() = hw.radio
    val app get() = RuntimeEnvironment.getApplication()
    val prefs get() = app.getSharedPreferences("droidremote", Context.MODE_PRIVATE)

    fun roster(parked: Boolean = false, build: io.droidremote.roster.DroidBuild? = null) = Roster(
        listOf(
            SavedDroid(R5, "R5-K7", 0x01, 1, lastConnectedAt = 2, parked = parked, build = build),
            SavedDroid(BB, "BB-3X", 0x02, 5, lastConnectedAt = 1),
        ),
        R5,
    )

    fun make(roster: Roster? = roster(), seed: android.content.SharedPreferences.Editor.() -> Unit = {}): DroidViewModel {
        prefs.edit().apply { if (roster != null) putString("roster", RosterCodec.encode(roster)); seed() }.commit()
        hw = FakeHardware()
        vm = DroidViewModel(app, hw)
        return vm
    }

    /** The app, opened on [start]; null opens it where a launch would. */
    fun show(start: Dest?, permissionsOk: Boolean = true, onPermissions: () -> Unit = {}) {
        rule.setContent { DroidRemoteTheme { App(vm, permissionsOk, start = start, requestPermissions = onPermissions) } }
        rule.waitForIdle()
    }

    fun connect() { vm.connectActive(); idle(); link.sent.clear() }

    fun idle() { shadowOf(Looper.getMainLooper()).idle(); rule.waitForIdle() }
    fun idleFor(ms: Long) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms)); rule.waitForIdle() }

    /** The node with this text, scrolled into view in whichever list holds it. */
    fun SemanticsNodeInteractionsProvider.find(text: String, substring: Boolean = false): SemanticsNodeInteraction {
        val m = hasText(text, substring = substring)
        // try each scrolling container until one brings the node in
        val n = onAllNodes(hasScrollAction()).fetchSemanticsNodes().size
        for (i in 0 until n) if (runCatching { onAllNodes(hasScrollAction())[i].performScrollToNode(m) }.isSuccess) break
        return onNodeWithText(text, substring = substring)
    }

    fun tap(text: String, substring: Boolean = false) { println("tap $text"); rule.find(text, substring).performClick(); idle() }
}

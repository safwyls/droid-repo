package io.droidremote.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import io.droidremote.BackdropChoice
import io.droidremote.art.Backdrops
import io.droidremote.art.PartArt
import io.droidremote.art.parsePiece
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.DroidLine
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class DroidStageTest {
    @get:Rule val rule = createComposeRule()
    private val art = PartArt(File("src/main/assets/part-art").listFiles()!!.filter { it.extension == "svg" }
        .associate { it.nameWithoutExtension.lowercase() to parsePiece(it.nameWithoutExtension, it.readText()) })

    private fun stage(id: String) {
        rule.setContent {
            CompositionLocalProvider(LocalPartArt provides art, LocalBackdrop provides BackdropChoice(id), LocalInspectionMode provides true) {
                Column {
                    DroidStage(DroidBuild(), Modifier.fillMaxWidth().height(324.dp), Modifier.height(300.dp), "R unit")
                    DroidStage(DroidBuild.defaultFor(DroidLine.BB), Modifier.fillMaxWidth().height(324.dp), Modifier.height(300.dp), "BB unit")
                }
            }
        }
        rule.waitForIdle()
    }

    private fun height(desc: String) = rule.onNodeWithContentDescription(desc).getBoundsInRoot().let { it.bottom - it.top }

    @Test fun onAPhotoTheDroidKeepsItsSize() {
        stage("corridor")
        // the photo is fitted to the droid, not the other way round, so it's as easy to tap as without one
        rule.onNodeWithContentDescription("R unit").assertHeightIsAtLeast(299.dp)
        rule.onNodeWithContentDescription("BB unit").assertHeightIsAtLeast(299.dp)
    }

    @Test fun withoutAPhotoTheFigureFillsTheStage() {
        stage(Backdrops.NONE)
        rule.onNodeWithContentDescription("R unit").assertHeightIsAtLeast(299.dp)
    }

    @Test fun yourOwnPhotoHasNoScaleSoTheFigureStaysFull() {
        val app = RuntimeEnvironment.getApplication()
        File(app.filesDir, "backdrop.jpg").outputStream().use {
            android.graphics.Bitmap.createBitmap(40, 30, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it)
        }
        stage(Backdrops.OWN)
        rule.onNodeWithContentDescription("R unit").assertHeightIsAtLeast(299.dp)
    }
}

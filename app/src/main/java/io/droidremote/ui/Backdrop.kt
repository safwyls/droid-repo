package io.droidremote.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import io.droidremote.BackdropChoice
import io.droidremote.DroidViewModel
import io.droidremote.art.BackdropStore
import io.droidremote.art.Backdrops
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The backdrop chosen in Setup, for every large drawing of the droid. */
val LocalBackdrop = compositionLocalOf { BackdropChoice(Backdrops.NONE) }

/**
 * The photo behind the droid, cropped to fill [modifier] from the bottom (the droid stands on its floor) around
 * the photo's focus, with the edges darkened so the drawing reads against a busy scene. Draws nothing for none.
 */
@Composable
fun BackdropFill(choice: BackdropChoice, modifier: Modifier = Modifier, maxEdge: Int = Backdrops.MAX_EDGE) {
    if (choice.id == Backdrops.NONE) return
    val context = LocalContext.current
    // previews and screenshot tests draw a single frame, so they load it at once
    val preview = LocalInspectionMode.current
    val image by produceState(if (preview) BackdropStore(context).load(choice.id, maxEdge)?.asImageBitmap() else null, choice, maxEdge) {
        if (!preview) value = withContext(Dispatchers.IO) { BackdropStore(context).load(choice.id, maxEdge)?.asImageBitmap() }
    }
    val img = image ?: return
    Box(modifier) {
        Image(
            img, null, Modifier.matchParentSize(),
            contentScale = ContentScale.Crop, alignment = BiasAlignment(Backdrops.focusX(choice.id) * 2f - 1f, 1f),
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.42f), 0.45f to Color.Black.copy(alpha = 0.1f), 1f to Color.Black.copy(alpha = 0.3f)),
            ),
        )
        Box(Modifier.matchParentSize().background(Brush.radialGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.4f))))
    }
}

/** Setup: pick a backdrop, or load your own photo. */
@Composable
internal fun BackdropSection(vm: DroidViewModel) {
    val choice by vm.backdrop.collectAsState()
    val hasOwn by vm.hasOwnBackdrop.collectAsState()
    val note by vm.backdropNote.collectAsState()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { vm.importBackdrop(it) }
    Heading("Backdrop")
    Hint("The scene behind the droid on the Lights tab and the build sheet. The photos are Sam's, from Galaxy's Edge.")
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BackdropTile("None", choice.id == Backdrops.NONE, { vm.setBackdrop(Backdrops.NONE) }) {
            Box(Modifier.fillMaxSize().background(Batuu.StoneDeep))
        }
        Backdrops.PHOTOS.forEach { p ->
            BackdropTile(p.label, choice.id == p.id, { vm.setBackdrop(p.id) }) {
                BackdropFill(BackdropChoice(p.id), Modifier.fillMaxSize(), maxEdge = 240)
            }
        }
        if (hasOwn) BackdropTile("Your photo", choice.id == Backdrops.OWN, { vm.setBackdrop(Backdrops.OWN) }) {
            BackdropFill(choice.takeIf { it.id == Backdrops.OWN } ?: BackdropChoice(Backdrops.OWN), Modifier.fillMaxSize(), maxEdge = 240)
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlateButton(if (hasOwn) "Use another photo" else "Use your own photo", { pick.launch(arrayOf("image/*")) }, tone = Tone.Ochre)
        if (hasOwn) PlateButton("Remove your photo", vm::removeOwnBackdrop, tone = Tone.Oxide)
    }
    note?.let { Hint(it, Modifier.padding(top = 6.dp)) }
}

@Composable
private fun BackdropTile(label: String, selected: Boolean, onClick: () -> Unit, art: @Composable () -> Unit) {
    Column(
        Modifier.width(96.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "Backdrop: $label" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.fillMaxWidth().height(64.dp)
                .plate(if (selected) Batuu.PanelHi else Batuu.StoneDeep, 8.dp, outline = if (selected) Batuu.Verdigris else null)
                .padding(3.dp).clip(RoundedCornerShape(6.dp)),
        ) { art() }
        Spacer(Modifier.height(3.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (selected) Batuu.Verdigris else Batuu.Dust, textAlign = TextAlign.Center, maxLines = 2)
    }
}

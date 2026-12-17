package io.droidremote.ui

import io.droidremote.art.photoLayout
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import kotlin.math.roundToInt
import io.droidremote.roster.DroidBuild
import io.droidremote.art.Framed
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.Canvas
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

/** The backdrop chosen in the Workshop, for every large drawing of the droid. */
val LocalBackdrop = compositionLocalOf { BackdropChoice(Backdrops.NONE) }

/** The picture for [choice], loaded off the main thread; at once in previews, which draw a single frame. */
@Composable
private fun rememberBackdropImage(choice: BackdropChoice, maxEdge: Int): ImageBitmap? {
    if (choice.id == Backdrops.NONE) return null
    val context = LocalContext.current
    val preview = LocalInspectionMode.current
    val image by produceState(if (preview) BackdropStore(context).load(choice.id, maxEdge)?.asImageBitmap() else null, choice, maxEdge) {
        if (!preview) value = withContext(Dispatchers.IO) { BackdropStore(context).load(choice.id, maxEdge)?.asImageBitmap() }
    }
    return image
}

/** Darkens the top and the edges so the drawn droid reads against a busy photo. */
@Composable
private fun Scrim(modifier: Modifier) {
    Box(
        modifier.background(
            Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.42f), 0.45f to Color.Black.copy(alpha = 0.1f), 1f to Color.Black.copy(alpha = 0.3f)),
        ),
    )
    Box(modifier.background(Brush.radialGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.4f))))
}

/**
 * A backdrop photo filling [modifier], cropped from the bottom around its view centre. Used for the picker's
 * tiles and for a photo of the owner's own, which has no scale to place the droid by. Draws nothing for none.
 */
@Composable
fun BackdropFill(choice: BackdropChoice, modifier: Modifier = Modifier, maxEdge: Int = Backdrops.MAX_EDGE) {
    val img = rememberBackdropImage(choice, maxEdge) ?: return
    Box(modifier) {
        Image(
            img, null, Modifier.matchParentSize(),
            contentScale = ContentScale.Crop, alignment = BiasAlignment(Backdrops.focusX(choice.id) * 2f - 1f, 1f),
        )
        Scrim(Modifier.matchParentSize())
    }
}

/**
 * The droid with the backdrop chosen in the Workshop. The droid is drawn at [figure], the same size with or without a
 * backdrop, so it's as easy to tap. On one of the bundled photos the photo is zoomed and moved to fit it: the droid
 * stands on the photo's floor, and the scene is to scale for a real droid of its line (R2-D2's 1.09 m for an
 * astromech, BB-8's 67 cm). A photo of the owner's own has no scale, so it just fills the view.
 */
@Composable
fun DroidStage(
    build: DroidBuild,
    modifier: Modifier,
    figure: Modifier,
    description: String,
    lit: Int = 0,
    onDomeDrag: ((Float) -> Unit)? = null,
    onTap: ((DroidZone) -> Unit)? = null,
) {
    val choice = LocalBackdrop.current
    val photo = Backdrops.photo(choice.id)
    val image = rememberBackdropImage(choice, Backdrops.MAX_EDGE)
    val art = LocalPartArt.current
    val frame = remember(build, art) { framed(build, art) }
    val k = frame?.k ?: Framed.REF_SCALE
    // sheet units from the ground to the top of the drawing, which stands for the real droid's height
    val tallUnits = frame?.scene?.bounds?.let { -it.top }?.takeIf { it > 0f } ?: 913f
    var placed by remember { mutableStateOf<Rect?>(null) }
    BoxWithConstraints(modifier.clip(RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
        val box = constraints
        val fig = placed
        if (photo != null && image != null && fig != null) {
            // where DroidFigure draws: its 100 x 110 grid, fitted and centred in the space it was given
            val s = minOf(fig.width / Framed.GW, fig.height / Framed.GH)
            val feetX = fig.left + (fig.width - Framed.GW * s) / 2f + Framed.GW / 2f * s
            val feetY = fig.top + (fig.height - Framed.GH * s) / 2f + Framed.GROUND * s
            val pxPerInch = tallUnits * k * s / Backdrops.realInches(build.line)
            val l = remember(photo, image, box.maxWidth, box.maxHeight, feetX, feetY, pxPerInch) {
                photoLayout(photo, image.width, image.height, box.maxWidth.toFloat(), box.maxHeight.toFloat(), feetX, feetY, pxPerInch)
            }
            Canvas(Modifier.matchParentSize()) {
                drawImage(
                    image, dstOffset = IntOffset(-l.left.roundToInt(), -l.top.roundToInt()),
                    dstSize = IntSize((image.width * l.zoom).roundToInt(), (image.height * l.zoom).roundToInt()),
                    filterQuality = FilterQuality.High,
                )
            }
            Scrim(Modifier.matchParentSize())
        } else if (photo == null && image != null) {
            BackdropFill(choice, Modifier.matchParentSize())
        }
        DroidFigure(
            build, figure.onPlaced { c -> placed = Rect(c.positionInParent(), c.size.toSize()) },
            lit = lit, description = description, onTap = onTap, onDomeDrag = onDomeDrag,
        )
    }
}

/** Workshop, Backdrop: pick a backdrop, or load your own photo. */
@Composable
internal fun BackdropSection(vm: DroidViewModel) {
    val choice by vm.backdrop.collectAsState()
    val hasOwn by vm.hasOwnBackdrop.collectAsState()
    val note by vm.backdropNote.collectAsState()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { vm.importBackdrop(it) }
    Hint("The scene behind the droid on the Droid screen and the build sheet. The photos are Sam's, from Galaxy's Edge.")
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

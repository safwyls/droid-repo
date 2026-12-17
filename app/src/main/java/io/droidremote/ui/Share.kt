package io.droidremote.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.droidremote.BackdropChoice
import io.droidremote.DroidViewModel
import io.droidremote.art.Backdrops
import io.droidremote.protocol.PERSONALITIES
import io.droidremote.roster.CenterStyle
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.PartColors
import io.droidremote.roster.SavedDroid
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date

/** How the card is dressed. */
enum class CardLook(val label: String) { DATACARD("Datacard"), BACKDROP("Backdrop"), HOLO("Hologram") }

/** One line of the record: what it is, what it says, and the paints to dab beside it. */
data class CardLine(val label: String, val value: String, val paints: List<String> = emptyList())

/**
 * A droid written up the way an outpost registry would have it. Nothing here identifies the real toy:
 * the registry number is made from its name and claim date, not from its Bluetooth address.
 */
data class DroidRecord(val name: String, val kind: String, val registry: String, val lines: List<CardLine>, val build: DroidBuild) {
    /** The record as plain words, for a screen reader. */
    val spoken: String get() = (listOf("$name, $kind", "Registry $registry") + lines.map { "${it.label}: ${it.value}" }).joinToString(". ")

    companion object {
        fun of(d: SavedDroid, date: (Long) -> String): DroidRecord {
            val b = d.buildOrGuess
            val lines = buildList {
                PERSONALITIES[d.personality]?.let { add(CardLine("Chip", it)) }
                if (b.line.astromech) {
                    add(CardLine("Dome", "${b.domeStyle.label}, ${b.dome.words.lowercase()}", listOf(b.dome.main, b.dome.trim)))
                    add(CardLine("Body", "${b.bodyStyle.label}, ${b.body.words.lowercase()}", listOf(b.body.main, b.body.trim)))
                    add(CardLine("Legs", "${b.legStyle.label.removeSuffix(" legs")}, ${b.legs.words.lowercase()}", listOf(b.legs.main, b.legs.trim)))
                    if (b.centerStyle != CenterStyle.NONE) {
                        add(CardLine("Center", "${b.centerStyle.label}, ${b.center.words.lowercase()}", listOf(b.center.main, b.center.trim)))
                    }
                } else {
                    add(CardLine("Head", "${b.domeStyle.label}, ${b.dome.words.lowercase()}", listOf(b.dome.main, b.dome.trim)))
                    add(CardLine("Body", "${b.bodyStyle.label}, ${b.body.words.lowercase()}", listOf(b.body.main, b.body.trim)))
                }
                b.accessories.sortedBy { it.ordinal }.forEach { a ->
                    val paints = when {
                        a.colors.isEmpty() -> emptyList()
                        a.pieces.isEmpty() -> listOf(b.accent(a))
                        else -> a.pieces.indices.map { b.pieceColor(a, it + 1) }.distinct()
                    }
                    add(CardLine("Fitted", a.label, paints))
                }
                if (b.tools.isNotEmpty()) add(CardLine("Tools", b.tools.sortedBy { it.ordinal }.joinToString(", ") { it.label }))
                if (d.claimedAt > 0) add(CardLine("Claimed", date(d.claimedAt)))
            }
            // letters and digits only, steady for one droid, and nothing to do with its address
            val n = (d.name.uppercase() + d.claimedAt).fold(7L) { h, c -> (h * 31 + c.code) % 2_176_782_336L }
            val registry = "BSO-" + n.toString(36).uppercase().padStart(6, '0').chunked(3).joinToString("-")
            return DroidRecord(d.name, droidKind(d).ifBlank { b.line.label }, registry, lines, b)
        }
    }
}

private val HoloInk = Color(0xFF9BE8F2)
private val HoloDeep = Color(0xFF07121A)
private const val CARD_RATIO = 5f / 7f
private val CARD_WIDTH = 360.dp

/** The Share page: the card, how it's dressed, and the key that sends it. */
@Composable
internal fun ShareScreen(vm: DroidViewModel) {
    val roster by vm.roster.collectAsState()
    val active = roster.active
    if (active == null) {
        Column(Modifier.fillMaxSize().padding(12.dp)) { Hint("Claim a droid first, then come back to share it.") }
        return
    }
    var look by rememberSaveable { mutableStateOf(CardLook.DATACARD) }
    var note by remember { mutableStateOf<String?>(null) }
    val record = remember(active) { DroidRecord.of(active) { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) } }
    val layer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val card = @Composable { m: Modifier ->
        // drawn into a layer of its own, so the picture sent is the card and nothing around it
        // and always laid out at one size, then scaled to the room there is, so it reads the same on any screen
        BoxWithConstraints(m, contentAlignment = Alignment.Center) {
            val scale = maxWidth / CARD_WIDTH
            Box(
                Modifier.requiredSize(CARD_WIDTH, CARD_WIDTH / CARD_RATIO)
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .drawWithContent { layer.record { this@drawWithContent.drawContent() }; drawLayer(layer) },
            ) { DroidCard(record, look) }
        }
    }
    val controls = @Composable {
        Selector(CardLook.entries.map { it to it.label }, look, { look = it })
        Hint(
            when (look) {
                CardLook.DATACARD -> "The registry record, plain."
                CardLook.BACKDROP -> "Standing in the scene picked in Workshop, Backdrop; the hangar if none is."
                CardLook.HOLO -> "Thrown up by a projector."
            },
            Modifier.padding(top = 6.dp),
        )
        Spacer(Modifier.height(10.dp))
        PlateButton(
            "Share ${active.name}",
            {
                scope.launch {
                    note = runCatching { sendCard(context, layer.toImageBitmap().asAndroidBitmap(), record) }
                        .fold({ null }, { "Couldn't make the picture: ${it.message ?: it.javaClass.simpleName}" })
                }
            },
            Modifier.fillMaxWidth(), tone = Tone.Ochre, center = true,
        )
        note?.let { Hint(it, Modifier.padding(top = 6.dp)) }
        Hint("Sends a picture of the card through whatever app you pick. Nothing leaves the phone until you choose one.", Modifier.padding(top = 6.dp))
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxHeight().weight(1f), contentAlignment = Alignment.Center) { card(Modifier.fillMaxHeight().aspectRatio(CARD_RATIO)) }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { controls() }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                card(Modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(CARD_RATIO))
                Spacer(Modifier.height(12.dp))
                controls()
            }
        }
    }
}

/** The card itself, 4 by 5: header, the droid, and its record underneath. */
@Composable
fun DroidCard(record: DroidRecord, look: CardLook, modifier: Modifier = Modifier) {
    val holo = look == CardLook.HOLO
    val ink = if (holo) HoloInk else Batuu.Canvas
    val dim = if (holo) HoloInk.copy(alpha = 0.6f) else Batuu.Dust
    val chosen = LocalBackdrop.current
    val scene = when {
        look != CardLook.BACKDROP -> BackdropChoice(Backdrops.NONE)
        chosen.id != Backdrops.NONE -> chosen
        else -> BackdropChoice("hangar")
    }
    Column(
        modifier.fillMaxSize().clipToBounds()
            .background(if (holo) HoloDeep else Batuu.Stone)
            .clearAndSetSemantics { contentDescription = "Card for ${record.spoken}" },
    ) {
        Row(Modifier.fillMaxWidth().background(if (holo) HoloInk.copy(alpha = 0.12f) else Batuu.Ochre).padding(horizontal = 14.dp, vertical = 6.dp)) {
            Text("BLACK SPIRE OUTPOST", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = if (holo) HoloInk else Batuu.Soot, maxLines = 1)
            Text("DROID REGISTRY", style = MaterialTheme.typography.labelLarge, color = if (holo) HoloInk else Batuu.Soot, maxLines = 1)
        }
        // the figure takes its height and keeps its own shape; filling both ways would push it past the window
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            if (holo) {
                HoloProjector(Modifier.fillMaxSize())
                DroidFigure(
                    record.build, Modifier.fillMaxHeight().padding(top = 10.dp, bottom = 18.dp).hologram(),
                    description = "Hologram of ${record.name}",
                )
            } else {
                CompositionLocalProvider(LocalBackdrop provides scene) {
                    DroidStage(
                        record.build, Modifier.fillMaxSize().background(Batuu.StoneDeep),
                        figure = Modifier.fillMaxHeight().padding(top = 10.dp, bottom = 6.dp), description = "Drawing of ${record.name}",
                    )
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(record.name, Modifier.weight(1f), style = MaterialTheme.typography.displaySmall, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(record.registry, style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace), color = dim, maxLines = 1)
            }
            Text(record.kind, style = MaterialTheme.typography.titleSmall, color = if (holo) HoloInk else Batuu.Ochre, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(1.dp).background(dim.copy(alpha = 0.5f)))
            record.lines.forEach { line ->
                Row(Modifier.padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(line.label.uppercase(), Modifier.width(72.dp), style = MaterialTheme.typography.labelMedium, color = dim, maxLines = 1)
                    Text(line.value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    line.paints.forEach { PaintDab(it, holo) }
                }
            }
        }
    }
}

/** A dab of one of the droid's paints, as it is: the hologram keeps the true colour so the record stays useful. */
@Composable
private fun PaintDab(id: String, holo: Boolean) {
    val s = PartColors[id]
    Canvas(Modifier.padding(start = 4.dp).size(14.dp)) {
        val r = size.minDimension / 2f
        drawCircle(Color(s.argb.toInt()).copy(alpha = if (s.clear) 0.55f else 1f), r, center)
        drawCircle(if (holo) HoloInk else Color.Black.copy(alpha = 0.6f), r, center, style = Stroke(1.dp.toPx()))
    }
}

/** Turns what's drawn into a projection: washed to one blue, a little see-through, with scan lines across it. */
private fun Modifier.hologram() = drawWithContent {
    val tint = ColorMatrix(
        floatArrayOf(
            0.45f, 0f, 0f, 0f, 20f,
            0f, 0.95f, 0f, 0f, 60f,
            0f, 0f, 1.05f, 0f, 80f,
            0f, 0f, 0f, 0.86f, 0f,
        ),
    )
    tint.timesAssign(ColorMatrix().apply { setToSaturation(0f) })
    drawIntoCanvas { c ->
        c.saveLayer(Rect(Offset.Zero, size), Paint().apply { colorFilter = ColorFilter.colorMatrix(tint) })
        drawContent()
        c.restore()
    }
    val step = 3.dp.toPx()
    var y = 0f
    while (y < size.height) { drawRect(HoloDeep.copy(alpha = 0.28f), Offset(0f, y), Size(size.width, step / 3f)); y += step }
}

/** The projector's light: a cone up from a plate on the floor, and a glow behind the droid. */
@Composable
private fun HoloProjector(modifier: Modifier) {
    Canvas(modifier) {
        val base = Offset(size.width / 2f, size.height - 8.dp.toPx())
        drawCircle(Brush.radialGradient(listOf(HoloInk.copy(alpha = 0.22f), Color.Transparent), center, size.minDimension * 0.6f), size.minDimension * 0.6f, center)
        val cone = Path().apply {
            moveTo(base.x - size.width * 0.07f, base.y); lineTo(base.x + size.width * 0.07f, base.y)
            lineTo(size.width * 0.9f, 0f); lineTo(size.width * 0.1f, 0f); close()
        }
        drawPath(cone, Brush.verticalGradient(listOf(Color.Transparent, HoloInk.copy(alpha = 0.16f))))
        drawOval(HoloInk.copy(alpha = 0.8f), Offset(base.x - size.width * 0.1f, base.y - 3.dp.toPx()), Size(size.width * 0.2f, 6.dp.toPx()))
    }
}

/** Saves the card as a PNG in the app's cache and hands it to the share sheet. */
internal fun sendCard(context: Context, card: Bitmap, record: DroidRecord) {
    val dir = File(context.cacheDir, "share").apply { mkdirs() }
    val file = File(dir, "droid-card.png")
    // a layer's bitmap lives on the GPU; PNG needs a copy in memory
    val soft = if (card.config == Bitmap.Config.HARDWARE) card.copy(Bitmap.Config.ARGB_8888, false) else card
    file.outputStream().use { soft.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".share", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, "${record.name}, ${record.kind}. Registry ${record.registry}.")
        clipData = android.content.ClipData.newRawUri(record.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Share ${record.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

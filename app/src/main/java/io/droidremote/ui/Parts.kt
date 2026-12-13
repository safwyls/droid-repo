package io.droidremote.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

enum class Tone(val fill: Color, val text: Color) {
    Ochre(Batuu.Ochre, Batuu.Soot),
    Metal(Batuu.PanelHi, Batuu.Canvas),
    Oxide(Batuu.Oxide, Batuu.Canvas),
    Live(Batuu.VerdigrisDeep, Batuu.Canvas),
}

/** Path for a plate with the top-left and bottom-right corners cut, like stamped sheet metal. */
private fun platePath(size: Size, cut: Float): Path = Path().apply {
    moveTo(cut, 0f)
    lineTo(size.width, 0f)
    lineTo(size.width, size.height - cut)
    lineTo(size.width - cut, size.height)
    lineTo(0f, size.height)
    lineTo(0f, cut)
    close()
}

/**
 * Stamped metal plate: fill, a lit top edge, a shadowed bottom edge and optional rivets
 * in the two uncut corners.
 */
fun Modifier.plate(fill: Color, cut: Dp = 10.dp, rivets: Boolean = false, outline: Color? = null): Modifier =
    drawWithCache {
        val c = cut.toPx()
        val path = platePath(size, c)
        val hl = Batuu.Canvas.copy(alpha = 0.10f)
        val sh = Color.Black.copy(alpha = 0.35f)
        val px = 1.dp.toPx()
        val r = 2.5.dp.toPx()
        val inset = 7.dp.toPx()
        onDrawBehind {
            drawPath(path, fill)
            clipPath(path) {
                drawLine(hl, Offset(c, px / 2), Offset(size.width, px / 2), px)
                drawLine(hl, Offset(px / 2, c), Offset(px / 2, size.height), px)
                drawLine(sh, Offset(0f, size.height - px / 2), Offset(size.width - c, size.height - px / 2), px * 1.5f)
                drawLine(sh, Offset(size.width - px / 2, 0f), Offset(size.width - px / 2, size.height - c), px * 1.5f)
            }
            if (outline != null) drawPath(path, outline, style = androidx.compose.ui.graphics.drawscope.Stroke(px * 1.5f))
            if (rivets) {
                listOf(Offset(size.width - inset, inset), Offset(inset, size.height - inset)).forEach { p ->
                    drawCircle(Color.Black.copy(alpha = 0.4f), r, p + Offset(px * 0.6f, px * 0.6f))
                    drawCircle(Batuu.Edge, r, p)
                    drawCircle(Batuu.Canvas.copy(alpha = 0.18f), r * 0.45f, p - Offset(r * 0.3f, r * 0.3f))
                }
            }
        }
    }

/** A pressable plate. Sinks a pixel when pressed; shows an ochre outline under keyboard or gamepad focus. */
@Composable
fun PlateButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.Metal,
    enabled: Boolean = true,
    cut: Dp = 7.dp,
    padding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.labelLarge,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val fill = when {
        !enabled -> Batuu.Panel
        pressed -> lerpColor(tone.fill, Color.Black, 0.22f)
        else -> tone.fill
    }
    Box(
        modifier
            .heightIn(min = 44.dp)
            .plate(fill, cut, outline = if (focused) Batuu.Ochre else null)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(padding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = style,
            color = if (enabled) tone.text else Batuu.Dust.copy(alpha = 0.6f),
            textAlign = TextAlign.Center,
            modifier = Modifier.offset(y = if (pressed) 1.dp else 0.dp),
        )
    }
}

/** Selectable tag: lit verdigris when on, a bare scuffed outline when off. */
@Composable
fun Tag(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = CutCornerShape(topStart = 6.dp, bottomEnd = 6.dp)
    Box(
        modifier
            .heightIn(min = 40.dp)
            .then(
                if (selected) Modifier.plate(Batuu.VerdigrisDeep, 6.dp, outline = if (focused) Batuu.Ochre else Batuu.Verdigris)
                else Modifier.border(1.dp, if (focused) Batuu.Ochre else Batuu.Edge, shape)
            )
            .clickable(source, indication = null, role = Role.Checkbox, onClick = onClick)
            .semantics { stateDescription = if (selected) "on" else "off" }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = if (selected) Batuu.Canvas else Batuu.Dust)
    }
}

/** Two- or three-way selector cut from one plate. */
@Composable
fun <T> Selector(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.plate(Batuu.StoneDeep, 7.dp).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .then(if (on) Modifier.plate(Batuu.VerdigrisDeep, 5.dp) else Modifier)
                    .clickable(role = Role.RadioButton) { onSelect(value) }
                    .semantics { stateDescription = if (on) "selected" else "not selected" },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) Batuu.Canvas else Batuu.Dust)
            }
        }
    }
}

/**
 * Lever slider on an engraved groove. Tap to jump, drag to adjust, and TalkBack can set it
 * through the progress semantics.
 */
@Composable
fun Gauge(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    hint: String? = null,
    onChange: (Float) -> Unit,
) {
    val change by rememberUpdatedState(onChange)
    fun snap(v: Float): Float {
        val c = v.coerceIn(range.start, range.endInclusive)
        if (steps <= 0) return c
        val step = (range.endInclusive - range.start) / (steps + 1)
        return range.start + ((c - range.start) / step).roundToInt() * step
    }
    val frac = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    Column(modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Batuu.Canvas)
            Text(valueText, style = MaterialTheme.typography.titleMedium, color = Batuu.Ochre)
        }
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = Batuu.Dust)
        Box(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
                .semantics {
                    contentDescription = label
                    stateDescription = valueText
                    progressBarRangeInfo = ProgressBarRangeInfo(value, range, steps)
                    setProgress { t -> change(snap(t)); true }
                }
                .pointerInput(range, steps) {
                    detectTapGestures { p -> change(snap(range.start + (p.x / size.width) * (range.endInclusive - range.start))) }
                }
                .pointerInput(range, steps) {
                    detectHorizontalDragGestures { ch, _ ->
                        ch.consume()
                        change(snap(range.start + (ch.position.x / size.width).coerceIn(0f, 1f) * (range.endInclusive - range.start)))
                    }
                }
                .drawWithCache {
                    val grooveH = 8.dp.toPx()
                    val top = size.height / 2 - grooveH / 2
                    val leverW = 12.dp.toPx()
                    val leverH = 28.dp.toPx()
                    val px = 1.dp.toPx()
                    val travel = size.width - leverW
                    onDrawBehind {
                        // groove
                        drawRoundRect(Batuu.StoneDeep, Offset(0f, top), Size(size.width, grooveH), CornerRadius(px * 2))
                        drawLine(Color.Black.copy(alpha = 0.5f), Offset(0f, top + px / 2), Offset(size.width, top + px / 2), px)
                        drawLine(Batuu.Canvas.copy(alpha = 0.08f), Offset(0f, top + grooveH), Offset(size.width, top + grooveH), px)
                        // fill
                        val x = leverW / 2 + frac * travel
                        drawRoundRect(Batuu.OchreDeep, Offset(px, top + px * 2), Size(x, grooveH - px * 4), CornerRadius(px))
                        // notches every tenth
                        for (i in 0..10) {
                            val nx = leverW / 2 + travel * i / 10f
                            val h = if (i % 5 == 0) 5.dp.toPx() else 3.dp.toPx()
                            drawLine(Batuu.Edge, Offset(nx, top + grooveH + 3.dp.toPx()), Offset(nx, top + grooveH + 3.dp.toPx() + h), px)
                        }
                        // lever
                        val lx = x - leverW / 2
                        val ly = size.height / 2 - leverH / 2
                        drawRoundRect(Color.Black.copy(alpha = 0.4f), Offset(lx + px, ly + px * 2), Size(leverW, leverH), CornerRadius(px * 2))
                        drawRoundRect(Batuu.PanelHi, Offset(lx, ly), Size(leverW, leverH), CornerRadius(px * 2))
                        drawLine(Batuu.Canvas.copy(alpha = 0.15f), Offset(lx + px, ly + px), Offset(lx + leverW - px, ly + px), px)
                        drawLine(Batuu.Ochre, Offset(x, ly + 5.dp.toPx()), Offset(x, ly + leverH - 5.dp.toPx()), px * 2)
                    }
                },
        )
    }
}

/** Indicator lamp. Glows when lit. */
@Composable
fun Lamp(lit: Boolean, color: Color = Batuu.Verdigris, size: Dp = 10.dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size * 2).drawWithCache {
            val r = size.toPx() / 2
            val c = Offset(this.size.width / 2, this.size.height / 2)
            val glow = Brush.radialGradient(listOf(color.copy(alpha = 0.45f), Color.Transparent), c, r * 2)
            onDrawBehind {
                if (lit) drawCircle(glow, r * 2, c)
                drawCircle(Color.Black.copy(alpha = 0.5f), r + 1.5f, c)
                drawCircle(if (lit) color else lerpColor(color, Batuu.StoneDeep, 0.75f), r, c)
                drawCircle(Color.White.copy(alpha = if (lit) 0.35f else 0.08f), r * 0.35f, c - Offset(r * 0.3f, r * 0.3f))
            }
        }
    )
}

/** Stop control: oxide plate with hazard bands at both ends. */
@Composable
fun StopPlate(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Box(
        modifier
            .height(64.dp)
            .plate(if (pressed) Batuu.Oxide else Batuu.OxideHi, 12.dp)
            .drawWithCache {
                val band = 34.dp.toPx()
                val stripe = 9.dp.toPx()
                val path = platePath(size, 12.dp.toPx())
                onDrawBehind {
                    clipPath(path) {
                        for (end in listOf(0f, size.width - band)) {
                            drawRect(Batuu.Soot, Offset(end, 0f), Size(band, size.height))
                            var x = end - size.height
                            while (x < end + band) {
                                val p = Path().apply {
                                    moveTo(x, size.height); lineTo(x + stripe, size.height)
                                    lineTo(x + stripe + size.height, 0f); lineTo(x + size.height, 0f); close()
                                }
                                clipRectEnd(end, band) { drawPath(p, Batuu.Ochre.copy(alpha = 0.85f)) }
                                x += stripe * 2
                            }
                        }
                    }
                }
            }
            .clickable(source, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.headlineSmall,
            color = Batuu.Canvas,
            modifier = Modifier.offset(y = if (pressed) 1.dp else 0.dp),
        )
    }
}

private inline fun androidx.compose.ui.graphics.drawscope.DrawScope.clipRectEnd(
    left: Float, width: Float, block: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit,
) = clipRect(left, 0f, left + width, size.height, block = block)

/** Press-and-hold control used by calibration. */
@Composable
fun HoldPlate(label: String, active: Boolean, modifier: Modifier = Modifier, onPress: () -> Unit, onRelease: () -> Unit) {
    var held by remember { mutableStateOf(false) }
    Box(
        modifier
            .heightIn(min = 52.dp)
            .plate(if (held || active) Batuu.Ochre else Batuu.PanelHi, 8.dp)
            .focusable()
            .semantics { role = Role.Button }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    held = true; onPress()
                    waitForUpOrCancellation()
                    held = false; onRelease()
                }
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (held || active) Batuu.Soot else Batuu.Canvas, textAlign = TextAlign.Center)
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, hint: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = Batuu.Canvas)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = Batuu.Dust)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked, onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Batuu.Verdigris, checkedTrackColor = Batuu.VerdigrisDeep, checkedBorderColor = Batuu.Verdigris,
                uncheckedThumbColor = Batuu.Dust, uncheckedTrackColor = Batuu.StoneDeep, uncheckedBorderColor = Batuu.Edge,
            ),
        )
    }
}

/** Section heading on a screen. Stencil, sentence case, no decoration. */
@Composable
fun Heading(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(top = 10.dp, bottom = 2.dp), style = MaterialTheme.typography.titleLarge, color = Batuu.Canvas)

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = Batuu.Dust)

fun lerpColor(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t)

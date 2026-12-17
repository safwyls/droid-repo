package io.droidremote.ui

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.background
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin

/*
 * Controls are vintage keyboard keys (Andor's "big, chunky button" brief): a face that rides on a
 * visible side wall and really travels when pressed. Latching state shows on chrome-ring lamps
 * mounted beside the key, as on the original trilogy panels, so a thumb never covers them.
 */

/** Key colourways: face gradient, side wall, edge and legend. */
enum class Tone(val top: Color, val bottom: Color, val side: Color, val edge: Color, val text: Color) {
    Bone(Color(0xFFE4D8BE), Color(0xFFD2C4A6), Color(0xFF8F8268), Color(0xFF8C7F66), Color(0xFF2A241E)),
    Metal(Color(0xFF57504A), Color(0xFF463F38), Color(0xFF2A2520), Color(0xFF1E1A16), Batuu.Canvas),
    Ochre(Color(0xFFE2B05C), Color(0xFFC48F3C), Color(0xFF7E5A24), Color(0xFF6A4B1C), Color(0xFF2A1E0E)),
    Oxide(Color(0xFFCE5C40), Color(0xFFA8432D), Color(0xFF5E2316), Color(0xFF4A1C12), Color(0xFFFBEBDD)),
}

private val KeyDepth = 6.dp
private val KeyRadius = 7.dp

/**
 * Panel: a rounded sheet-metal plate with a lit top edge, a shadowed bottom edge and,
 * optionally, slotted screws in two corners. [cut] is the corner radius (kept for old call sites).
 */
fun Modifier.plate(fill: Color, cut: Dp = 6.dp, rivets: Boolean = false, outline: Color? = null): Modifier =
    drawWithCache {
        val r = CornerRadius(cut.coerceAtMost(8.dp).toPx())
        val px = 1.dp.toPx()
        val screwR = 3.5.dp.toPx()
        val inset = 8.dp.toPx()
        onDrawBehind {
            drawRoundRect(Color.Black.copy(alpha = 0.35f), Offset(0f, 2 * px), size, r)
            drawRoundRect(fill, Offset.Zero, size, r)
            drawLine(Batuu.Canvas.copy(alpha = 0.09f), Offset(r.x, px / 2), Offset(size.width - r.x, px / 2), px)
            if (outline != null) drawRoundRect(outline, Offset.Zero, size, r, style = Stroke(px * 1.5f))
            if (rivets) {
                listOf(Offset(size.width - inset, inset), Offset(inset, size.height - inset)).forEach { p ->
                    drawCircle(Brush.radialGradient(listOf(Color(0xFF9B9387), Color(0xFF47423C)), p - Offset(screwR * .3f, screwR * .3f), screwR * 1.4f), screwR, p)
                    drawLine(Color(0xFF191512), p + Offset(-screwR * .7f, screwR * .7f), p + Offset(screwR * .7f, -screwR * .7f), px * 1.2f)
                }
            }
        }
    }

/**
 * Chrome-ring lamp: a polished bezel around a domed lens. Dark lens when off; lit, it glows.
 * [size] is the lens radius-ish scale kept from the old flat lamp; the bezel is drawn around it.
 */
@Composable
fun Lamp(lit: Boolean, color: Color = Batuu.Verdigris, size: Dp = 8.dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size * 2.4f).drawWithCache {
            val c = Offset(this.size.width / 2, this.size.height / 2)
            val bezel = this.size.minDimension / 2
            val lens = bezel * 0.68f
            val chrome = Brush.linearGradient(
                0f to Color(0xFFEDE7DC), 0.45f to Color(0xFF8A8379), 0.62f to Color(0xFF565049), 1f to Color(0xFFCFC8BC),
                start = c - Offset(bezel, bezel), end = c + Offset(bezel, bezel),
            )
            val dark = lerpColor(color, Color(0xFF14110E), 0.72f)
            val lensBrush = if (lit) {
                Brush.radialGradient(listOf(lerpColor(color, Color.White, 0.75f), color, lerpColor(color, Color.Black, 0.45f)), c - Offset(lens * .25f, lens * .3f), lens * 1.3f)
            } else {
                Brush.radialGradient(listOf(lerpColor(dark, Color.White, 0.12f), dark, lerpColor(dark, Color.Black, 0.5f)), c - Offset(lens * .25f, lens * .3f), lens * 1.3f)
            }
            val glow = Brush.radialGradient(listOf(color.copy(alpha = 0.55f), Color.Transparent), c, bezel * 1.9f)
            onDrawBehind {
                if (lit) drawCircle(glow, bezel * 1.9f, c)
                drawCircle(Color.Black.copy(alpha = 0.5f), bezel, c + Offset(0f, 1.dp.toPx()))
                drawCircle(chrome, bezel, c)
                drawCircle(lensBrush, lens, c)
                drawCircle(Color.Black.copy(alpha = 0.35f), lens, c, style = Stroke(1.dp.toPx()))
                drawCircle(Color.White.copy(alpha = if (lit) 0.55f else 0.14f), lens * 0.3f, c - Offset(lens * .32f, lens * .36f))
            }
        }
    )
}

/**
 * The key itself. The face sits on its side wall and sinks 4dp while pressed, 3dp while latched.
 * [lamp] adds a chrome-ring lamp in the top-right corner (null for none).
 */
@Composable
fun KeyCap(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.Metal,
    enabled: Boolean = true,
    latched: Boolean = false,
    lamp: Boolean? = null,
    lampColor: Color = Batuu.Verdigris,
    role: Role = Role.Button,
    contentAlignment: Alignment = Alignment.TopStart,
    padding: PaddingValues = PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
    minHeight: Dp = 44.dp,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val travel by animateDpAsState(
        when { pressed && enabled -> 4.dp; latched -> 3.dp; else -> 0.dp },
        tween(if (pressed) 40 else 90), label = "travel",
    )
    val faceTop = if (enabled) tone.top else Batuu.Panel
    val faceBottom = if (enabled) tone.bottom else Batuu.Panel
    val side = if (enabled) tone.side else Batuu.StoneDeep
    Box(
        modifier
            .then(
                if (onLongClick == null) Modifier.clickable(source, indication = null, enabled = enabled, role = role, onClick = onClick)
                else Modifier.combinedClickable(source, indication = null, enabled = enabled, role = role, onLongClick = onLongClick, onClick = onClick),
            )
            .padding(bottom = KeyDepth)
            .heightIn(min = minHeight)
            .drawBehind {
                val t = travel.toPx()
                val d = KeyDepth.toPx()
                val r = CornerRadius(KeyRadius.toPx())
                val px = 1.dp.toPx()
                // floor shadow shrinks as the key goes down
                drawRoundRect(Color.Black.copy(alpha = 0.42f * (1f - t / d * 0.6f)), Offset(0f, d + 3 * px - t * 0.5f), size, r)
                drawRoundRect(side, Offset(0f, d), size, r)
                drawRoundRect(Brush.verticalGradient(listOf(faceTop, faceBottom), startY = t, endY = t + size.height), Offset(0f, t), size, r)
                drawRoundRect(tone.edge.copy(alpha = if (enabled) 1f else 0.4f), Offset(0f, t), size, r, style = Stroke(px))
                drawLine(Color.White.copy(alpha = if (tone == Tone.Metal) 0.12f else 0.45f), Offset(r.x, t + 1.5f * px), Offset(size.width - r.x, t + 1.5f * px), px * 1.5f)
                if (focused) drawRoundRect(Batuu.Ochre, Offset(-3 * px, t - 3 * px), Size(size.width + 6 * px, size.height + 6 * px), CornerRadius(r.x + 3 * px), style = Stroke(px * 2))
            },
        propagateMinConstraints = true,
    ) {
        Box(
            Modifier
                .graphicsLayer { translationY = travel.toPx() }
                .padding(padding)
                .padding(end = if (lamp != null) 18.dp else 0.dp),
            contentAlignment = contentAlignment,
            content = content,
        )
        if (lamp != null) {
            Box(Modifier.fillMaxSize().graphicsLayer { translationY = travel.toPx() }, contentAlignment = Alignment.TopEnd) {
                Lamp(lamp, lampColor, 7.dp, Modifier.padding(top = 4.dp, end = 4.dp))
            }
        }
    }
}

/** A key with a text legend: top-left like a terminal key, or centred for the big ones. */
@Composable
fun PlateButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.Metal,
    enabled: Boolean = true,
    cut: Dp = 7.dp,
    padding: PaddingValues = PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
    style: TextStyle = MaterialTheme.typography.labelLarge,
    center: Boolean = false,
    latched: Boolean = false,
    lamp: Boolean? = null,
    textColor: Color? = null,
    onLongClick: (() -> Unit)? = null,
) {
    KeyCap(
        onClick, modifier, tone, enabled, latched, lamp,
        contentAlignment = if (center) Alignment.Center else Alignment.TopStart,
        padding = padding,
        onLongClick = onLongClick,
    ) {
        Text(
            text,
            style = style,
            color = if (!enabled) Batuu.Dust.copy(alpha = 0.7f) else textColor ?: tone.text,
            textAlign = if (center) TextAlign.Center else TextAlign.Start,
        )
    }
}

/** One-of-several choice in a single row: latching keys, each with its lamp to the side. */
@Composable
fun <T> Selector(options: List<Pair<T, String>>, selected: T?, onSelect: (T) -> Unit, modifier: Modifier = Modifier) =
    ChoiceGrid(options, selected, onSelect, columns = options.size, modifier = modifier)

/**
 * One-of-many choice as a grid of equal cells, lamp then key in each, so the lamps line up in columns
 * like an indicator panel. A short last row keeps the same cell width. [selected] null lights nothing.
 */
@Composable
fun <T> ChoiceGrid(options: List<Pair<T, String>>, selected: T?, onSelect: (T) -> Unit, columns: Int, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (value, label) ->
                    val on = value == selected
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        // the key reserves 6dp below for its side wall; lift the lamp to the face's centre
                        Lamp(on, Batuu.Verdigris, 8.dp, Modifier.padding(bottom = 6.dp))
                        Spacer(Modifier.width(6.dp))
                        KeyCap(
                            { onSelect(value) },
                            Modifier.weight(1f).semantics { stateDescription = if (on) "selected" else "not selected" },
                            tone = Tone.Metal, latched = on, role = Role.RadioButton,
                        ) {
                            Text(
                                label, style = MaterialTheme.typography.labelLarge, color = if (on) Batuu.Canvas else Batuu.Dust,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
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

/** Stop: the oxide key, big and centred. */
@Composable
fun StopPlate(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    KeyCap(onClick, modifier, tone = Tone.Oxide, contentAlignment = Alignment.Center, minHeight = 60.dp) {
        Text(text, style = MaterialTheme.typography.headlineSmall, color = Tone.Oxide.text)
    }
}

/** Press-and-hold key used by calibration: held down (latched) and ochre while you hold it. */
@Composable
fun HoldPlate(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    keyHeight: Dp = 48.dp,
    description: String? = null,
    onPress: () -> Unit,
    onRelease: () -> Unit,
) {
    var held by remember { mutableStateOf(false) }
    val down = held || active
    Box(
        modifier
            .focusable()
            // a symbol label ("▲") is read out by [description] instead
            .then(if (description != null) Modifier.clearAndSetSemantics { role = Role.Button; contentDescription = description } else Modifier.semantics { role = Role.Button })
            .pointerInput(Unit) {
                // Watch the touch on the way in, before the key's own tap handling or the page's scrolling can
                // claim it, and claim it here: otherwise the key underneath took the press and the hold never
                // started, and a finger that drifted a little scrolled the page and ended it early.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    down.consume()
                    held = true; onPress()
                    try {
                        while (true) {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            e.changes.forEach { it.consume() }
                            if (e.changes.none { it.pressed }) break
                        }
                    } finally {
                        // also when the key leaves the screen mid-hold, so the motor never keeps running
                        held = false; onRelease()
                    }
                }
            },
    ) {
        // The key draws itself; the gesture above drives it, so its own click does nothing.
        KeyCap({}, Modifier.fillMaxWidth(), tone = if (down) Tone.Ochre else Tone.Metal, latched = down,
            contentAlignment = Alignment.Center, minHeight = keyHeight) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = if (down) Tone.Ochre.text else Batuu.Canvas, textAlign = TextAlign.Center)
        }
    }
}

/** On/off setting: a latching key that stays down with its lamp lit while on. */
@Composable
fun SwitchRow(label: String, checked: Boolean, hint: String? = null, onChange: (Boolean) -> Unit) {
    // The whole row is the switch, so the label works as a target and a screen reader hears its name with the state.
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = Batuu.Canvas)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = Batuu.Dust)
        }
        Spacer(Modifier.width(12.dp))
        Lamp(checked, Batuu.Verdigris, 8.dp, Modifier.padding(bottom = 6.dp))
        Spacer(Modifier.width(8.dp))
        KeyCap(
            { onChange(!checked) },
            Modifier.widthIn(min = 72.dp).clearAndSetSemantics { },
            tone = Tone.Metal, latched = checked, role = Role.Switch,
        ) {
            Text(if (checked) "On" else "Off", style = MaterialTheme.typography.labelLarge, color = if (checked) Batuu.Canvas else Batuu.Dust)
        }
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

/** The app's own small icons, drawn as strokes on a 24-unit grid so they sit with the stencil type. */
enum class Glyph { Droid, Drive, Sounds, Routines, Workshop, Back, Forward, Down, Up, Tune, Share }

@Composable
fun GlyphIcon(glyph: Glyph, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, size: Dp = 24.dp) {
    Canvas(modifier.size(size)) {
        val u = this.size.minDimension / 24f
        val w = 2f * u
        val stroke = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(tint, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), w, StrokeCap.Round)
        fun bend(vararg p: Float) = drawPath(
            Path().apply { moveTo(p[0] * u, p[1] * u); for (i in 2 until p.size step 2) lineTo(p[i] * u, p[i + 1] * u) }, tint, style = stroke,
        )
        when (glyph) {
            // a stick seen from above
            Glyph.Drive -> { drawCircle(tint, 9f * u, center, style = stroke); drawCircle(tint, 3.6f * u, center) }
            Glyph.Sounds -> { line(4f, 10f, 4f, 14f); line(9.3f, 6f, 9.3f, 18f); line(14.7f, 9f, 14.7f, 15f); line(20f, 4f, 20f, 20f) }
            // an astromech from the front: dome with its eye, body, a leg each side
            Glyph.Droid -> {
                drawArc(tint, 180f, 180f, false, Offset(6.5f * u, 4f * u), Size(11f * u, 11f * u), style = stroke)
                line(6.5f, 9.5f, 17.5f, 9.5f)
                drawCircle(tint, 1.3f * u, Offset(12f * u, 6.8f * u))
                bend(7.5f, 12.5f, 7.5f, 19.5f, 16.5f, 19.5f, 16.5f, 12.5f, 7.5f, 12.5f)
                line(3.8f, 11.5f, 3.8f, 20.5f); line(20.2f, 11.5f, 20.2f, 20.5f)
            }
            Glyph.Routines -> listOf(6f, 12f, 18f).forEach { y -> drawCircle(tint, 1.4f * u, Offset(4.5f * u, y * u)); line(9f, y, 20f, y) }
            // a hex nut
            Glyph.Workshop -> {
                val hex = Path().apply {
                    for (i in 0 until 6) {
                        val a = i * (PI / 3).toFloat()
                        val x = (12f + 9.5f * cos(a)) * u
                        val y = (12f + 9.5f * sin(a)) * u
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                    close()
                }
                drawPath(hex, tint, style = stroke)
                drawCircle(tint, 3.6f * u, center, style = stroke)
            }
            Glyph.Back -> bend(15f, 5f, 8f, 12f, 15f, 19f)
            Glyph.Forward -> bend(9f, 5f, 16f, 12f, 9f, 19f)
            Glyph.Down -> bend(6f, 9f, 12f, 15f, 18f, 9f)
            Glyph.Up -> bend(6f, 15f, 12f, 9f, 18f, 15f)
            Glyph.Tune -> {
                line(4f, 8f, 20f, 8f); line(4f, 16f, 20f, 16f)
                drawCircle(tint, 2.8f * u, Offset(9f * u, 8f * u)); drawCircle(tint, 2.8f * u, Offset(15f * u, 16f * u))
            }
            // the usual share mark: one point sent out to two
            Glyph.Share -> {
                line(7f, 12f, 17f, 6f); line(7f, 12f, 17f, 18f)
                drawCircle(tint, 3f * u, Offset(6.5f * u, 12f * u)); drawCircle(tint, 3f * u, Offset(17.5f * u, 5.5f * u)); drawCircle(tint, 3f * u, Offset(17.5f * u, 18.5f * u))
            }
        }
    }
}

/** A titled panel of menu rows. */
@Composable
fun MenuGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, Modifier.padding(start = 4.dp, top = 12.dp, bottom = 6.dp), style = MaterialTheme.typography.labelMedium, color = Batuu.Ochre)
    Column(Modifier.fillMaxWidth().plate(Batuu.Panel, 10.dp), content = content)
}

/** One line of a menu: what it is, what it's set to, and a chevron because it opens a page. */
@Composable
fun MenuRow(title: String, summary: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = Batuu.Canvas)
            if (summary != null) Text(summary, style = MaterialTheme.typography.bodySmall, color = Batuu.Dust, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        GlyphIcon(Glyph.Forward, tint = Batuu.Dust, size = 20.dp)
    }
}

/**
 * A section that stays folded until it's wanted, for the things most owners use once: the header says what's
 * inside and, in [summary], how it stands, so it rarely needs opening just to check.
 */
@Composable
fun Fold(title: String, summary: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().plate(Batuu.Panel, 10.dp)) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = if (open) "Fold away" else "Open") { open = !open }
                .semantics { stateDescription = if (open) "open" else "folded" }
                .heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = Batuu.Canvas)
                if (summary != null) Text(summary, style = MaterialTheme.typography.bodySmall, color = Batuu.Dust)
            }
            Spacer(Modifier.width(8.dp))
            GlyphIcon(if (open) Glyph.Up else Glyph.Down, tint = Batuu.Dust, size = 20.dp)
        }
        if (open) Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp), content = content)
    }
}

/** One section of a [Dropdown]: an optional heading, then its choices as (value, label). */
data class DropdownSection<T>(val heading: String?, val options: List<Pair<T, String>>)

/**
 * A key that drops a list open, for choices that grow past what a grid of keys can hold, like routines. The
 * key shows the current choice and a chevron; the list opens on a stone panel, the current choice lit with a
 * lamp beside it, in [sections] with their headings.
 */
@Composable
fun <T> Dropdown(
    sections: List<DropdownSection<T>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "Choose",
    /** What the choice is for, read out by a screen reader when there's no [label] shown above the key. */
    name: String? = null,
) {
    var open by remember { mutableStateOf(false) }
    val current = sections.flatMap { it.options }.firstOrNull { it.first == selected }?.second
    Column(modifier) {
        if (label != null) Text(label, style = MaterialTheme.typography.labelMedium, color = Batuu.Dust, modifier = Modifier.padding(bottom = 4.dp))
        Box {
            KeyCap(
                { open = true }, Modifier.fillMaxWidth().semantics {
                    stateDescription = current ?: placeholder
                    contentDescription = "${label ?: name ?: "Choice"}: ${current ?: placeholder}. Opens a list."
                },
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        current ?: placeholder, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge, color = if (current != null) Batuu.Canvas else Batuu.Dust,
                    )
                    Text(if (open) "▴" else "▾", style = MaterialTheme.typography.labelLarge, color = Batuu.Ochre)
                }
            }
            DropdownMenu(
                expanded = open,
                onDismissRequest = { open = false },
                containerColor = Batuu.StoneDeep,
                border = BorderStroke(1.dp, Batuu.Edge),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.widthIn(min = 220.dp),
            ) {
                sections.forEachIndexed { i, section ->
                    if (section.options.isEmpty()) return@forEachIndexed
                    if (section.heading != null) {
                        if (i > 0) Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(Batuu.Edge))
                        Text(
                            section.heading, style = MaterialTheme.typography.labelMedium, color = Batuu.Ochre,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                    section.options.forEach { (value, text) ->
                        DropdownMenuItem(
                            text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
                            onClick = { open = false; onSelect(value) },
                            leadingIcon = { Lamp(value == selected, Batuu.Verdigris, 6.dp) },
                            colors = MenuDefaults.itemColors(textColor = Batuu.Canvas),
                            modifier = Modifier.semantics { if (value == selected) stateDescription = "selected" },
                        )
                    }
                }
            }
        }
    }
}

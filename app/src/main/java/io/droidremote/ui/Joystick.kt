package io.droidremote.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class StickAxes { BOTH, X_ONLY, Y_ONLY }

/**
 * Touch stick drawn as a machined dial: tick-marked bezel, a dark bowl, the deadzone as a
 * dashed inner ring, and an ochre cap. Reports x (right +) and y (up +) in -1..1 and springs
 * back to centre on release. Each stick tracks its own pointer, so two work at once.
 */
@Composable
fun Joystick(
    modifier: Modifier = Modifier,
    axes: StickAxes = StickAxes.BOTH,
    label: String = "",
    deadzone: Float = 0.08f,
    /** Locked sticks are dimmed and ignore touches (a parked droid's wheel sticks). */
    locked: Boolean = false,
    onMove: (Float, Float) -> Unit,
) {
    var knob by remember { mutableStateOf(Offset.Zero) } // normalised -1..1, y down
    val move by rememberUpdatedState(onMove)
    LaunchedEffect(locked) { if (locked) knob = Offset.Zero }

    Box(
        modifier
            .aspectRatio(1f)
            .alpha(if (locked) 0.35f else 1f)
            .semantics { contentDescription = if (locked) "$label stick, locked while parked" else "$label stick" }
            .pointerInput(axes, locked) {
                if (locked) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val id = down.id
                    val radius = min(size.width, size.height) / 2f * 0.74f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    fun update(p: Offset) {
                        var dx = (p.x - center.x) / radius
                        var dy = (p.y - center.y) / radius
                        if (axes == StickAxes.X_ONLY) dy = 0f
                        if (axes == StickAxes.Y_ONLY) dx = 0f
                        val len = sqrt(dx * dx + dy * dy)
                        if (len > 1f) { dx /= len; dy /= len }
                        knob = Offset(dx, dy)
                        move(dx, -dy)
                    }
                    update(down.position)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == id } ?: break
                        if (!change.pressed) break
                        update(change.position)
                        change.consume()
                    }
                    knob = Offset.Zero
                    move(0f, 0f)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            val outer = min(size.width, size.height) / 2f * 0.97f
            val r = min(size.width, size.height) / 2f * 0.74f
            val c = Offset(size.width / 2f, size.height / 2f)
            val px = 1.dp.toPx()

            // bezel
            drawCircle(Color.Black.copy(alpha = 0.45f), outer, c + Offset(px, px * 2))
            drawCircle(Batuu.PanelHi, outer, c)
            drawCircle(Batuu.Canvas.copy(alpha = 0.08f), outer - px, c, style = Stroke(px))
            for (i in 0 until 48) {
                val a = (i / 48f) * 2 * Math.PI.toFloat() - Math.PI.toFloat() / 2
                val long = i % 6 == 0
                val r0 = outer - (if (long) 9.dp.toPx() else 5.dp.toPx())
                val r1 = outer - 2.dp.toPx()
                drawLine(
                    if (long) Batuu.Ochre.copy(alpha = 0.8f) else Batuu.Edge,
                    c + Offset(cos(a) * r0, sin(a) * r0), c + Offset(cos(a) * r1, sin(a) * r1),
                    if (long) px * 1.6f else px,
                )
            }
            // bowl
            drawCircle(
                Brush.radialGradient(listOf(Batuu.StoneDeep, Color(0xFF1A1613)), c, r * 1.05f),
                r * 1.06f, c,
            )
            drawCircle(Color.Black.copy(alpha = 0.55f), r * 1.06f, c, style = Stroke(px * 2))
            // engraved travel grooves
            val groove = Batuu.Edge.copy(alpha = 0.7f)
            if (axes != StickAxes.Y_ONLY) drawLine(groove, c - Offset(r, 0f), c + Offset(r, 0f), px * 1.5f)
            if (axes != StickAxes.X_ONLY) drawLine(groove, c - Offset(0f, r), c + Offset(0f, r), px * 1.5f)
            // cap geometry, shared with the deadzone ring
            val kr = r * 0.34f
            // deadzone: the cap's edge has to cross this ring before the motors engage
            if (deadzone > 0.005f) {
                drawCircle(
                    Batuu.Verdigris.copy(alpha = 0.7f), kr + r * deadzone, c,
                    style = Stroke(px * 1.4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * px, 3 * px))),
                )
            }
            // cap
            val k = c + Offset(knob.x * r, knob.y * r)
            drawCircle(Color.Black.copy(alpha = 0.5f), kr, k + Offset(px * 1.5f, px * 3))
            drawCircle(
                Brush.radialGradient(listOf(Batuu.Ochre, Batuu.OchreDeep), k - Offset(kr * 0.35f, kr * 0.35f), kr * 1.4f),
                kr, k,
            )
            drawCircle(Batuu.Soot.copy(alpha = 0.6f), kr, k, style = Stroke(px * 1.5f))
            drawCircle(Batuu.Soot.copy(alpha = 0.35f), kr * 0.55f, k, style = Stroke(px))
            drawArc(
                Batuu.Canvas.copy(alpha = 0.35f), 200f, 70f, false,
                topLeft = k - Offset(kr * 0.78f, kr * 0.78f),
                size = androidx.compose.ui.geometry.Size(kr * 1.56f, kr * 1.56f),
                style = Stroke(px * 1.5f),
            )
        }
    }
}

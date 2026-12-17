package io.droidremote.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.core.graphics.withSave
import com.caverock.androidsvg.RenderOptions
import io.droidremote.art.ArtPiece
import io.droidremote.art.Assembly
import io.droidremote.art.Framed
import io.droidremote.art.PartArt
import io.droidremote.art.Placed
import io.droidremote.protocol.RUnitLed
import io.droidremote.roster.Accessory
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.Slot

/** Parts of the drawing that answer a tap. */
enum class DroidZone(val label: String) {
    DOME_LEFT("turn dome left"),
    DOME_RIGHT("turn dome right"),
    BODY("play a sound"),
    ACC_LEFT("left accessory light"),
    ACC_RIGHT("right accessory light");

    /*
     * Dome lights aren't on the drawing: which dome shows which light, and where, isn't known yet.
     * They're switched from the keys on the Droid screen instead.
     */
    val ledMask: Int? get() = when (this) {
        ACC_LEFT -> RUnitLed.ACCESSORY_LEFT
        ACC_RIGHT -> RUnitLed.ACCESSORY_RIGHT
        else -> null
    }
}

// Everything is drawn on a 100 x 110 grid and scaled to fit.
private const val GW = Framed.GW
private const val GH = Framed.GH

private val Flame = Color(0xFF5FD3CF)
private val Muzzle = Color(0xFFE8553F)


/** The part drawings: Sam's bundled set, with any the owner loaded on top. */
val LocalPartArt = staticCompositionLocalOf<PartArt?> { null }

/** The droid put together from its part drawings and fitted to the grid; null when a part has no drawing. */
fun framed(b: DroidBuild, art: PartArt?): Framed<ArtPiece>? {
    if (art == null) return null
    val scene = Assembly.build(b, { key, id -> art.get(key, id) }, { it.marks }) ?: return null
    return Framed.of(scene)
}

/** Which zone a point on the 100 x 110 grid lands in, given what's fitted. */
fun hitZone(b: DroidBuild, f: Framed<*>?, p: Offset): DroidZone? {
    if (f == null) return null
    f.accLeft?.let { if (it.inflate(2f).contains(p)) return DroidZone.ACC_LEFT }
    f.accRight?.let { if (it.inflate(2f).contains(p)) return DroidZone.ACC_RIGHT }
    val dome = f.dome
    if (dome.contains(p)) return if (p.x < dome.center.x) DroidZone.DOME_LEFT else DroidZone.DOME_RIGHT
    if (f.body.contains(p)) return DroidZone.BODY
    return null
}

/** Zones this build actually offers, in reading order, for TalkBack actions. */
fun zonesFor(b: DroidBuild): List<DroidZone> = buildList {
    add(DroidZone.DOME_LEFT); add(DroidZone.DOME_RIGHT); add(DroidZone.BODY)
    if (b.line.astromech && (Accessory.BLASTERS in b.accessories || Accessory.JETS in b.accessories)) {
        add(DroidZone.ACC_LEFT); add(DroidZone.ACC_RIGHT)
    }
}

/**
 * A front view of the droid drawn from its build sheet. [lit] is the LED bitmask that's switched on.
 * With [onTap] set, the dome's sides, the body and fitted accessories answer taps.
 */
@Composable
fun DroidFigure(
    build: DroidBuild,
    modifier: Modifier = Modifier,
    lit: Int = 0,
    description: String = "Drawing of the droid",
    onTap: ((DroidZone) -> Unit)? = null,
    /**
     * A finger dragged across the drawing: -1..1 for how far left or right of where it went down, and 0
     * when it lifts. With this set the dome turns by swiping, so tapping it does nothing; its two tap zones
     * stay as actions for a screen reader, which can't swipe.
     */
    onDomeDrag: ((Float) -> Unit)? = null,
) {
    val tap by rememberUpdatedState(onTap)
    val drag by rememberUpdatedState(onDomeDrag)
    val art = LocalPartArt.current
    val frame = remember(build, art) { framed(build, art) }
    val current by rememberUpdatedState(build to frame)
    var m = modifier.aspectRatio(GW / GH).semantics {
        contentDescription = description
        if (onTap != null) customActions = zonesFor(build).map { z ->
            CustomAccessibilityAction(z.label.replaceFirstChar { it.uppercase() }) { tap?.invoke(z); true }
        }
    }
    if (onTap != null) m = m.pointerInput(Unit) {
        detectTapGestures { p ->
            val s = minOf(size.width / GW, size.height / GH)
            val o = Offset((size.width - GW * s) / 2f, (size.height - GH * s) / 2f)
            val zone = hitZone(current.first, current.second, (p - o) / s)
            val dome = zone == DroidZone.DOME_LEFT || zone == DroidZone.DOME_RIGHT
            if (zone != null && !(dome && drag != null)) tap?.invoke(zone)
        }
    }
    if (onDomeDrag != null) m = m.pointerInput(Unit) {
        var travelled = 0f
        detectHorizontalDragGestures(
            onDragStart = { travelled = 0f },
            onDragEnd = { drag?.invoke(0f) },
            onDragCancel = { drag?.invoke(0f) },
        ) { change, dx ->
            change.consume()
            travelled += dx
            // a third of the drawing's width is the dome's full speed
            drag?.invoke((travelled / (size.width / 3f)).coerceIn(-1f, 1f))
        }
    }
    Canvas(m) {
        val s = minOf(size.width / GW, size.height / GH)
        withTransform({
            translate((size.width - GW * s) / 2f, (size.height - GH * s) / 2f)
            scale(s, s, Offset.Zero)
        }) {
            frame?.let { droid(it, lit) }
        }
    }
}

/** One slot of [build] on its own, framed tight, for the part picker. */
@Composable
fun PartThumb(build: DroidBuild, slot: Slot, modifier: Modifier = Modifier) {
    val art = LocalPartArt.current
    val scene = remember(build, art) { art?.let { a -> Assembly.build(build, { key, id -> a.get(key, id) }, { it.marks }) } }
    Canvas(modifier) {
        if (scene == null) return@Canvas
        // the slot's own drawings; a leg set shows its left leg and center piece
        val pieces = scene.pieces.filter { it.slot == slot && !it.mirror }
        if (pieces.isEmpty()) return@Canvas
        val region = pieces.map { it.rect(it.item.marks) }.reduce { a, r -> Rect(minOf(a.left, r.left), minOf(a.top, r.top), maxOf(a.right, r.right), maxOf(a.bottom, r.bottom)) }
        val k = minOf(size.width / region.width, size.height / region.height)
        val f = Framed(scene, k, (size.width - region.width * k) / 2f - region.left * k, (size.height - region.height * k) / 2f - region.top * k)
        clipRect { pieces.forEach { renderPiece(it, f) } }
    }
}

// ---------------------------------------------------------------- drawing

private fun DrawScope.droid(f: Framed<ArtPiece>, lit: Int) {
    // a shadow under the feet, or under a BB unit's sphere
    val feet = f.scene.pieces.filter { it.slot == Slot.LEGS }.ifEmpty { f.scene.pieces.filter { it.slot == Slot.BODY } }
        .map { f.grid(it.rect(it.item.marks)) }
    if (feet.isNotEmpty()) {
        val l = feet.minOf { it.left }; val r = feet.maxOf { it.right }
        drawOval(Color.Black.copy(alpha = 0.35f), Offset(l - 2f, f.ground - 2.5f), Size(r - l + 4f, 5f))
    }
    f.scene.pieces.forEach { renderPiece(it, f) }
    f.scene.glows.forEach { g ->
        if (lit and g.led == 0) return@forEach
        val c = Offset(f.x(g.center.x), f.y(g.center.y))
        val r = g.radius * f.k
        drawCircle(Brush.radialGradient(listOf((if (g.jet) Flame else Muzzle).copy(alpha = 0.7f), Color.Transparent), c, r), r, c)
    }
}

/** Draws one placed drawing, recoloured, where the frame puts it. */
private fun DrawScope.renderPiece(p: Placed<ArtPiece>, f: Framed<*>) {
    val vb = p.item.marks.viewBox.translate(p.dx, p.dy)
    val vp = f.grid(vb)
    drawIntoCanvas { c ->
        c.nativeCanvas.withSave {
            if (p.mirror) scale(-1f, 1f, f.x(0f), 0f)
            if (p.turn != 0f) rotate(p.turn, f.x(p.pivot.x), f.y(p.pivot.y))
            p.item.svg.renderToCanvas(this, RenderOptions.create().css(p.css).viewPort(vp.left, vp.top, vp.width, vp.height))
        }
    }
}

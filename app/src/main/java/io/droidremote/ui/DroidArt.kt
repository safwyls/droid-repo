package io.droidremote.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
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
import io.droidremote.art.Scene
import io.droidremote.protocol.RUnitLed
import io.droidremote.roster.Accessory
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.PartColors
import io.droidremote.roster.Slot
import io.droidremote.roster.Swatch

/** Parts of the drawing that answer a tap. */
enum class DroidZone(val label: String) {
    DOME_LEFT("turn dome left"),
    DOME_RIGHT("turn dome right"),
    BODY("play a sound"),
    ACC_LEFT("left accessory light"),
    ACC_RIGHT("right accessory light");

    /*
     * Dome lights aren't on the drawing: which dome shows which light, and where, isn't known yet.
     * They're switched from the keys on the Lights tab instead.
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

private val Outline = Color(0xFF15110E)
private val Flame = Color(0xFF5FD3CF)
private val Muzzle = Color(0xFFE8553F)

private fun sw(id: String): Swatch = PartColors[id]
private fun color(id: String) = Color(sw(id).argb.toInt())
private fun darker(c: Color, t: Float) = lerpColor(c, Color.Black, t)
private fun lighter(c: Color, t: Float) = lerpColor(c, Color.White, t)

/** The part drawings: Sam's bundled set, with any the owner loaded on top. */
val LocalPartArt = staticCompositionLocalOf<PartArt?> { null }

/** An astromech put together from its part drawings and fitted to the grid; null for a BB unit or missing art. */
fun framed(b: DroidBuild, art: PartArt?): Framed<ArtPiece>? {
    if (art == null) return null
    val scene = Assembly.build(b, { key, id -> art.get(key, id) }, { it.marks }) ?: return null
    return Framed.of(scene, Accessory.DRUMS in b.accessories)
}

/** Which zone a point on the 100 x 110 grid lands in, given what's fitted. */
fun hitZone(b: DroidBuild, f: Framed<*>?, p: Offset): DroidZone? {
    if (b.line.astromech) {
        if (f == null) return null
        f.accLeft?.let { if (it.inflate(2f).contains(p)) return DroidZone.ACC_LEFT }
        f.accRight?.let { if (it.inflate(2f).contains(p)) return DroidZone.ACC_RIGHT }
        val dome = f.dome
        if (dome.contains(p)) return if (p.x < dome.center.x) DroidZone.DOME_LEFT else DroidZone.DOME_RIGHT
        if (f.body.contains(p)) return DroidZone.BODY
    } else {
        if (p.y in 18f..44f && p.x in 32f..68f) return if (p.x < 50f) DroidZone.DOME_LEFT else DroidZone.DOME_RIGHT
        if ((p - Offset(50f, 72f)).getDistance() < 31f) return DroidZone.BODY
    }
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
) {
    val tap by rememberUpdatedState(onTap)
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
            hitZone(current.first, current.second, (p - o) / s)?.let { tap?.invoke(it) }
        }
    }
    Canvas(m) {
        val s = minOf(size.width / GW, size.height / GH)
        withTransform({
            translate((size.width - GW * s) / 2f, (size.height - GH * s) / 2f)
            scale(s, s, Offset.Zero)
        }) {
            if (build.line.astromech) {
                frame?.let { astromech(it, lit) }
            } else {
                drawOval(Color.Black.copy(alpha = 0.35f), Offset(12f, 101f), Size(76f, 6f))
                bbUnit(build)
            }
        }
    }
}

/** One slot of [build] on its own, framed tight, for the part picker. */
@Composable
fun PartThumb(build: DroidBuild, slot: Slot, modifier: Modifier = Modifier) {
    val art = LocalPartArt.current
    val scene = remember(build, art) { art?.let { a -> Assembly.build(build, { key, id -> a.get(key, id) }, { it.marks }) } }
    Canvas(modifier) {
        if (scene == null) {
            if (!build.line.astromech) withTransform({ val z = minOf(size.width / GW, size.height / GH); scale(z, z, Offset.Zero) }) { bbUnit(build) }
            return@Canvas
        }
        // the slot's own drawings; a leg set shows its left leg and center piece
        val pieces = scene.pieces.filter { it.slot == slot && !it.mirror }
        if (pieces.isEmpty()) return@Canvas
        val region = pieces.map { it.rect(it.item.marks) }.reduce { a, r -> Rect(minOf(a.left, r.left), minOf(a.top, r.top), maxOf(a.right, r.right), maxOf(a.bottom, r.bottom)) }
        val k = minOf(size.width / region.width, size.height / region.height)
        val f = Framed(scene, k, (size.width - region.width * k) / 2f - region.left * k, (size.height - region.height * k) / 2f - region.top * k, null)
        clipRect { pieces.forEach { renderPiece(it, f) } }
    }
}

// ---------------------------------------------------------------- astromech (R, C, A-LT)

private fun DrawScope.astromech(f: Framed<ArtPiece>, lit: Int) {
    // a shadow under the feet
    val feet = f.scene.pieces.filter { it.slot == Slot.LEGS }.map { f.grid(it.rect(it.item.marks)) }
    if (feet.isNotEmpty()) {
        val l = feet.minOf { it.left }; val r = feet.maxOf { it.right }
        drawOval(Color.Black.copy(alpha = 0.35f), Offset(l - 2f, f.ground - 2.5f), Size(r - l + 4f, 5f))
    }
    f.drums?.let { drums(it) }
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
            p.item.svg.renderToCanvas(this, RenderOptions.create().css(p.css).viewPort(vp.left, vp.top, vp.width, vp.height))
        }
    }
}

/** The drum kit nobody's drawn yet: a red drum standing in [r]. */
private fun DrawScope.drums(r: Rect) {
    // drawn in its own box (x 1.5 to 12.5, y 87.2 to 102), scaled to stand on the ground
    val s = r.height / 14.8f
    withTransform({ translate(r.left - 1.5f * s, r.bottom - 102f * s); scale(s, s, Offset.Zero) }) { drumKit() }
}

private fun DrawScope.drumKit() {
    part(rrect(1.5f, 89f, 12.5f, 102f, 1.2f), "red", 89f, 102f)
    drawOval(Color(0xFFEDE6D8), Offset(1.5f, 87.2f), Size(11f, 3.6f))
    drawOval(Outline.copy(alpha = 0.7f), Offset(1.5f, 87.2f), Size(11f, 3.6f), style = Stroke(0.7f))
    drawLine(Color(0xFFD7CFC0), Offset(2f, 95.5f), Offset(12f, 95.5f), 0.8f)
}

/** Moulded plastic: lit from the top left, outlined in soot. Clear parts show through, metallic ones get a sheen. */
private fun DrawScope.part(path: Path, id: String, top: Float, bottom: Float, outline: Boolean = true) {
    val w = sw(id)
    val base = Color(w.argb.toInt())
    val a = if (w.clear) 0.26f else 1f
    val brush = if (w.metallic) {
        Brush.verticalGradient(
            0f to lighter(base, 0.45f).copy(alpha = a), 0.35f to base.copy(alpha = a),
            0.55f to darker(base, 0.25f).copy(alpha = a), 1f to lighter(base, 0.1f).copy(alpha = a),
            startY = top, endY = bottom,
        )
    } else {
        Brush.verticalGradient(
            0f to lighter(base, 0.16f).copy(alpha = a), 0.5f to base.copy(alpha = a), 1f to darker(base, 0.28f).copy(alpha = a),
            startY = top, endY = bottom,
        )
    }
    drawPath(path, brush)
    if (outline) drawPath(path, Outline.copy(alpha = 0.85f), style = Stroke(1.1f))
}

private fun DrawScope.flat(path: Path, c: Color, outline: Boolean = true) {
    drawPath(path, c)
    if (outline) drawPath(path, Outline.copy(alpha = 0.8f), style = Stroke(0.9f))
}

private fun rrect(l: Float, t: Float, r: Float, b: Float, rad: Float) = Path().apply {
    addRoundRect(androidx.compose.ui.geometry.RoundRect(l, t, r, b, androidx.compose.ui.geometry.CornerRadius(rad)))
}

private fun DrawScope.eye(c: Offset, r: Float) {
    drawCircle(Outline, r * 1.25f, c)
    drawCircle(Brush.radialGradient(listOf(Color(0xFF3B4A57), Color(0xFF0B0D10)), c - Offset(r * .3f, r * .3f), r * 1.2f), r, c)
    drawCircle(Color.White.copy(alpha = 0.55f), r * 0.25f, c - Offset(r * 0.38f, r * 0.4f))
}

// ---------------------------------------------------------------- BB

private fun DrawScope.bbUnit(b: DroidBuild) {
    val bodyC = Offset(50f, 72f)
    val bodyR = 30f
    val body = Path().apply { addOval(Rect(bodyC, bodyR)) }
    val main = sw(b.body.main)
    val trim = color(b.body.trim)
    if (main.clear) {
        // a clear shell: the backdrop, then the drive, its wheels and weights inside
        drawCircle(Batuu.Stone.copy(alpha = 0.6f), bodyR, bodyC)
        drawCircle(Color(0xFF6E6A63), 4f, bodyC + Offset(0f, -18f))
        drawLine(Color(0xFF6E6A63), bodyC + Offset(0f, -16f), bodyC + Offset(0f, 8f), 2.2f)
        drawRect(Color(0xFF3D3934), Offset(33f, 76f), Size(34f, 9f))
        drawRect(Color(0xFF55504A), Offset(36f, 77.5f), Size(10f, 6f))
        drawRect(Color(0xFF55504A), Offset(54f, 77.5f), Size(10f, 6f))
        listOf(31f, 69f).forEach { x -> drawCircle(Color(0xFF1F1C19), 5.5f, Offset(x, 87f)) }
        drawRect(Color(0xFF8A7A5A), Offset(42f, 87f), Size(16f, 7f))
    }
    val mc = Color(main.argb.toInt())
    drawPath(body, Brush.radialGradient(
        if (main.clear) listOf(Color.White.copy(alpha = 0.32f), mc.copy(alpha = 0.12f), mc.copy(alpha = 0.3f))
        else listOf(lighter(mc, 0.35f), mc, darker(mc, 0.35f)),
        bodyC - Offset(10f, 12f), bodyR * 1.5f,
    ))
    if (main.clear) {
        drawArc(Color.White.copy(alpha = 0.55f), 200f, 50f, false, bodyC - Offset(bodyR - 3f, bodyR - 3f), Size((bodyR - 3f) * 2, (bodyR - 3f) * 2), style = Stroke(1.6f, cap = StrokeCap.Round))
    }
    clipPath(body) {
        fun panel(c: Offset, r: Float) {
            drawCircle(trim, r, c, style = Stroke(3f))
            drawCircle(darker(trim, 0.15f), r * 0.42f, c)
            drawCircle(color(b.body.main).copy(alpha = 0.35f), r * 0.62f, c, style = Stroke(1f))
        }
        panel(Offset(50f, 74f), 13f)
        panel(Offset(22f, 58f), 11f)
        panel(Offset(80f, 92f), 10f)
        drawLine(trim, Offset(66f, 46f), Offset(74f, 54f), 2f)
        drawLine(trim, Offset(28f, 88f), Offset(36f, 96f), 2f)
    }
    drawPath(body, Outline.copy(alpha = 0.85f), style = Stroke(1.1f))

    // head
    val headTrim = color(b.dome.trim)
    val head = Path().apply { moveTo(33f, 42f); arcTo(Rect(33f, 24f, 67f, 60f), 180f, 180f, false); close() }
    drawLine(Color(0xFF8C8D8A), Offset(44f, 26f), Offset(43f, 17f), 0.9f)
    drawLine(Color(0xFF8C8D8A), Offset(47.5f, 25f), Offset(47.5f, 20f), 0.9f)
    part(head, b.dome.main, 24f, 42f)
    clipPath(head) {
        drawRect(headTrim, Offset(32f, 31.5f), Size(36f, 2.4f))
        drawRect(headTrim, Offset(32f, 39f), Size(36f, 3f))
    }
    drawPath(head, Outline.copy(alpha = 0.85f), style = Stroke(1.1f))
    part(rrect(35f, 41.5f, 65f, 44.5f, 1f), "silver", 41.5f, 44.5f)
    eye(Offset(50f, 35.5f), 3.6f)
    drawCircle(Outline, 2.2f, Offset(59.5f, 37f))
    drawCircle(Color(0xFF2A2724), 1.6f, Offset(59.5f, 37f))
}

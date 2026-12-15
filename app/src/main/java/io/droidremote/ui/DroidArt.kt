package io.droidremote.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.core.graphics.withSave
import com.caverock.androidsvg.RenderOptions
import io.droidremote.art.ArtKey
import io.droidremote.art.ArtLayout
import io.droidremote.art.ArtPaint
import io.droidremote.art.ArtPiece
import io.droidremote.art.PartArt
import io.droidremote.art.Place
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import io.droidremote.protocol.RUnitLed
import io.droidremote.roster.Accessory
import io.droidremote.roster.BodyStyle
import io.droidremote.roster.CenterStyle
import io.droidremote.roster.Slot
import io.droidremote.roster.DomeStyle
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.LegStyle
import io.droidremote.roster.PartColors
import io.droidremote.roster.Swatch

/** Parts of the drawing that answer a tap. */
enum class DroidZone(val label: String) {
    LED_LEFT("left dome light"),
    LED_MID("middle dome light"),
    LED_RIGHT("right dome light"),
    DOME_LEFT("turn dome left"),
    DOME_RIGHT("turn dome right"),
    BODY("play a sound"),
    ACC_LEFT("left accessory light"),
    ACC_RIGHT("right accessory light");

    val ledMask: Int? get() = when (this) {
        LED_LEFT -> RUnitLed.HEAD_LEFT
        LED_MID -> RUnitLed.HEAD_MIDDLE
        LED_RIGHT -> RUnitLed.HEAD_RIGHT
        ACC_LEFT -> RUnitLed.ACCESSORY_LEFT
        ACC_RIGHT -> RUnitLed.ACCESSORY_RIGHT
        else -> null
    }
}

// Everything is drawn on a 100 x 110 grid and scaled to fit.
private const val GW = 100f
private const val GH = 110f

private val Outline = Color(0xFF15110E)
private val JetMetal = Color(0xFF7D8289)
private val JetBlue = Color(0xFF2B3B5C)
private val Flame = Color(0xFF5FD3CF)
private val Muzzle = Color(0xFFE8553F)
private val DomeLamp = Color(0xFFE9B44C)

private fun sw(id: String): Swatch = PartColors[id]
private fun color(id: String) = Color(sw(id).argb.toInt())
private fun darker(c: Color, t: Float) = lerpColor(c, Color.Black, t)
private fun lighter(c: Color, t: Float) = lerpColor(c, Color.White, t)

private val BB_LAMP = Offset(59.5f, 37f)

private fun accRect(b: DroidBuild, left: Boolean): Rect? {
    val r = when {
        Accessory.BLASTERS in b.accessories && Accessory.JETS in b.accessories -> Rect(6f, 34f, 19f, 92f)
        Accessory.BLASTERS in b.accessories -> Rect(9f, 32f, 20f, 60f)
        Accessory.JETS in b.accessories -> Rect(6f, 62f, 19f, 92f)
        else -> return null
    }
    return if (left) r else Rect(GW - r.right, r.top, GW - r.left, r.bottom)
}

private val DOME_LIGHTS = listOf(DroidZone.LED_LEFT, DroidZone.LED_MID, DroidZone.LED_RIGHT)

/** The dome lights a build has, in left-to-right order: an A-LT dome has no right light. */
fun domeLights(b: DroidBuild, art: PartArt? = null): List<DroidZone> =
    if (b.line.astromech) DOME_LIGHTS.filter { it in domeLeds(b, art) } else listOf(DroidZone.LED_MID)

/** Owner-supplied part art, provided once at the top of the app. Null draws everything built in. */
val LocalPartArt = staticCompositionLocalOf<PartArt?> { null }

/** Dome lights on the grid: from the owner's markers when their dome art is in use, else built in. */
fun domeLeds(b: DroidBuild, art: PartArt?): Map<DroidZone, Offset> {
    val piece = art?.forSlot(b, Slot.DOME)?.second ?: return ledPos(b.domeStyle)
    val vp = ArtLayout.viewport(piece.marks, ArtKey.dome(b.domeStyle).place)
    val ids = mapOf("led-left" to DroidZone.LED_LEFT, "led-mid" to DroidZone.LED_MID, "led-right" to DroidZone.LED_RIGHT)
    return piece.marks.leds.mapNotNull { (id, pt) -> ids[id]?.let { it to ArtLayout.toGrid(piece.marks, vp, pt) } }.toMap()
}

/** Which zone a point on the 100 x 110 grid lands in, given what's fitted. */
fun hitZone(b: DroidBuild, p: Offset, art: PartArt? = null): DroidZone? {
    if (b.line.astromech) {
        domeLeds(b, art).forEach { (z, c) -> if ((p - c).getDistance() < 5f) return z }
        if (Accessory.BLASTERS in b.accessories || Accessory.JETS in b.accessories) {
            if (accRect(b, true)!!.inflate(2f).contains(p)) return DroidZone.ACC_LEFT
            if (accRect(b, false)!!.inflate(2f).contains(p)) return DroidZone.ACC_RIGHT
        }
        if (p.y in 11f..40f && p.x in 28f..72f) return if (p.x < 50f) DroidZone.DOME_LEFT else DroidZone.DOME_RIGHT
        if (p.y in 40f..93f && p.x in 28f..72f) return DroidZone.BODY
    } else {
        if ((p - BB_LAMP).getDistance() < 5.5f) return DroidZone.LED_MID
        if (p.y in 18f..44f && p.x in 32f..68f) return if (p.x < 50f) DroidZone.DOME_LEFT else DroidZone.DOME_RIGHT
        if ((p - Offset(50f, 72f)).getDistance() < 31f) return DroidZone.BODY
    }
    return null
}

/** Zones this build actually offers, in reading order, for TalkBack actions. */
fun zonesFor(b: DroidBuild, art: PartArt? = null): List<DroidZone> = buildList {
    addAll(domeLights(b, art))
    add(DroidZone.DOME_LEFT); add(DroidZone.DOME_RIGHT); add(DroidZone.BODY)
    if (b.line.astromech && (Accessory.BLASTERS in b.accessories || Accessory.JETS in b.accessories)) {
        add(DroidZone.ACC_LEFT); add(DroidZone.ACC_RIGHT)
    }
}

/**
 * A front view of the droid drawn from its build sheet. [lit] is the LED bitmask that's switched on.
 * With [onTap] set, dome lights, the dome's sides, the body and fitted accessories answer taps.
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
    val current by rememberUpdatedState(build)
    val art = LocalPartArt.current
    val currentArt by rememberUpdatedState(art)
    var m = modifier.aspectRatio(GW / GH).semantics {
        contentDescription = description
        if (onTap != null) customActions = zonesFor(build, art).map { z ->
            CustomAccessibilityAction(z.label.replaceFirstChar { it.uppercase() }) { tap?.invoke(z); true }
        }
    }
    if (onTap != null) m = m.pointerInput(Unit) {
        detectTapGestures { p ->
            val s = minOf(size.width / GW, size.height / GH)
            val o = Offset((size.width - GW * s) / 2f, (size.height - GH * s) / 2f)
            hitZone(current, (p - o) / s, currentArt)?.let { tap?.invoke(it) }
        }
    }
    Canvas(m) {
        val s = minOf(size.width / GW, size.height / GH)
        withTransform({
            translate((size.width - GW * s) / 2f, (size.height - GH * s) / 2f)
            scale(s, s, Offset.Zero)
        }) {
            drawOval(Color.Black.copy(alpha = 0.35f), Offset(12f, 101f), Size(76f, 6f))
            if (build.line.astromech) astromech(build, lit, art) else bbUnit(build, lit)
        }
    }
}

/** One slot of [build] on its own, framed tight, for the part picker. */
@Composable
fun PartThumb(build: DroidBuild, slot: Slot, modifier: Modifier = Modifier) {
    val art = LocalPartArt.current
    val region = when (slot) {
        Slot.DOME -> Rect(25f, 9f, 75f, 42f)
        Slot.BODY -> Rect(26f, 37f, 74f, 95f)
        Slot.LEGS -> Rect(11f, 42f, 63f, 103f)
    }
    Canvas(modifier) {
        val s = minOf(size.width / region.width, size.height / region.height)
        withTransform({
            translate((size.width - region.width * s) / 2f - region.left * s, (size.height - region.height * s) / 2f - region.top * s)
            scale(s, s, Offset.Zero)
        }) {
            clipRect(region.left, region.top, region.right, region.bottom) {
                when (slot) {
                    Slot.DOME -> dome(build, 0, art)
                    Slot.BODY -> { skirt(build, art); body(build, art) }
                    Slot.LEGS -> { center(build, art); legs(build, leftOnly = true, art = art) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- helpers

private fun poly(vararg pts: Float): Path = Path().apply {
    moveTo(pts[0], pts[1])
    var i = 2
    while (i < pts.size) { lineTo(pts[i], pts[i + 1]); i += 2 }
    close()
}

private fun Path.mirrored(): Path {
    val p = Path()
    p.addPath(this)
    p.transform(androidx.compose.ui.graphics.Matrix().apply { translate(GW, 0f); scale(-1f, 1f) })
    return p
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

private fun DrawScope.lamp(c: Offset, on: Boolean, col: Color, r: Float = 2.6f) {
    if (on) drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.75f), col.copy(alpha = 0.25f), Color.Transparent), c, r * 4.5f), r * 4.5f, c)
    drawCircle(Brush.linearGradient(listOf(Color(0xFFE9E3D8), Color(0xFF5E5850), Color(0xFFC9C2B6)), c - Offset(r, r), c + Offset(r, r)), r * 1.35f, c)
    val lens = if (on) Brush.radialGradient(listOf(lighter(col, 0.8f), col, darker(col, 0.35f)), c - Offset(r * .3f, r * .3f), r * 1.4f)
    else Brush.radialGradient(listOf(darker(col, 0.62f), darker(col, 0.88f)), c - Offset(r * .3f, r * .3f), r * 1.4f)
    drawCircle(lens, r, c)
    drawCircle(Color.White.copy(alpha = if (on) 0.7f else 0.25f), r * 0.28f, c - Offset(r * 0.35f, r * 0.38f))
}

private fun DrawScope.eye(c: Offset, r: Float) {
    drawCircle(Outline, r * 1.25f, c)
    drawCircle(Brush.radialGradient(listOf(Color(0xFF3B4A57), Color(0xFF0B0D10)), c - Offset(r * .3f, r * .3f), r * 1.2f), r, c)
    drawCircle(Color.White.copy(alpha = 0.55f), r * 0.25f, c - Offset(r * 0.38f, r * 0.4f))
}

// ---------------------------------------------------------------- astromech (R, C, A-LT)

private fun DrawScope.astromech(b: DroidBuild, lit: Int, art: PartArt?) {
    if (Accessory.DRUMS in b.accessories) drums()
    if (Accessory.TOW_CABLE in b.accessories) towCable()
    skirt(b, art)
    center(b, art)
    body(b, art)
    legs(b, art = art)
    dome(b, lit, art)
    if (Accessory.ARMS in b.accessories) arms(b, art)
    accessories(b, lit)
}

/** Draws one owner-supplied SVG into its slot, recoloured; returns where it landed on the grid. */
private fun DrawScope.drawArt(piece: ArtPiece, place: Place, css: String, mirror: Boolean = false): Rect {
    val vp = ArtLayout.viewport(piece.marks, place)
    drawIntoCanvas { c ->
        c.nativeCanvas.withSave {
            if (mirror) scale(-1f, 1f, GW / 2f, 0f)
            piece.svg.renderToCanvas(this, RenderOptions.create().css(css).viewPort(vp.left, vp.top, vp.width, vp.height))
        }
    }
    return vp
}

private fun DrawScope.skirt(b: DroidBuild, art: PartArt?) {
    val ext = art?.get(ArtKey.EXTENDER)
    if (Accessory.EXTENDER in b.accessories && ext != null) {
        drawArt(ext, ArtKey.EXTENDER.place, ArtPaint.css("gray", "gray"))
    } else if (Accessory.EXTENDER in b.accessories) {
        part(poly(31f, 85f, 69f, 85f, 66.5f, 94f, 33.5f, 94f), "gray", 85f, 94f)
        for (i in 0 until 4) drawLine(darker(color("gray"), 0.35f), Offset(33f + i * 0.6f, 87f + i * 2f), Offset(67f - i * 0.6f, 87f + i * 2f), 0.6f)
    } else if (art?.forSlot(b, Slot.BODY) == null) {
        // an owner's body drawing brings its own skirt
        part(poly(32f, 85f, 68f, 85f, 64f, 92f, 36f, 92f), b.body.main, 85f, 92f)
        drawLine(darker(color(b.body.trim), 0.2f), Offset(38f, 88.5f), Offset(62f, 88.5f), 1.6f)
    }
}

/** Panel detail that reads on both light and dark plastic. */
private fun panelTone(main: Color) = if (main.luminance() > 0.45f) darker(main, 0.13f) else lighter(main, 0.22f)

private fun DrawScope.body(b: DroidBuild, art: PartArt?) {
    val trim = color(b.body.trim)
    val main = color(b.body.main)
    val custom = art?.forSlot(b, Slot.BODY)
    if (custom != null) {
        drawArt(custom.second, custom.first.place, ArtPaint.css(b.body.main, b.body.trim))
        if (b.bodyStyle == BodyStyle.R && Accessory.DETAIL in b.accessories) {
            val css = ArtPaint.cssFor(b, Accessory.DETAIL)
            art.get(ArtKey.PILL_UPPER)?.let { drawArt(it, ArtKey.PILL_UPPER.place, css) }
            art.get(ArtKey.PILL_LOWER)?.let { drawArt(it, ArtKey.PILL_LOWER.place, css) }
        }
    } else when (b.bodyStyle) {
        BodyStyle.R -> {
            val body = rrect(29f, 39f, 71f, 87f, 3f)
            part(body, b.body.main, 39f, 87f)
            clipPath(body) {
                // the two power-coupling pills across the top; the detail pieces recolour them
                val pill = if (Accessory.DETAIL in b.accessories) b.accent(Accessory.DETAIL) else "silver"
                pill(37f, 41.2f, 63f, 44.6f, pill)
                pill(39.5f, 46f, 60.5f, 49.2f, pill)
                flat(rrect(34f, 52f, 46f, 66f, 1.2f), trim)
                flat(rrect(36f, 54.5f, 44f, 57f, 0.6f), darker(trim, 0.35f), outline = false)
                flat(rrect(36f, 60f, 44f, 62.5f, 0.6f), darker(trim, 0.35f), outline = false)
                flat(rrect(54f, 52f, 66f, 61f, 1.2f), trim)
                for (i in 0 until 5) drawLine(darker(trim, 0.3f), Offset(48.2f + i * 0.9f, 53f), Offset(48.2f + i * 0.9f, 78f), 0.5f)
                flat(rrect(55f, 64f, 65f, 78f, 1.2f), panelTone(main))
                drawLine(trim, Offset(57f, 67f), Offset(63f, 67f), 1.2f)
                drawLine(trim, Offset(57f, 70.5f), Offset(63f, 70.5f), 1.2f)
                flat(rrect(35f, 70f, 45f, 74f, 0.8f), Color(0xFF1C1915)) // chip slot
            }
        }
        BodyStyle.C -> {
            val body = rrect(30f, 39f, 70f, 87f, 2.5f)
            part(body, b.body.main, 39f, 87f)
            clipPath(body) {
                flat(rrect(33f, 43f, 67f, 58f, 1f), trim)
                for (i in 0 until 3) drawLine(darker(trim, 0.3f), Offset(35f, 46.5f + i * 3.5f), Offset(60f, 46.5f + i * 3.5f), 0.7f)
                drawCircle(Outline, 2.4f, Offset(63.5f, 50.5f)); drawCircle(Color(0xFF3B4A57), 1.7f, Offset(63.5f, 50.5f))
                flat(rrect(34f, 61f, 46f, 69f, 0.8f), panelTone(main))
                flat(rrect(55f, 61f, 66f, 82f, 0.8f), trim)
                for (i in 0 until 4) drawLine(darker(trim, 0.35f), Offset(57f, 65f + i * 4f), Offset(64f, 65f + i * 4f), 0.8f)
                drawRect(color("yellow"), Offset(35f, 76.5f), Size(4f, 4f))
                flat(rrect(35f, 71f, 45f, 75f, 0.8f), Color(0xFF1C1915))
            }
        }
        BodyStyle.ALT -> {
            val body = rrect(29f, 39f, 71f, 87f, 2f)
            part(body, b.body.main, 39f, 87f)
            val panel = panelTone(main)
            clipPath(body) {
                flat(rrect(31.5f, 41f, 43f, 44.5f, 0.4f), trim, outline = false)
                flat(rrect(57f, 41f, 68.5f, 44.5f, 0.4f), trim, outline = false)
                flat(rrect(45.5f, 41.5f, 54.5f, 43.5f, 0.4f), trim, outline = false)
                flat(rrect(33f, 49f, 53f, 56f, 0.6f), panel)
                flat(rrect(33f, 59f, 53f, 65f, 0.6f), panel)
                for (i in 0 until 4) drawLine(darker(panel, 0.25f), Offset(35f + i * 5f, 50.5f), Offset(35f + i * 5f, 54.5f), 0.5f)
                flat(rrect(56f, 48f, 67f, 68f, 0.8f), darker(panel, 0.18f))
                for (r in 0 until 3) for (c in 0 until 2) drawRect(lighter(panel, 0.3f), Offset(58f + c * 4.5f, 51f + r * 4.5f), Size(3f, 2.5f))
                for (i in 0 until 12) drawLine(darker(main, 0.25f), Offset(31.5f + i * 3.3f, 76f), Offset(31.5f + i * 3.3f, 87f), 0.7f)
                flat(rrect(35f, 69f, 45f, 73f, 0.8f), Color(0xFF1C1915))
            }
        }
    }
    val stripArt = art?.get(ArtKey.STRIP_LONG)
    if (Accessory.STRIPS in b.accessories && stripArt != null) {
        val css = ArtPaint.cssFor(b, Accessory.STRIPS)
        drawArt(stripArt, ArtKey.STRIP_LONG.place, css)
        art.get(ArtKey.STRIP_SHORT)?.let { drawArt(it, ArtKey.STRIP_SHORT.place, css) }
    } else if (Accessory.STRIPS in b.accessories) {
        val c = b.accent(Accessory.STRIPS)
        part(rrect(33f, 66.5f, 51f, 68.8f, 0.4f), c, 66.5f, 68.8f, outline = false)
        part(rrect(46.5f, 70f, 53f, 72.3f, 0.4f), c, 70f, 72.3f, outline = false)
    }
    if (Accessory.PANELS in b.accessories) {
        listOf(Rect(33f, 79f, 38f, 84f), Rect(40f, 79f, 45f, 84f), Rect(55f, 80f, 60f, 84.5f), Rect(62f, 80f, 67f, 84.5f)).forEach { r ->
            part(rrect(r.left, r.top, r.right, r.bottom, 0.6f), b.accent(Accessory.PANELS), r.top, r.bottom)
        }
    }
}

private fun DrawScope.pill(l: Float, t: Float, r: Float, bm: Float, id: String) {
    val h = bm - t
    part(rrect(l, t, r, bm, h / 2f), id, t, bm)
    drawLine(Outline.copy(alpha = 0.55f), Offset((l + r) / 2f, t + 0.5f), Offset((l + r) / 2f, bm - 0.5f), 0.6f)
    drawLine(Outline.copy(alpha = 0.4f), Offset(l + h, t + 0.6f), Offset(l + h, bm - 0.6f), 0.5f)
    drawLine(Outline.copy(alpha = 0.4f), Offset(r - h, t + 0.6f), Offset(r - h, bm - 0.6f), 0.5f)
}

private fun DrawScope.center(b: DroidBuild, art: PartArt?) {
    val key = ArtKey.center(b.centerStyle)
    val piece = key?.let { art?.get(it) }
    if (key != null && piece != null) {
        drawArt(piece, key.place, ArtPaint.css(b.center.main, b.center.trim))
        return
    }
    when (b.centerStyle) {
        CenterStyle.LEG -> {
            part(poly(44f, 89f, 56f, 89f, 56f, 96f, 44f, 96f), b.center.main, 89f, 96f)
            part(poly(40f, 96f, 60f, 96f, 61.5f, 101.5f, 38.5f, 101.5f), b.center.main, 96f, 101.5f)
            drawLine(color(b.center.trim), Offset(41f, 98.6f), Offset(59f, 98.6f), 1.2f)
        }
        CenterStyle.WHEEL -> {
            part(poly(45.5f, 89f, 54.5f, 89f, 54.5f, 95f, 45.5f, 95f), b.center.main, 89f, 95f)
            val c = Offset(50f, 97.5f)
            drawCircle(Outline, 5f, c)
            drawCircle(Color(0xFF2A2724), 4.3f, c)
            drawCircle(color(b.center.trim).let { if (it.luminance() < 0.1f) Color(0xFF8C8D8A) else it }, 1.8f, c)
        }
        CenterStyle.NONE -> Unit
    }
}

private fun DrawScope.legs(b: DroidBuild, leftOnly: Boolean = false, art: PartArt? = null) {
    art?.forSlot(b, Slot.LEGS)?.let { (key, piece) ->
        val css = ArtPaint.css(b.legs.main, b.legs.trim)
        drawArt(piece, key.place, css)
        if (!leftOnly) drawArt(piece, key.place, css, mirror = true)
        return
    }
    val main = b.legs.main
    val trim = color(b.legs.trim)
    fun side(mirror: Boolean) {
        fun P(p: Path) = if (mirror) p.mirrored() else p
        fun X(x: Float) = if (mirror) GW - x else x
        when (b.legStyle) {
            LegStyle.R -> {
                part(P(poly(19f, 48f, 31f, 48f, 31f, 84f, 28.5f, 92f, 21.5f, 92f, 19f, 84f)), main, 48f, 92f)
                flat(P(rrect(22f, 57f, 28f, 80f, 1f)), trim)
                drawLine(darker(trim, 0.35f), Offset(X(25f), 60f), Offset(X(25f), 77f), 0.8f)
                part(P(poly(16f, 91.5f, 34f, 91.5f, 36f, 101.5f, 14f, 101.5f)), main, 91.5f, 101.5f)
                drawLine(trim, Offset(X(17f), 98.5f), Offset(X(33f), 98.5f), 1.3f)
            }
            LegStyle.C -> {
                part(P(poly(19.5f, 49f, 31f, 49f, 31.5f, 82f, 19f, 82f)), main, 49f, 82f)
                flat(P(rrect(22.5f, 58f, 28f, 76f, 1f)), panelTone(color(main)))
                part(P(rrect(15f, 81.5f, 35f, 97f, 2f)), main, 81.5f, 97f)
                flat(P(rrect(17.5f, 86f, 32.5f, 89f, 0.6f)), panelTone(color(main)))
                listOf(19.5f, 30.5f).forEach { x ->
                    val c = Offset(X(x), 99f)
                    drawCircle(Outline, 2.9f, c); drawCircle(Color(0xFF2A2724), 2.3f, c); drawCircle(Color(0xFF8C8D8A), 0.9f, c)
                }
            }
            LegStyle.ALT -> {
                part(P(rrect(19f, 47f, 31f, 74f, 1.5f)), main, 47f, 74f)
                flat(P(rrect(23.5f, 52f, 26.5f, 71f, 0.6f)), trim, outline = false)
                part(P(rrect(20.5f, 73f, 29.5f, 92.5f, 1f)), main, 73f, 92.5f)
                for (i in 0 until 4) drawLine(panelTone(color(main)), Offset(X(22f), 77f + i * 4f), Offset(X(28f), 78.5f + i * 4f), 0.6f)
                // tread block
                val tread = P(rrect(15.5f, 91.5f, 34.5f, 101.5f, 2.5f))
                drawPath(tread, Color(0xFF2B2926))
                drawPath(tread, Outline, style = Stroke(1f))
                for (i in 0 until 6) drawLine(Color(0xFF55514B), Offset(X(17.5f + i * 3f), 92.5f), Offset(X(17.5f + i * 3f), 100.5f), 0.9f)
            }
        }
        // shoulder hub sits over the body edge; C legs have it in their trim colour
        val hub = Offset(X(25f), 50f)
        val hubCol = if (b.legStyle == LegStyle.C) trim else color(main)
        drawCircle(Outline, 6.6f, hub)
        drawCircle(Brush.radialGradient(listOf(lighter(hubCol, 0.2f), darker(hubCol, 0.25f)), hub - Offset(2f, 2f), 7f), 6f, hub)
        drawCircle(if (b.legStyle == LegStyle.C) darker(trim, 0.25f) else trim, 3.2f, hub)
        drawCircle(Outline.copy(alpha = 0.6f), 1.1f, hub)
    }
    side(false)
    if (!leftOnly) side(true)
}

private fun domeShape(s: DomeStyle): Path = when (s) {
    DomeStyle.R2, DomeStyle.R3 -> Path().apply { moveTo(29f, 40f); arcTo(Rect(29f, 19f, 71f, 61f), 180f, 180f, false); close() }
    DomeStyle.ALT -> Path().apply { moveTo(30f, 36f); arcTo(Rect(30f, 16f, 70f, 56f), 180f, 180f, false); close() }
    DomeStyle.R4 -> Path().apply {
        moveTo(30f, 40f); lineTo(36.5f, 16f); quadraticTo(37.3f, 13f, 40.5f, 13f)
        lineTo(59.5f, 13f); quadraticTo(62.7f, 13f, 63.5f, 16f); lineTo(70f, 40f); close()
    }
    DomeStyle.R5 -> poly(30f, 40f, 34f, 20f, 66f, 20f, 70f, 40f)
    DomeStyle.R6 -> poly(29f, 40f, 33.5f, 21f, 66.5f, 21f, 71f, 40f)
    DomeStyle.R0 -> poly(29f, 40f, 32.5f, 25f, 67.5f, 25f, 71f, 40f)
    DomeStyle.C_FLAT -> Path().apply {
        moveTo(30f, 40f); lineTo(31.5f, 25f)
        quadraticTo(32.5f, 20f, 37.5f, 20f); lineTo(62.5f, 20f)
        quadraticTo(67.5f, 20f, 68.5f, 25f); lineTo(70f, 40f); close()
    }
    DomeStyle.C_ROUND -> Path().apply { moveTo(29f, 40f); cubicTo(29f, 24f, 36f, 21f, 50f, 21f); cubicTo(64f, 21f, 71f, 24f, 71f, 40f); close() }
}

private fun domeTop(s: DomeStyle) = when (s) {
    DomeStyle.R4 -> 13f; DomeStyle.ALT -> 16f; DomeStyle.R2, DomeStyle.R3 -> 19f
    DomeStyle.R5, DomeStyle.C_FLAT -> 20f; DomeStyle.R6, DomeStyle.C_ROUND -> 21f; DomeStyle.R0 -> 25f
}

/** Where each dome carries its three lights. */
internal fun ledPos(s: DomeStyle): Map<DroidZone, Offset> {
    fun row(y: Float, vararg x: Float) = mapOf(DroidZone.LED_LEFT to Offset(x[0], y), DroidZone.LED_MID to Offset(x[1], y), DroidZone.LED_RIGHT to Offset(x[2], y))
    return when (s) {
        DomeStyle.R5 -> row(27.5f, 41f, 50f, 59f)
        DomeStyle.C_FLAT -> row(30f, 37f, 45f, 53f)
        DomeStyle.C_ROUND -> row(31.5f, 36f, 44f, 52f)
        DomeStyle.R0 -> row(36.5f, 39f, 50f, 61f)
        DomeStyle.ALT -> row(33.2f, 38f, 46f, 62f) - DroidZone.LED_RIGHT // the A-LT dome has only two
        else -> row(34.5f, 39f, 50f, 61f)
    }
}

private fun DrawScope.dome(b: DroidBuild, lit: Int, art: PartArt? = null) {
    art?.forSlot(b, Slot.DOME)?.let { (key, piece) ->
        drawArt(piece, key.place, ArtPaint.css(b.dome.main, b.dome.trim))
        domeLeds(b, art).forEach { (z, c) -> lamp(c, lit and (z.ledMask ?: 0) != 0, DomeLamp) }
        return
    }
    val trim = color(b.dome.trim)
    val s = b.domeStyle
    val shape = domeShape(s)
    val top = domeTop(s)
    val clear = sw(b.dome.main).clear

    if (s == DomeStyle.ALT) part(rrect(29f, 35.5f, 71f, 40.5f, 0.8f), "silver", 35.5f, 40.5f)
    if (s == DomeStyle.R4) part(Path().apply { addOval(Rect(Offset(41.5f, 13.5f), 2.4f)) }, b.dome.trim, 11f, 16f)
    if (clear) {
        // the works inside a clear dome
        drawPath(shape, Color(0xFF24211E))
        clipPath(shape) {
            drawRect(Color(0xFF3A3632), Offset(37f, top + 6f), Size(26f, 40f - top))
            drawRect(Color(0xFF4A453F), Offset(43f, top + 2f), Size(14f, 9f))
            drawLine(Color(0xFF5A544C), Offset(33f, 33f), Offset(67f, 33f), 1f)
        }
    }
    part(shape, b.dome.main, top, 40f)
    clipPath(shape) {
        when (s) {
            DomeStyle.R2 -> {
                drawRect(trim, Offset(28f, 37f), Size(44f, 3f))
                flat(rrect(31f, 27.5f, 37f, 31.5f, 0.6f), trim)
                flat(rrect(63f, 27.5f, 69f, 31.5f, 0.6f), trim)
                flat(rrect(46f, 19f, 54f, 21.5f, 0.6f), trim, outline = false)
            }
            DomeStyle.R3 -> {
                part(Path().apply { addRect(Rect(28f, 30f, 72f, 40f)) }, b.dome.trim, 30f, 40f, outline = false)
                drawLine(Outline.copy(alpha = 0.7f), Offset(28f, 30f), Offset(72f, 30f), 0.8f)
                flat(rrect(32f, 31.8f, 37f, 35f, 0.5f), darker(trim, 0.3f), outline = false)
                flat(rrect(63f, 31.8f, 68f, 35f, 0.5f), darker(trim, 0.3f), outline = false)
            }
            DomeStyle.R4 -> {
                drawPath(poly(39f, 13f, 44.5f, 13f, 38f, 40f, 32.5f, 40f), trim)
                drawPath(poly(55.5f, 13f, 61f, 13f, 67.5f, 40f, 62f, 40f), trim)
                drawRect(trim, Offset(28f, 37.5f), Size(44f, 2.5f))
                flat(rrect(45f, 22.5f, 55f, 31f, 0.8f), trim)
            }
            DomeStyle.R5 -> {
                drawRect(trim, Offset(28f, 20f), Size(44f, 5f))
                drawLine(Outline.copy(alpha = 0.6f), Offset(28f, 25f), Offset(72f, 25f), 0.7f)
                drawRect(color("gray"), Offset(28f, 36f), Size(44f, 4f))
                for (i in 0 until 7) drawRect(darker(color("gray"), 0.4f), Offset(32f + i * 5.4f, 36.8f), Size(3.2f, 2.4f))
                drawCircle(Outline.copy(alpha = 0.7f), 0.7f, Offset(51.5f, 32f))
                drawCircle(Outline.copy(alpha = 0.7f), 0.7f, Offset(51.5f, 34f))
            }
            DomeStyle.R6 -> {
                drawPath(poly(35.5f, 21f, 40.5f, 21f, 36f, 40f, 30.5f, 40f), trim)
                drawPath(poly(59.5f, 21f, 64.5f, 21f, 69.5f, 40f, 64f, 40f), trim)
                drawPath(poly(43f, 21f, 45f, 21f, 43.5f, 40f, 41.5f, 40f), trim)
                drawPath(poly(55f, 21f, 57f, 21f, 58.5f, 40f, 56.5f, 40f), trim)
                drawRect(trim, Offset(28f, 38f), Size(44f, 2f))
                flat(rrect(44.5f, 23.5f, 55.5f, 33f, 0.8f), trim)
            }
            DomeStyle.R0 -> {
                flat(rrect(44f, 26f, 56f, 33.5f, 0.6f), trim)
                flat(rrect(31f, 34.5f, 35.5f, 39f, 0.4f), trim, outline = false)
                flat(rrect(64.5f, 34.5f, 69f, 39f, 0.4f), trim, outline = false)
                flat(rrect(53f, 35f, 57.5f, 38f, 0.4f), trim, outline = false)
            }
            DomeStyle.C_FLAT -> {
                drawRect(trim, Offset(28f, 37f), Size(44f, 3f))
                drawRect(trim, Offset(28f, 23f), Size(44f, 1.6f))
                flat(rrect(58.5f, 25.5f, 67.5f, 35f, 0.6f), trim)
                drawCircle(Outline, 1.8f, Offset(63f, 30.2f)); drawCircle(Color(0xFF3B4A57), 1.2f, Offset(63f, 30.2f))
            }
            DomeStyle.C_ROUND -> {
                drawRect(trim, Offset(59f, 20f), Size(13f, 20f))
                drawLine(Outline.copy(alpha = 0.6f), Offset(59f, 20f), Offset(59f, 40f), 0.7f)
                drawRect(trim, Offset(28f, 37.5f), Size(44f, 2.5f))
                drawCircle(Outline, 2.6f, Offset(64.5f, 30.5f)); drawCircle(Color(0xFF3B4A57), 1.9f, Offset(64.5f, 30.5f))
                drawRect(darker(trim, 0.4f), Offset(61f, 35f), Size(8f, 1.2f))
            }
            DomeStyle.ALT -> {
                drawRect(trim, Offset(29f, 25f), Size(17f, 2.2f))
                drawRect(trim, Offset(29f, 29f), Size(14f, 2f))
                drawRect(trim, Offset(58f, 31f), Size(13f, 2f))
                flat(rrect(46f, 21.5f, 60f, 30.5f, 1.2f), color("gray"))
            }
        }
        if (!clear) drawLine(Color.White.copy(alpha = 0.22f), Offset(35f, top + 11f), Offset(42f, top + 4f), 1.6f, cap = StrokeCap.Round)
        else {
            drawLine(Color.White.copy(alpha = 0.7f), Offset(34f, top + 12f), Offset(41f, top + 4.5f), 1.5f, cap = StrokeCap.Round)
            drawLine(Color.White.copy(alpha = 0.35f), Offset(60f, top + 4f), Offset(64f, top + 7.5f), 1.1f, cap = StrokeCap.Round)
        }
    }
    drawPath(shape, Outline.copy(alpha = 0.85f), style = Stroke(1.1f))
    when (s) {
        DomeStyle.R2 -> eye(Offset(50f, 26.5f), 3.4f)
        DomeStyle.R3 -> eye(Offset(50f, 25.5f), 3.2f)
        DomeStyle.R4 -> eye(Offset(50f, 26.8f), 3.1f)
        DomeStyle.R6 -> eye(Offset(50f, 28.3f), 3.3f)
        DomeStyle.R0 -> eye(Offset(50f, 29.8f), 2.9f)
        DomeStyle.ALT -> eye(Offset(53.5f, 26f), 3f)
        else -> Unit
    }
    ledPos(s).forEach { (z, c) -> lamp(c, lit and (z.ledMask ?: 0) != 0, DomeLamp) }
}

/** Chopper-style arms out of the top of the dome. */
private fun DrawScope.arms(b: DroidBuild, art: PartArt?) {
    val left = art?.get(ArtKey.ARM_LEFT)
    if (left != null) {
        val css = ArtPaint.cssFor(b, Accessory.ARMS)
        drawArt(left, ArtKey.ARM_LEFT.place, css)
        art.get(ArtKey.ARM_RIGHT)?.let { drawArt(it, ArtKey.ARM_RIGHT.place, css) } ?: drawArt(left, ArtKey.ARM_LEFT.place, css, mirror = true)
        return
    }
    val c = color(b.accent(Accessory.ARMS))
    val top = domeTop(b.domeStyle)
    fun side(mirror: Boolean) {
        fun X(x: Float) = if (mirror) GW - x else x
        val a = Offset(X(37f), top + 3f); val j = Offset(X(32f), top - 5f); val h = Offset(X(35f), top - 11f)
        listOf(a to j, j to h).forEach { (p, q) ->
            drawLine(Outline, p, q, 2.8f, cap = StrokeCap.Round)
            drawLine(c, p, q, 1.8f, cap = StrokeCap.Round)
        }
        drawCircle(Outline, 1.6f, j); drawCircle(lighter(c, 0.2f), 1.1f, j)
        drawLine(Outline, h, h + Offset(if (mirror) 2.2f else -2.2f, -2.5f), 1.3f, cap = StrokeCap.Round)
        drawLine(Outline, h, h + Offset(if (mirror) -1f else 1f, -3f), 1.3f, cap = StrokeCap.Round)
    }
    side(false); side(true)
}

private fun DrawScope.accessories(b: DroidBuild, lit: Int) {
    val both = Accessory.BLASTERS in b.accessories && Accessory.JETS in b.accessories
    fun side(mirror: Boolean, on: Boolean) {
        fun X(x: Float) = if (mirror) GW - x else x
        fun P(p: Path) = if (mirror) p.mirrored() else p
        if (Accessory.BLASTERS in b.accessories) {
            val y0 = if (both) 36f else 34f
            if (on) drawCircle(Brush.radialGradient(listOf(Muzzle.copy(alpha = 0.6f), Color.Transparent), Offset(X(15f), y0 - 1f), 7f), 7f, Offset(X(15f), y0 - 1f))
            flat(P(rrect(14f, y0, 16f, y0 + 12f, 0.5f)), Color(0xFF1E1D1C))
            part(P(rrect(11.5f, y0 + 10f, 18.5f, y0 + 24f, 1.2f)), "gray", y0 + 10f, y0 + 24f)
            drawLine(Color(0xFF1E1D1C), Offset(X(13f), y0 + 15f), Offset(X(17f), y0 + 15f), 1.1f)
            drawCircle(if (on) lighter(Muzzle, 0.3f) else darker(Muzzle, 0.6f), 1f, Offset(X(15f), y0))
            drawLine(Color(0xFF6B6863), Offset(X(18.5f), y0 + 17f), Offset(X(19.5f), y0 + 17f), 1.5f)
        }
        if (Accessory.JETS in b.accessories) {
            val flame = P(Path().apply {
                moveTo(8.5f, 81f); lineTo(16.5f, 81f); quadraticTo(15f, 87f, 12.5f, 92f); quadraticTo(10f, 87f, 8.5f, 81f); close()
            })
            if (on) drawCircle(Brush.radialGradient(listOf(Flame.copy(alpha = 0.55f), Color.Transparent), Offset(X(12.5f), 86f), 10f), 10f, Offset(X(12.5f), 86f))
            drawPath(flame, (if (on) Flame else darker(Flame, 0.45f)).copy(alpha = 0.8f))
            drawPath(flame, Outline.copy(alpha = 0.5f), style = Stroke(0.6f))
            val can = P(rrect(8f, 62f, 17f, 79f, 2f))
            drawPath(can, Brush.horizontalGradient(listOf(lighter(JetMetal, 0.3f), JetMetal, darker(JetMetal, 0.35f)), minOf(X(8f), X(17f)), maxOf(X(8f), X(17f))))
            drawPath(can, Outline.copy(alpha = 0.8f), style = Stroke(0.9f))
            flat(P(rrect(8f, 66f, 17f, 70f, 0.4f)), JetBlue, outline = false)
            flat(P(poly(9f, 79f, 16f, 79f, 15f, 82f, 10f, 82f)), Color(0xFF2D2B29))
        }
    }
    if (Accessory.BLASTERS in b.accessories || Accessory.JETS in b.accessories) {
        side(false, lit and RUnitLed.ACCESSORY_LEFT != 0)
        side(true, lit and RUnitLed.ACCESSORY_RIGHT != 0)
    }
}

private fun DrawScope.towCable() {
    val cable = Path().apply { moveTo(68f, 80f); cubicTo(80f, 84f, 84f, 98f, 93f, 93.5f) }
    drawPath(cable, Outline, style = Stroke(2.2f, cap = StrokeCap.Round))
    drawPath(cable, Color(0xFFB4332D), style = Stroke(1.4f, cap = StrokeCap.Round))
    part(rrect(88f, 92f, 98.5f, 102f, 1f), "white", 92f, 102f)
    drawLine(Outline.copy(alpha = 0.5f), Offset(88.5f, 97f), Offset(98f, 97f), 0.6f)
    drawLine(Outline.copy(alpha = 0.5f), Offset(93.2f, 92.5f), Offset(93.2f, 101.5f), 0.6f)
}

private fun DrawScope.drums() {
    part(rrect(1.5f, 89f, 12.5f, 102f, 1.2f), "red", 89f, 102f)
    drawOval(Color(0xFFEDE6D8), Offset(1.5f, 87.2f), Size(11f, 3.6f))
    drawOval(Outline.copy(alpha = 0.7f), Offset(1.5f, 87.2f), Size(11f, 3.6f), style = Stroke(0.7f))
    drawLine(Color(0xFFD7CFC0), Offset(2f, 95.5f), Offset(12f, 95.5f), 0.8f)
}

// ---------------------------------------------------------------- BB

private fun DrawScope.bbUnit(b: DroidBuild, lit: Int) {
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
    lamp(BB_LAMP, lit and RUnitLed.HEAD_MIDDLE != 0, DomeLamp, 1.9f)
}

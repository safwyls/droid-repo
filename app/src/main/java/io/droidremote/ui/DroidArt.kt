package io.droidremote.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import io.droidremote.protocol.RUnitLed
import io.droidremote.roster.Accessory
import io.droidremote.roster.CenterStyle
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

private val LED_POS = mapOf(DroidZone.LED_LEFT to Offset(39f, 34.5f), DroidZone.LED_MID to Offset(50f, 34.5f), DroidZone.LED_RIGHT to Offset(61f, 34.5f))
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

/** Which zone a point on the 100 x 110 grid lands in, given what's fitted. */
fun hitZone(b: DroidBuild, p: Offset): DroidZone? {
    if (b.line.astromech) {
        LED_POS.forEach { (z, c) -> if ((p - c).getDistance() < 5.5f) return z }
        if (Accessory.BLASTERS in b.accessories || Accessory.JETS in b.accessories) {
            if (accRect(b, true)!!.inflate(2f).contains(p)) return DroidZone.ACC_LEFT
            if (accRect(b, false)!!.inflate(2f).contains(p)) return DroidZone.ACC_RIGHT
        }
        if (p.y in 17f..40f && p.x in 28f..72f) return if (p.x < 50f) DroidZone.DOME_LEFT else DroidZone.DOME_RIGHT
        if (p.y in 40f..93f && p.x in 28f..72f) return DroidZone.BODY
    } else {
        if ((p - BB_LAMP).getDistance() < 5.5f) return DroidZone.LED_MID
        if (p.y in 18f..44f && p.x in 32f..68f) return if (p.x < 50f) DroidZone.DOME_LEFT else DroidZone.DOME_RIGHT
        if ((p - Offset(50f, 72f)).getDistance() < 31f) return DroidZone.BODY
    }
    return null
}

/** Zones this build actually offers, in reading order, for TalkBack actions. */
fun zonesFor(b: DroidBuild): List<DroidZone> = buildList {
    if (b.line.astromech) addAll(listOf(DroidZone.LED_LEFT, DroidZone.LED_MID, DroidZone.LED_RIGHT)) else add(DroidZone.LED_MID)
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
            hitZone(current, (p - o) / s)?.let { tap?.invoke(it) }
        }
    }
    Canvas(m) {
        val s = minOf(size.width / GW, size.height / GH)
        withTransform({
            translate((size.width - GW * s) / 2f, (size.height - GH * s) / 2f)
            scale(s, s, Offset.Zero)
        }) {
            drawOval(Color.Black.copy(alpha = 0.35f), Offset(12f, 101f), Size(76f, 6f))
            if (build.line.astromech) astromech(build, lit) else bbUnit(build, lit)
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
    val a = if (w.clear) 0.5f else 1f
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

private fun DrawScope.astromech(b: DroidBuild, lit: Int) {
    val trimBody = color(b.body.trim)

    if (Accessory.DRUMS in b.accessories) drums()
    if (Accessory.TOW_CABLE in b.accessories) towCable()

    // skirt below the body, then the body itself
    part(poly(32f, 85f, 68f, 85f, 64f, 92f, 36f, 92f), b.body.main, 85f, 92f)
    drawLine(darker(trimBody, 0.2f), Offset(38f, 88.5f), Offset(62f, 88.5f), 1.6f)
    center(b)
    val body = rrect(29f, 39f, 71f, 87f, 3f)
    part(body, b.body.main, 39f, 87f)
    clipPath(body) {
        drawRect(trimBody, Offset(29f, 41.5f), Size(42f, 4f))
        flat(rrect(34f, 50f, 46f, 66f, 1.2f), trimBody)
        flat(rrect(36f, 53f, 44f, 56f, 0.6f), darker(trimBody, 0.35f), outline = false)
        flat(rrect(36f, 59f, 44f, 62f, 0.6f), darker(trimBody, 0.35f), outline = false)
        flat(rrect(54f, 50f, 66f, 60f, 1.2f), trimBody)
        for (i in 0 until 5) drawLine(darker(trimBody, 0.3f), Offset(48.2f + i * 0.9f, 52f), Offset(48.2f + i * 0.9f, 78f), 0.5f)
        flat(rrect(55f, 64f, 65f, 78f, 1.2f), darker(color(b.body.main), 0.12f))
        drawLine(trimBody, Offset(57f, 67f), Offset(63f, 67f), 1.2f)
        drawLine(trimBody, Offset(57f, 70.5f), Offset(63f, 70.5f), 1.2f)
        // chip slot on the front of the canister
        flat(rrect(35f, 71f, 45f, 75f, 0.8f), Color(0xFF1C1915))
    }
    if (Accessory.PANELS in b.accessories) {
        listOf(Rect(33f, 79f, 38f, 84f), Rect(40f, 79f, 45f, 84f), Rect(55f, 80f, 60f, 84.5f), Rect(62f, 80f, 67f, 84.5f)).forEach { r ->
            part(rrect(r.left, r.top, r.right, r.bottom, 0.6f), b.panelColor, r.top, r.bottom)
        }
    }

    legs(b)
    dome(b, lit)
    accessories(b, lit)
}

private fun DrawScope.center(b: DroidBuild) {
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
            drawCircle(color(b.center.trim), 1.8f, c)
        }
        CenterStyle.NONE -> Unit
    }
}

private fun DrawScope.legs(b: DroidBuild) {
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
                flat(P(rrect(22f, 58f, 28.5f, 75f, 1f)), trim)
                part(P(rrect(15f, 81.5f, 35f, 97f, 2f)), main, 81.5f, 97f)
                flat(P(rrect(17.5f, 86f, 32.5f, 89f, 0.6f)), trim)
                listOf(19.5f, 30.5f).forEach { x ->
                    val c = Offset(X(x), 99f)
                    drawCircle(Outline, 2.9f, c); drawCircle(Color(0xFF2A2724), 2.3f, c); drawCircle(trim, 0.9f, c)
                }
            }
            LegStyle.ALT -> {
                part(P(poly(18f, 53f, 25f, 47.5f, 32f, 53f, 32f, 71f, 25f, 76f, 18f, 71f)), main, 47.5f, 76f)
                drawLine(darker(color(main), 0.3f), Offset(X(25f), 51f), Offset(X(25f), 72f), 0.7f)
                part(P(rrect(21.5f, 74f, 28.5f, 94f, 1f)), b.legs.trim, 74f, 94f)
                for (i in 0 until 4) drawLine(lighter(trim, 0.25f).copy(alpha = 0.6f), Offset(X(23f), 78f + i * 4f), Offset(X(27f), 79.5f + i * 4f), 0.5f)
                part(P(poly(18f, 93.5f, 32f, 93.5f, 33.5f, 101.5f, 16.5f, 101.5f)), b.legs.trim, 93.5f, 101.5f)
            }
        }
        // shoulder hub sits over the body edge
        val hub = Offset(X(25f), 50f)
        drawCircle(Outline, 6.6f, hub)
        drawCircle(Brush.radialGradient(listOf(lighter(color(main), 0.2f), darker(color(main), 0.25f)), hub - Offset(2f, 2f), 7f), 6f, hub)
        drawCircle(trim, 3.2f, hub)
        drawCircle(Outline.copy(alpha = 0.6f), 1.1f, hub)
    }
    side(false); side(true)
}

private fun DrawScope.dome(b: DroidBuild, lit: Int) {
    val trim = color(b.dome.trim)
    val shape = when (b.domeStyle) {
        DomeStyle.ROUND -> Path().apply {
            moveTo(29f, 40f)
            arcTo(Rect(29f, 19f, 71f, 61f), 180f, 180f, false)
            close()
        }
        DomeStyle.FLAT -> Path().apply {
            moveTo(30f, 40f); lineTo(31.5f, 25f)
            quadraticTo(32.5f, 20f, 37.5f, 20f); lineTo(62.5f, 20f)
            quadraticTo(67.5f, 20f, 68.5f, 25f); lineTo(70f, 40f); close()
        }
    }
    part(shape, b.dome.main, 19f, 40f)
    clipPath(shape) {
        drawRect(trim, Offset(28f, 37f), Size(44f, 3f))
        when (b.domeStyle) {
            DomeStyle.ROUND -> {
                flat(rrect(31f, 27.5f, 37f, 31.5f, 0.6f), trim)
                flat(rrect(63f, 27.5f, 69f, 31.5f, 0.6f), trim)
                flat(rrect(46f, 19f, 54f, 21.5f, 0.6f), trim, outline = false)
            }
            DomeStyle.FLAT -> {
                drawRect(trim, Offset(28f, 28.5f), Size(44f, 2.2f))
                flat(rrect(55f, 22.5f, 64f, 26f, 0.6f), trim)
            }
        }
        // a highlight across the plastic
        drawLine(Color.White.copy(alpha = 0.22f), Offset(35f, 30f), Offset(43f, 22.5f), 1.6f, cap = StrokeCap.Round)
    }
    drawPath(shape, Outline.copy(alpha = 0.85f), style = Stroke(1.1f))
    eye(if (b.domeStyle == DomeStyle.ROUND) Offset(50f, 26.5f) else Offset(43f, 25f), 3.4f)
    LED_POS.forEach { (z, c) -> lamp(c, lit and (z.ledMask ?: 0) != 0, DomeLamp) }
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
            drawPath(can, Brush.horizontalGradient(listOf(lighter(JetMetal, 0.3f), JetMetal, darker(JetMetal, 0.35f)), X(8f).coerceAtMost(X(17f)), X(17f).coerceAtLeast(X(8f))))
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

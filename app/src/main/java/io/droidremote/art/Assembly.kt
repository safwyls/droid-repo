package io.droidremote.art

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import io.droidremote.protocol.RUnitLed
import io.droidremote.roster.Accessory
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.Slot

/**
 * One drawing put on the droid. Its own coordinates are shifted by ([dx], [dy]); with [mirror] the result is
 * flipped about the droid's centre line. Scene units are the drawings' own: x = 0 is the centre line and
 * y = 0 the ground, so everything above the ground has a negative y.
 */
data class Placed<T>(
    val item: T, val key: ArtKey, val slot: Slot?, val css: String, val dx: Float, val dy: Float, val mirror: Boolean = false,
    /** Degrees the drawing is turned, clockwise as seen, about [pivot] (scene units); applied before [mirror]. */
    val turn: Float = 0f,
    val pivot: Offset = Offset.Zero,
) {
    fun rect(m: ArtMarks): Rect = place(m.viewBox)

    /** Where a rect of the drawing lands; for a turned drawing, the box around it. */
    fun place(r: Rect): Rect {
        var s = r.translate(dx, dy)
        if (turn != 0f) {
            val a = Math.toRadians(turn.toDouble()); val cos = kotlin.math.cos(a).toFloat(); val sin = kotlin.math.sin(a).toFloat()
            val pts = listOf(s.topLeft, s.topRight, s.bottomLeft, s.bottomRight).map { p ->
                val d = p - pivot
                Offset(pivot.x + d.x * cos - d.y * sin, pivot.y + d.x * sin + d.y * cos)
            }
            s = Rect(pts.minOf { it.x }, pts.minOf { it.y }, pts.maxOf { it.x }, pts.maxOf { it.y })
        }
        return if (mirror) Rect(-s.right, s.top, -s.left, s.bottom) else s
    }
}

/** A light that glows when its accessory LED is on: [center] in scene units, [led] its bit. */
data class Glow(val center: Offset, val radius: Float, val led: Int, val jet: Boolean)

/** The droid put together: drawings back to front, and the regions that answer taps. */
data class Scene<T>(
    val pieces: List<Placed<T>>,
    val bounds: Rect,
    val dome: Rect,
    val body: Rect,
    val accLeft: Rect?,
    val accRight: Rect?,
    val glows: List<Glow>,
)

/**
 * Puts a droid together from its part drawings, by lining up each part's mount rects:
 *  - side legs stand on the ground (their `ground`); the body hangs from them, its `legs` band (the shoulder
 *    bumps) centred on each leg's `body` tab, and the leg's tab against the bump's outer edge.
 *  - the center piece stands on the ground under the body's middle; the extender goes on over the skirt,
 *    its top at the body's `extender` line (the bottom of the body box).
 *  - the dome sits centred on the body's `dome` line by its own `body` edge; arms and antenna plug into the
 *    dome's `arm-left`, `arm-right` and `antenna` sockets by their `dome` mount.
 *  - jets or blasters (drawn for the left leg, mirrored for the right) clip to the leg's outer `acc` mount
 *    by their `leg` tab.
 *  - tools stand in the R body's front panels (`tools-left`, `tools-right`) by their `body` plug.
 *  - the tow cable hooks to the body's `tow` point by its `body` end, its crate on the ground.
 * Returns null if a part the droid needs has no drawing.
 */
object Assembly {
    /** How far a jet or blaster leans in toward its leg at the top, in degrees. */
    const val ACC_LEAN = 4f

    /** A BB unit: the sphere on the ground, the head seated on top by its `body` edge at the sphere's `head`. */
    private fun <T : Any> bb(b: DroidBuild, find: (ArtKey, String?) -> T?, marks: (T) -> ArtMarks): Scene<T>? {
        val (headKey, headId) = artFor(b, Slot.DOME)
        val (bodyKey, bodyId) = artFor(b, Slot.BODY)
        val head = find(headKey, headId) ?: return null
        val body = find(bodyKey, bodyId) ?: return null
        val hm = marks(head); val bm = marks(body)
        val g = bm.mount("ground")
        val bodyPlaced = Placed(body, bodyKey, Slot.BODY, ArtPaint.css(b.body.main, b.body.trim, bm), -g.cx, -g.bottom)
        val top = bodyPlaced.place(bm.mount("head")); val seat = hm.mount("body")
        val headPlaced = Placed(head, headKey, Slot.DOME, ArtPaint.css(b.dome.main, b.dome.trim, hm), top.cx - seat.cx, top.cy - seat.bottom)
        val pieces = listOf(bodyPlaced, headPlaced)
        val rects = pieces.map { it.rect(marks(it.item)) }
        return Scene(
            pieces = pieces,
            bounds = rects.reduce { a, r -> Rect(minOf(a.left, r.left), minOf(a.top, r.top), maxOf(a.right, r.right), maxOf(a.bottom, r.bottom)) },
            dome = headPlaced.rect(hm), body = bodyPlaced.rect(bm), accLeft = null, accRight = null, glows = emptyList(),
        )
    }

    private val Rect.cx get() = (left + right) / 2f
    private val Rect.cy get() = (top + bottom) / 2f

    fun <T : Any> build(b: DroidBuild, find: (ArtKey, String?) -> T?, marks: (T) -> ArtMarks): Scene<T>? {
        if (!b.line.astromech) return bb(b, find, marks)
        val (domeKey, domeId) = artFor(b, Slot.DOME)
        val (bodyKey, bodyId) = artFor(b, Slot.BODY)
        val (legKey, legId) = artFor(b, Slot.LEGS)
        val dome = find(domeKey, domeId) ?: return null
        val body = find(bodyKey, bodyId) ?: return null
        val leg = find(legKey, legId) ?: return null
        val dm = marks(dome); val bm = marks(body); val lm = marks(leg)
        val out = mutableListOf<Placed<T>>()
        val glows = mutableListOf<Glow>()

        // legs on the ground; the body hangs from their shoulder tabs
        val tab = lm.mount("body")
        val bumps = bm.mount("legs")
        val ldy = -lm.mount("ground").bottom
        val bdx = -bumps.cx
        val bdy = tab.cy + ldy - bumps.cy
        val ldx = bumps.left + bdx - tab.left
        val bodyCss = ArtPaint.css(b.body.main, b.body.trim, bm, ArtPaint.bodyExtras(b))
        val legCss = ArtPaint.css(b.legs.main, b.legs.trim, lm)

        ArtKey.center(b.centerStyle)?.let { ck ->
            find(ck, null)?.let { c ->
                val cm = marks(c); val g = cm.mount("ground")
                out += Placed(c, ck, Slot.LEGS, ArtPaint.css(b.center.main, b.center.trim, cm), -g.cx, -g.bottom)
            }
        }
        val bodyPlaced = Placed(body, bodyKey, Slot.BODY, bodyCss, bdx, bdy)
        out += bodyPlaced
        if (Accessory.EXTENDER in b.accessories) find(ArtKey.EXTENDER, null)?.let { e ->
            val em = marks(e).mount("body"); val skirt = bm.mount("extender")
            out += Placed(e, ArtKey.EXTENDER, null, "", skirt.cx + bdx - em.cx, skirt.top + bdy - em.top)
        }
        if (Accessory.TOW_CABLE in b.accessories) find(ArtKey.TOW, null)?.let { t ->
            val tm = marks(t)
            out += Placed(t, ArtKey.TOW, null, "", bm.mount("tow").right + bdx - tm.mount("body").left, -tm.mount("ground").bottom)
        }
        // Jets or blasters on the legs' outer side. The `leg` mount is the plug that pushes into the leg, so it
        // goes in whole and the leg, drawn after, covers it. The attachment leans in a little at the top, the
        // way it hangs on the real thing.
        var accLeft: Rect? = null
        val acc = lm.mount("acc")
        val clipX = acc.left + ldx
        val clipY = acc.cy + ldy
        for ((keyL, jet) in listOf(ArtKey.JET to true, ArtKey.BLASTER to false)) {
            if ((if (jet) Accessory.JETS else Accessory.BLASTERS) !in b.accessories) continue
            val left = find(keyL, null) ?: continue
            val am = marks(left); val clip = am.mount("leg")
            val p = Placed(left, keyL, null, "", clipX - clip.left, clipY - clip.cy, turn = ACC_LEAN, pivot = Offset(clipX, clipY))
            out += p
            // the right one is the left one mirrored, so the pair matches
            out += p.copy(mirror = true)
            val r = p.rect(am)
            accLeft = r
            val g = p.place(am.mount("glow"))
            val radius = maxOf(g.width, g.height, 20f) * 1.6f
            glows += Glow(Offset(g.cx, g.cy), radius, RUnitLed.ACCESSORY_LEFT, jet)
            glows += Glow(Offset(-g.cx, g.cy), radius, RUnitLed.ACCESSORY_RIGHT, jet)
        }

        out += Placed(leg, legKey, Slot.LEGS, legCss, ldx, ldy)
        out += Placed(leg, legKey, Slot.LEGS, legCss, ldx, ldy, mirror = true)

        // tools stand in the front panels, three a side, outermost first
        b.tools.sortedBy { it.ordinal }.forEach { t ->
            val key = ArtKey.tool(t)
            val piece = find(key, null) ?: return@forEach
            val plug = marks(piece).mount("body")
            val panel = bm.mounts[if (t.left) "tools-left" else "tools-right"] ?: return@forEach
            val step = panel.width * 0.38f
            val x = panel.cx + bdx + (if (t.left) 1 else -1) * (t.slot - 1) * step
            out += Placed(piece, key, null, "", x - plug.cx, panel.bottom + bdy - plug.bottom)
        }

        // the dome on its ring, then what plugs into it
        val ring = bm.mount("dome")
        val seat = dm.mount("body")
        val ddx = ring.cx + bdx - seat.cx
        val ddy = ring.top + bdy - seat.bottom
        val domePlaced = Placed(dome, domeKey, Slot.DOME, ArtPaint.css(b.dome.main, b.dome.trim, dm), ddx, ddy)
        out += domePlaced
        if (Accessory.ARMS in b.accessories) find(ArtKey.ARM_LEFT, null)?.let { arm ->
            val am = marks(arm); val plug = am.mount("dome")
            val css = ArtPaint.css(b.accent(Accessory.ARMS), b.accent(Accessory.ARMS), am)
            val sl = dm.mount("arm-left"); val sr = dm.mount("arm-right")
            out += Placed(arm, ArtKey.ARM_LEFT, null, css, sl.cx + ddx - plug.right, sl.cy + ddy - plug.cy)
            val right = find(ArtKey.ARM_RIGHT, null)
            if (right != null) {
                val rp = marks(right).mount("dome")
                out += Placed(right, ArtKey.ARM_RIGHT, null, ArtPaint.css(b.accent(Accessory.ARMS), b.accent(Accessory.ARMS), marks(right)), sr.cx + ddx - rp.left, sr.cy + ddy - rp.cy)
            } else {
                out += Placed(arm, ArtKey.ARM_LEFT, null, css, sl.cx + ddx - plug.right, sl.cy + ddy - plug.cy, mirror = true)
            }
        }
        if (Accessory.ANTENNA in b.accessories) find(ArtKey.ANTENNA, null)?.let { a ->
            val plug = marks(a).mount("dome"); val socket = dm.mount("antenna")
            out += Placed(a, ArtKey.ANTENNA, null, "", socket.cx + ddx - plug.cx, socket.cy + ddy - plug.bottom)
        }

        val rects = out.map { it.rect(marks(it.item)) }
        val bounds = rects.reduce { a, r -> Rect(minOf(a.left, r.left), minOf(a.top, r.top), maxOf(a.right, r.right), maxOf(a.bottom, r.bottom)) }
        return Scene(
            pieces = out,
            bounds = bounds,
            dome = domePlaced.rect(dm),
            body = bodyPlaced.place(Rect(bm.viewBox.left, ring.top, bm.viewBox.right, bm.viewBox.bottom)),
            accLeft = accLeft,
            accRight = accLeft?.let { Rect(-it.right, it.top, -it.left, it.bottom) },
            glows = glows,
        )
    }
}

/**
 * A scene fitted onto the 100 x 110 drawing grid: one scale for the whole droid, standing on the ground line.
 * A droid that fits is drawn at [REF_SCALE], so droids compare by size; a wide one (tow crate, articulated
 * arm) is shrunk to fit.
 */
class Framed<T>(val scene: Scene<T>, val k: Float, val x0: Float, val ground: Float) {
    fun x(sx: Float) = x0 + sx * k
    fun y(sy: Float) = ground + sy * k
    fun grid(r: Rect) = Rect(x(r.left), y(r.top), x(r.right), y(r.bottom))

    val dome: Rect get() = grid(scene.dome)
    val body: Rect get() = grid(scene.body)
    val accLeft: Rect? get() = scene.accLeft?.let(::grid)
    val accRight: Rect? get() = scene.accRight?.let(::grid)

    companion object {
        const val GW = 100f
        const val GH = 110f
        const val GROUND = 104f
        const val REF_SCALE = 0.105f
        private const val MARGIN = 2f

        fun <T> of(scene: Scene<T>): Framed<T> {
            val b = scene.bounds
            val k = minOf(REF_SCALE, (GW - 2 * MARGIN) / b.width, (GROUND - MARGIN) / maxOf(1f, -b.top))
            return Framed(scene, k, GW / 2f - (b.left + b.right) / 2f * k, GROUND)
        }
    }
}

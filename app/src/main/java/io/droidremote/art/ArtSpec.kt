package io.droidremote.art

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import io.droidremote.roster.Accessory
import io.droidremote.roster.BodyStyle
import io.droidremote.roster.CenterStyle
import io.droidremote.roster.DomeStyle
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.LegStyle
import io.droidremote.roster.PartColors
import io.droidremote.roster.PartsCatalog
import io.droidremote.roster.Slot

/*
 * Owner-supplied part art. Each SVG replaces the built-in drawing of one part shape and is recoloured
 * per colourway. Files live in the app's private storage and never leave the phone.
 *
 * Conventions, read from the SVG:
 *  - groups `body` (main plastic) and `accent` (trim) are filled with the colourway; `shading` and
 *    anything else keep their own colours. `glass` is a clear-plastic overlay.
 *  - optional `anchor` rect: the part of the drawing that should fill the part's slot. Without it the
 *    whole viewBox is used.
 *  - optional `led-left`, `led-mid`, `led-right` circles (or rects) on domes mark the lights.
 * Markers must sit outside any transformed group, in viewBox units.
 */

/** How a part's drawing is fitted into its slot on the 100 x 110 droid grid. */
data class Place(
    val left: Float, val right: Float, val top: Float, val bottom: Float,
    /** Scale to the slot's width (domes, bodies) or its height (legs, center pieces). */
    val fitWidth: Boolean,
    /** Which edge the drawing sits on; the other edge follows from the drawing's proportions. */
    val fromBottom: Boolean,
)

enum class ArtKey(val names: List<String>, val label: String, val place: Place) {
    DOME_R2(listOf("R2"), "R2 dome", Place(29f, 71f, 18f, 40f, true, true)),
    DOME_R3(listOf("R3"), "R3 dome", Place(29f, 71f, 18f, 40f, true, true)),
    DOME_R4(listOf("R4"), "R4 dome", Place(29f, 71f, 12f, 40f, true, true)),
    DOME_R5(listOf("R5"), "R5 dome", Place(29f, 71f, 18f, 40f, true, true)),
    DOME_R6(listOf("R6"), "R6 dome", Place(29f, 71f, 18f, 40f, true, true)),
    DOME_R0(listOf("R0"), "R0 dome", Place(29f, 71f, 18f, 40f, true, true)),
    DOME_C_FLAT(listOf("C-flat", "C-taper"), "C flat dome", Place(29f, 71f, 18f, 40f, true, true)),
    DOME_C_ROUND(listOf("C-round"), "C round dome", Place(29f, 71f, 18f, 40f, true, true)),
    DOME_ALT(listOf("A-LT", "AL7"), "A-LT dome", Place(29f, 71f, 16f, 40f, true, true)),

    BODY_R(listOf("R-body"), "R body", Place(29f, 71f, 39f, 92f, true, true)),
    BODY_C(listOf("C-body"), "C body", Place(29f, 71f, 39f, 92f, true, true)),
    BODY_ALT(listOf("A-LT-body", "AL7-body"), "A-LT body", Place(29f, 71f, 39f, 92f, true, true)),

    LEG_R(listOf("R-leg", "R-leg-front"), "R side leg", Place(14f, 36f, 44f, 101.5f, false, true)),
    LEG_C(listOf("C-leg", "C-leg-front"), "C side leg", Place(14f, 36f, 44f, 101.5f, false, true)),
    LEG_ALT(listOf("A-LT-leg", "AL7-leg-front"), "A-LT side leg", Place(14f, 36f, 44f, 101.5f, false, true)),

    CENTER_LEG(listOf("R-center-leg", "R-foot-front"), "R center leg", Place(42f, 58f, 84f, 101.5f, false, true)),
    CENTER_WHEEL(listOf("C-center-wheel", "C-wheel-front"), "C center wheel", Place(42f, 58f, 84f, 101.5f, false, true)),

    ARM_LEFT(listOf("C-arm-left"), "C dome arm, left", Place(27f, 39f, 4f, 24f, false, true)),
    ARM_RIGHT(listOf("C-arm-right"), "C dome arm, right", Place(61f, 73f, 4f, 24f, false, true)),
    PILL_UPPER(listOf("R-pill-upper", "R-strip-upper"), "Body detail piece, upper", Place(37f, 63f, 41.2f, 45f, true, false)),
    PILL_LOWER(listOf("R-pill-lower", "R-strip-lower"), "Body detail piece, lower", Place(39.5f, 60.5f, 46f, 50f, true, false)),
    STRIP_LONG(listOf("A-LT-strip-long", "AL7-long"), "A-LT accent strip, long", Place(33f, 51f, 66.5f, 69f, true, false)),
    STRIP_SHORT(listOf("A-LT-strip-short", "AL7-short"), "A-LT accent strip, short", Place(33f, 46f, 70f, 72.5f, true, false)),
    EXTENDER(listOf("extender", "C-AL7-bracket"), "Body extender", Place(31f, 69f, 85f, 94f, true, false));

    val fileName: String get() = names.first() + ".svg"

    companion object {
        private val byName = entries.flatMap { k -> k.names.map { it.lowercase() to k } }.toMap()
        fun forName(name: String): ArtKey? = byName[name.lowercase()]

        fun dome(s: DomeStyle) = when (s) {
            DomeStyle.R2 -> DOME_R2; DomeStyle.R3 -> DOME_R3; DomeStyle.R4 -> DOME_R4; DomeStyle.R5 -> DOME_R5
            DomeStyle.R6 -> DOME_R6; DomeStyle.R0 -> DOME_R0; DomeStyle.C_FLAT -> DOME_C_FLAT
            DomeStyle.C_ROUND -> DOME_C_ROUND; DomeStyle.ALT -> DOME_ALT
        }
        fun body(s: BodyStyle) = when (s) { BodyStyle.R -> BODY_R; BodyStyle.C -> BODY_C; BodyStyle.ALT -> BODY_ALT }
        fun leg(s: LegStyle) = when (s) { LegStyle.R -> LEG_R; LegStyle.C -> LEG_C; LegStyle.ALT -> LEG_ALT }
        fun center(s: CenterStyle) = when (s) { CenterStyle.LEG -> CENTER_LEG; CenterStyle.WHEEL -> CENTER_WHEEL; CenterStyle.NONE -> null }

        /** File names the app accepts: every shape name above, or a catalog part id for one colourway. */
        fun accepts(name: String): Boolean = forName(name) != null || PartsCatalog[name.lowercase()] != null
    }
}

/** Markers read from one SVG. */
data class ArtMarks(val viewBox: Rect, val anchor: Rect?, val leds: Map<String, Offset>, val hasGlass: Boolean) {
    val fit: Rect get() = anchor ?: viewBox

    companion object {
        private val TAG = Regex("""<\s*(svg|circle|ellipse|rect|g)\b([^>]*)>""", RegexOption.IGNORE_CASE)
        private val ATTR = Regex("""([\w:-]+)\s*=\s*["']([^"']*)["']""")
        val LED_IDS = listOf("led-left", "led-mid", "led-right")

        /** Null when there's no usable size; the file is rejected then. */
        fun parse(svg: String): ArtMarks? {
            var viewBox: Rect? = null
            var anchor: Rect? = null
            var glass = false
            val leds = mutableMapOf<String, Offset>()
            TAG.findAll(svg).forEach { m ->
                val tag = m.groupValues[1].lowercase()
                val a = ATTR.findAll(m.groupValues[2]).associate { it.groupValues[1] to it.groupValues[2] }
                fun f(k: String) = a[k]?.trim()?.removeSuffix("px")?.toFloatOrNull()
                if (tag == "svg" && viewBox == null) {
                    viewBox = a["viewBox"]?.trim()?.split(Regex("""[\s,]+"""))?.mapNotNull { it.toFloatOrNull() }
                        ?.takeIf { it.size == 4 && it[2] > 0 && it[3] > 0 }?.let { Rect(it[0], it[1], it[0] + it[2], it[1] + it[3]) }
                        ?: run { val w = f("width"); val h = f("height"); if (w != null && h != null && w > 0 && h > 0) Rect(0f, 0f, w, h) else null }
                }
                val id = a["id"] ?: return@forEach
                if (id == "glass") glass = true
                when (tag) {
                    "circle", "ellipse" -> if (id in LED_IDS) leds[id] = Offset(f("cx") ?: 0f, f("cy") ?: 0f)
                    "rect" -> {
                        val x = f("x") ?: 0f; val y = f("y") ?: 0f; val w = f("width") ?: 0f; val h = f("height") ?: 0f
                        if (id == "anchor" && w > 0 && h > 0) anchor = Rect(x, y, x + w, y + h)
                        if (id in LED_IDS) leds[id] = Offset(x + w / 2f, y + h / 2f)
                    }
                }
            }
            return viewBox?.let { ArtMarks(it, anchor, leds, glass) }
        }
    }
}

object ArtLayout {
    /** Where the whole drawing (its viewBox) lands on the droid grid. */
    fun viewport(m: ArtMarks, p: Place): Rect {
        val fit = m.fit
        val scale = if (p.fitWidth) (p.right - p.left) / fit.width else (p.bottom - p.top) / fit.height
        val fitW = fit.width * scale
        val left = if (p.fitWidth) p.left else (p.left + p.right) / 2f - fitW / 2f
        val fitTop = if (p.fromBottom) p.bottom - fit.height * scale else p.top
        val vbLeft = left - (fit.left - m.viewBox.left) * scale
        val vbTop = fitTop - (fit.top - m.viewBox.top) * scale
        return Rect(vbLeft, vbTop, vbLeft + m.viewBox.width * scale, vbTop + m.viewBox.height * scale)
    }

    fun toGrid(m: ArtMarks, vp: Rect, pt: Offset): Offset {
        val s = vp.width / m.viewBox.width
        return Offset(vp.left + (pt.x - m.viewBox.left) * s, vp.top + (pt.y - m.viewBox.top) * s)
    }
}

object ArtPaint {
    private fun hex(id: String) = "#%06X".format(PartColors[id].argb and 0xFFFFFF)

    /**
     * CSS for one colourway. A clear part (main colour "clear") shows its base colour through the glass:
     * the base takes the body, and the glass overlay stays see-through.
     */
    fun css(main: String, trim: String): String {
        val clear = PartColors[main].clear
        val body = if (clear) trim else main
        return buildString {
            append("#body, #main, .body, .main { fill: ${hex(body)} } ")
            append("#accent, #trim, .accent, .trim { fill: ${hex(trim)} } ")
            if (clear) append("#glass { opacity: 0.45 } ")
        }
    }

    /** Colour for a one-colour extra: its accessory colour on both groups. */
    fun cssFor(b: DroidBuild, a: Accessory) = css(b.accent(a), b.accent(a))
}

/** Which art piece a slot wants: a colourway file wins over the shape's file. */
fun artFor(b: DroidBuild, slot: Slot): Pair<ArtKey, String?> {
    val id = PartsCatalog.fitted(b, slot)?.id
    val key = when (slot) {
        Slot.DOME -> ArtKey.dome(b.domeStyle)
        Slot.BODY -> ArtKey.body(b.bodyStyle)
        Slot.LEGS -> ArtKey.leg(b.legStyle)
    }
    return key to id
}

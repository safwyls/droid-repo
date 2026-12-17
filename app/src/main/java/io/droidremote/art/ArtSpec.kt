package io.droidremote.art

import androidx.compose.ui.geometry.Rect
import io.droidremote.roster.Accessory
import io.droidremote.roster.BodyStyle
import io.droidremote.roster.CenterStyle
import io.droidremote.roster.DomeStyle
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.LegStyle
import io.droidremote.roster.PartColors
import io.droidremote.roster.PartsCatalog
import io.droidremote.roster.RTool
import io.droidremote.roster.Slot

/*
 * Part art: one SVG per part shape. The app ships Sam's drawings of every astromech part (assets/part-art);
 * an owner can load their own over any of them in Workshop → Part art.
 *
 * Conventions, read from the SVG:
 *  - every file is drawn to the same scale, the bundled set's. The droid's size comes from the parts.
 *  - shapes with class `body` take the colourway's main colour and `accent` its trim. Each keeps its drawn
 *    colour as a fill attribute: that colourway is named by data-main and data-trim on the root and is
 *    drawn exactly as drawn. Anything without a class keeps its colours.
 *  - classes `detail`, `panels` and `strips` mark shapes the matching accessory recolours. A piece that can
 *    take a colour of its own carries a numbered class instead: `detail-1`, `detail-2`, `panels-1` to `panels-5`.
 *  - rects with ids `mount-…` say where the part attaches; see [Assembly]. They must sit outside any
 *    transformed group, in viewBox units.
 */
enum class ArtKey(val names: List<String>, val label: String) {
    DOME_R2(listOf("R2"), "R2 dome"),
    DOME_R3(listOf("R3"), "R3 dome"),
    DOME_R4(listOf("R4"), "R4 dome"),
    DOME_R5(listOf("R5"), "R5 dome"),
    DOME_R6(listOf("R6"), "R6 dome"),
    DOME_R0(listOf("R0"), "R0 dome"),
    DOME_C_FLAT(listOf("C-flat", "C-taper"), "C flat dome"),
    DOME_C_ROUND(listOf("C-round"), "C round dome"),
    DOME_ALT(listOf("A-LT", "AL7"), "A-LT dome"),

    BODY_R(listOf("R-body"), "R body"),
    BODY_C(listOf("C-body"), "C body"),
    BODY_ALT(listOf("A-LT-body", "AL7-body"), "A-LT body"),

    LEG_R(listOf("R-leg"), "R side leg (left; mirrored for the right)"),
    LEG_C(listOf("C-leg"), "C side leg (left; mirrored for the right)"),
    LEG_ALT(listOf("A-LT-leg", "AL7-leg"), "A-LT side leg (left; mirrored for the right)"),

    CENTER_LEG(listOf("R-center-leg"), "R center leg"),
    CENTER_WHEEL(listOf("C-center-wheel"), "C center wheel"),

    ARM_LEFT(listOf("C-arm-left"), "C dome arm, left"),
    ARM_RIGHT(listOf("C-arm-right"), "C dome arm, right (optional; else the left one mirrored)"),
    ANTENNA(listOf("C-antenna"), "C dome antenna"),
    EXTENDER(listOf("extender"), "Body extender"),
    JET(listOf("jet", "jet-left"), "Jet (left; mirrored for the right)"),
    BLASTER(listOf("blaster", "blaster-left"), "Blaster (left; mirrored for the right)"),
    TOW(listOf("tow-cable"), "Tow cable and crate"),

    TOOL_ARTICULATED_ARM(listOf("tool-articulated-arm"), "Articulated arm"),
    TOOL_COMPUTER_TERMINAL(listOf("tool-computer-terminal"), "Computer terminal arm"),
    TOOL_POWER_CHARGE(listOf("tool-power-charge"), "Power charge arm"),
    TOOL_DATA_PROBE(listOf("tool-data-probe"), "Data probe"),
    TOOL_GRASPING_ARM(listOf("tool-grasping-arm"), "Grasping arm"),
    TOOL_UTILITY_SAW(listOf("tool-utility-saw"), "Utility saw"),

    BB_HEAD_ROUND(listOf("BB-round-head"), "BB head, round"),
    BB_HEAD_FLAT(listOf("BB-flat-head"), "BB head, flat"),
    BB_HEAD_TALL(listOf("BB-tall-head"), "BB head, tall"),
    BB_BODY_RINGS(listOf("BB-rings-body"), "BB body, rings"),
    BB_BODY_HUB(listOf("BB-hub-body"), "BB body, hub"),
    BB_BODY_WEDGE(listOf("BB-wedge-body"), "BB body, wedge"),
    BB_BODY_PLAIN(listOf("BB-plain-body"), "BB body, plain"),
    BB_BODY_CUTAWAY(listOf("BB-cutaway-body"), "BB body, cutaway");

    val fileName: String get() = names.first() + ".svg"

    companion object {
        private val byName = entries.flatMap { k -> k.names.map { it.lowercase() to k } }.toMap()
        fun forName(name: String): ArtKey? = byName[name.lowercase()]

        fun dome(s: DomeStyle) = when (s) {
            DomeStyle.R2 -> DOME_R2; DomeStyle.R3 -> DOME_R3; DomeStyle.R4 -> DOME_R4; DomeStyle.R5 -> DOME_R5
            DomeStyle.R6 -> DOME_R6; DomeStyle.R0 -> DOME_R0; DomeStyle.C_FLAT -> DOME_C_FLAT
            DomeStyle.C_ROUND -> DOME_C_ROUND; DomeStyle.ALT -> DOME_ALT
            DomeStyle.BB_ROUND -> BB_HEAD_ROUND; DomeStyle.BB_FLAT -> BB_HEAD_FLAT; DomeStyle.BB_TALL -> BB_HEAD_TALL
        }
        fun body(s: BodyStyle) = when (s) {
            BodyStyle.R -> BODY_R; BodyStyle.C -> BODY_C; BodyStyle.ALT -> BODY_ALT
            BodyStyle.BB_RINGS -> BB_BODY_RINGS; BodyStyle.BB_HUB -> BB_BODY_HUB; BodyStyle.BB_WEDGE -> BB_BODY_WEDGE
            BodyStyle.BB_PLAIN -> BB_BODY_PLAIN; BodyStyle.BB_CUTAWAY -> BB_BODY_CUTAWAY
        }
        fun leg(s: LegStyle) = when (s) { LegStyle.R -> LEG_R; LegStyle.C -> LEG_C; LegStyle.ALT -> LEG_ALT }
        fun center(s: CenterStyle) = when (s) { CenterStyle.LEG -> CENTER_LEG; CenterStyle.WHEEL -> CENTER_WHEEL; CenterStyle.NONE -> null }
        fun tool(t: RTool) = when (t) {
            RTool.ARTICULATED_ARM -> TOOL_ARTICULATED_ARM; RTool.COMPUTER_TERMINAL -> TOOL_COMPUTER_TERMINAL
            RTool.POWER_CHARGE -> TOOL_POWER_CHARGE; RTool.DATA_PROBE -> TOOL_DATA_PROBE
            RTool.GRASPING_ARM -> TOOL_GRASPING_ARM; RTool.UTILITY_SAW -> TOOL_UTILITY_SAW
        }

        /** File names the app accepts: every shape name above, or a catalog part id for one colourway. */
        fun accepts(name: String): Boolean = forName(name) != null || PartsCatalog[name.lowercase()] != null
    }
}

/** Markers read from one SVG: its viewBox, its mount rects, and the colourway it's drawn in. */
data class ArtMarks(val viewBox: Rect, val mounts: Map<String, Rect>, val main: String? = null, val trim: String? = null) {

    /** A mount, or a sensible edge of the drawing when the file doesn't mark one. */
    fun mount(name: String): Rect = mounts[name] ?: viewBox.let { v ->
        when (name) {
            "ground", "body" -> Rect(v.left, v.bottom, v.right, v.bottom)
            "head" -> Rect(v.center.x, v.top, v.center.x, v.top)
            "dome" -> Rect(v.left, v.top, v.right, v.top)
            "acc" -> Rect(v.left, v.top, v.left, v.bottom)
            "leg" -> Rect(v.right, v.top, v.right, v.bottom)
            "extender" -> Rect(v.left, v.bottom, v.right, v.bottom)
            "tow" -> Rect(v.right, v.center.y, v.right, v.center.y)
            "antenna" -> Rect(v.center.x, v.top, v.center.x, v.top)
            "arm-left" -> Rect(v.left + v.width * 0.21f, v.top, v.left + v.width * 0.21f, v.top)
            "arm-right" -> Rect(v.right - v.width * 0.21f, v.top, v.right - v.width * 0.21f, v.top)
            "glow" -> Rect(v.center.x, v.bottom, v.center.x, v.bottom)
            else -> v
        }
    }

    companion object {
        private val TAG = Regex("""<\s*(svg|rect)\b([^>]*)>""", RegexOption.IGNORE_CASE)
        private val ATTR = Regex("""([\w:-]+)\s*=\s*["']([^"']*)["']""")

        /** Null when there's no usable size; the file is rejected then. */
        fun parse(svg: String): ArtMarks? {
            var viewBox: Rect? = null
            var main: String? = null
            var trim: String? = null
            val mounts = mutableMapOf<String, Rect>()
            var seenRoot = false
            TAG.findAll(svg).forEach { m ->
                val tag = m.groupValues[1].lowercase()
                val a = ATTR.findAll(m.groupValues[2]).associate { it.groupValues[1] to it.groupValues[2] }
                fun f(k: String) = a[k]?.trim()?.removeSuffix("px")?.toFloatOrNull()
                if (tag == "svg" && !seenRoot) {
                    seenRoot = true
                    viewBox = a["viewBox"]?.trim()?.split(Regex("""[\s,]+"""))?.mapNotNull { it.toFloatOrNull() }
                        ?.takeIf { it.size == 4 && it[2] > 0 && it[3] > 0 }?.let { Rect(it[0], it[1], it[0] + it[2], it[1] + it[3]) }
                        ?: run { val w = f("width"); val h = f("height"); if (w != null && h != null && w > 0 && h > 0) Rect(0f, 0f, w, h) else null }
                    main = a["data-main"]?.takeIf(PartColors::known)
                    trim = a["data-trim"]?.takeIf(PartColors::known)
                }
                val id = a["id"] ?: return@forEach
                if (tag == "rect" && id.startsWith("mount-")) {
                    val x = f("x") ?: 0f; val y = f("y") ?: 0f; val w = f("width") ?: 0f; val h = f("height") ?: 0f
                    mounts[id.removePrefix("mount-")] = Rect(x, y, x + w, y + h)
                }
            }
            return viewBox?.let { ArtMarks(it, mounts, main, trim) }
        }
    }
}

object ArtPaint {
    private fun hex(id: String) = "#%06X".format(PartColors[id].argb and 0xFFFFFF)

    /**
     * CSS for one colourway of a drawing. The colourway the drawing is drawn in ([native]) needs no CSS: its
     * own colours are the truest. A clear part (main colour "clear") shows its base colour through the shell,
     * so its plastic takes the trim. [extras] recolours accessory classes (detail, panels, strips).
     */
    fun css(main: String, trim: String, native: ArtMarks? = null, extras: Map<String, String> = emptyMap()): String = buildString {
        val drawn = native != null && native.main == main && native.trim == trim
        if (!drawn) {
            val body = if (PartColors[main].clear) trim else main
            append(".body, .main { fill: ${hex(body)} } ")
            append(".accent, .trim { fill: ${hex(trim)} } ")
        }
        extras.forEach { (cls, colour) -> append(".$cls { fill: ${hex(colour)} } ") }
    }

    /** The accessory classes a build recolours on its body. */
    fun bodyExtras(b: DroidBuild): Map<String, String> = buildMap {
        listOf(Accessory.DETAIL, Accessory.PANELS, Accessory.STRIPS).filter { it in b.accessories }.forEach { a ->
            put(a.cls!!, b.accent(a))
            a.pieces.indices.forEach { i -> put("${a.cls}-${i + 1}", b.pieceColor(a, i + 1)) }
        }
    }
}

/** Which art piece a slot wants: the catalog part's own file wins over the shape's file. */
fun artFor(b: DroidBuild, slot: Slot): Pair<ArtKey, String?> {
    val id = PartsCatalog.fitted(b, slot)?.id
    val key = when (slot) {
        Slot.DOME -> ArtKey.dome(b.domeStyle)
        Slot.BODY -> ArtKey.body(b.bodyStyle)
        Slot.LEGS -> ArtKey.leg(b.legStyle)
    }
    return key to id
}

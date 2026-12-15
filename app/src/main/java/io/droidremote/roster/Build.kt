package io.droidremote.roster

import org.json.JSONArray
import org.json.JSONObject

/*
 * The build sheet: what a droid looks like and what's bolted to it. The droid can't report any of this
 * over Bluetooth, so it's entered by hand when the droid is claimed and only drives the drawing.
 *
 * Part slots per line follow Disney's Droid Depot page: R, C and A-LT parts fit each other, BB is its own.
 * Colours are swatches seen on the conveyor in press coverage; the range rotates, so they're "closest match".
 */

enum class DroidLine(val label: String, val short: String) {
    R("R-series", "R"),
    C("C-series", "C"),
    ALT("A-LT series", "A-LT"),
    BB("BB-series", "BB");

    val astromech: Boolean get() = this != BB

    companion object {
        /** Default personality chips name their line; colour chips fit R and BB, so they say nothing. */
        fun fromPersonality(p: Int): DroidLine? = when (p) {
            0x01 -> R
            0x02 -> BB
            0x0B -> C
            0x0F -> ALT
            else -> null
        }
    }
}

enum class DomeStyle(val label: String) { ROUND("Round"), FLAT("Flat top") }
enum class LegStyle(val label: String) { R("R legs"), C("C legs"), ALT("A-LT legs") }
enum class CenterStyle(val label: String) { LEG("Leg"), WHEEL("Wheel"), NONE("None") }

enum class Accessory(val label: String, val lights: Boolean, val astromechOnly: Boolean = true) {
    JETS("Jet attachments", lights = true),
    BLASTERS("Blaster attachments", lights = true),
    PANELS("Accessory panels", lights = false),
    TOW_CABLE("Tow cable and crate", lights = false),
    DRUMS("Drum kit", lights = false),
}

data class Swatch(val id: String, val label: String, val argb: Long, val clear: Boolean = false, val metallic: Boolean = false)

object PartColors {
    val ALL = listOf(
        Swatch("white", "White", 0xFFE9E4D8),
        Swatch("gray", "Gray", 0xFF8C8D8A),
        Swatch("silver", "Silver", 0xFFC3C6C5, metallic = true),
        Swatch("black", "Black", 0xFF262524),
        Swatch("blue", "Blue", 0xFF2F5EA6),
        Swatch("lightblue", "Light blue", 0xFF82B5D8),
        Swatch("teal", "Teal", 0xFF2C8A86, metallic = true),
        Swatch("purple", "Purple", 0xFF6B4A97),
        Swatch("red", "Red", 0xFFB4332D),
        Swatch("orange", "Orange", 0xFFD7732C),
        Swatch("yellow", "Yellow", 0xFFE2B33A),
        Swatch("gold", "Gold", 0xFFC59F4C, metallic = true),
        Swatch("rosegold", "Rose gold", 0xFFC8948A, metallic = true),
        Swatch("clear", "Clear", 0xFFBFD4D8, clear = true),
    )
    private val byId = ALL.associateBy { it.id }

    /** Unknown ids fall back to white so an old or edited roster never breaks the drawing. */
    operator fun get(id: String): Swatch = byId[id] ?: ALL.first()
    fun known(id: String) = id in byId
}

/** Main colour and trim (stripes, panel detail) for one part. */
data class Paint(val main: String, val trim: String)

data class DroidBuild(
    val line: DroidLine = DroidLine.R,
    val domeStyle: DomeStyle = DomeStyle.ROUND,
    val dome: Paint = Paint("white", "blue"),
    val body: Paint = Paint("white", "blue"),
    val legStyle: LegStyle = LegStyle.R,
    val legs: Paint = Paint("white", "blue"),
    val centerStyle: CenterStyle = CenterStyle.LEG,
    val center: Paint = Paint("white", "blue"),
    val accessories: Set<Accessory> = emptySet(),
    val panelColor: String = "silver",
) {
    /** Switching line resets the part shapes to that line's own, keeps the paint. */
    fun withLine(l: DroidLine): DroidBuild {
        val shapes = defaultFor(l)
        return copy(
            line = l,
            domeStyle = shapes.domeStyle,
            legStyle = shapes.legStyle,
            centerStyle = shapes.centerStyle,
            accessories = if (l.astromech) accessories else accessories.filterNot { it.astromechOnly }.toSet(),
        )
    }

    fun toggle(a: Accessory) = copy(accessories = if (a in accessories) accessories - a else accessories + a)

    companion object {
        fun defaultFor(l: DroidLine): DroidBuild = when (l) {
            DroidLine.R -> DroidBuild()
            DroidLine.C -> DroidBuild(
                line = l, domeStyle = DomeStyle.FLAT, dome = Paint("gray", "orange"), body = Paint("gray", "orange"),
                legStyle = LegStyle.C, legs = Paint("gray", "white"), centerStyle = CenterStyle.WHEEL, center = Paint("gray", "black"),
            )
            DroidLine.ALT -> DroidBuild(
                line = l, dome = Paint("white", "red"), body = Paint("white", "red"),
                legStyle = LegStyle.ALT, legs = Paint("gray", "black"), centerStyle = CenterStyle.NONE, center = Paint("black", "gray"),
            )
            DroidLine.BB -> DroidBuild(
                line = l, dome = Paint("white", "orange"), body = Paint("white", "orange"),
                legStyle = LegStyle.R, legs = Paint("white", "orange"), centerStyle = CenterStyle.NONE, center = Paint("white", "orange"),
            )
        }

        fun forPersonality(p: Int) = defaultFor(DroidLine.fromPersonality(p) ?: DroidLine.R)
    }
}

object BuildCodec {
    fun encode(b: DroidBuild): JSONObject = JSONObject().apply {
        put("line", b.line.name)
        put("domeStyle", b.domeStyle.name)
        put("dome", paint(b.dome))
        put("body", paint(b.body))
        put("legStyle", b.legStyle.name)
        put("legs", paint(b.legs))
        put("centerStyle", b.centerStyle.name)
        put("center", paint(b.center))
        put("accessories", JSONArray().apply { b.accessories.sortedBy { it.ordinal }.forEach { put(it.name) } })
        put("panelColor", b.panelColor)
    }

    /** Missing or unknown fields fall back to the line's defaults; null only if it isn't an object at all. */
    fun decode(o: JSONObject?): DroidBuild? {
        if (o == null) return null
        val line = enumOr(o.optString("line"), DroidLine.R)
        val d = DroidBuild.defaultFor(line)
        return DroidBuild(
            line = line,
            domeStyle = enumOr(o.optString("domeStyle"), d.domeStyle),
            dome = paint(o.optJSONObject("dome"), d.dome),
            body = paint(o.optJSONObject("body"), d.body),
            legStyle = enumOr(o.optString("legStyle"), d.legStyle),
            legs = paint(o.optJSONObject("legs"), d.legs),
            centerStyle = enumOr(o.optString("centerStyle"), d.centerStyle),
            center = paint(o.optJSONObject("center"), d.center),
            accessories = o.optJSONArray("accessories")?.let { arr ->
                (0 until arr.length()).mapNotNull { i -> Accessory.entries.firstOrNull { it.name == arr.optString(i) } }.toSet()
            } ?: emptySet(),
            panelColor = o.optString("panelColor").takeIf(PartColors::known) ?: d.panelColor,
        )
    }

    private fun paint(p: Paint) = JSONObject().apply { put("main", p.main); put("trim", p.trim) }

    private fun paint(o: JSONObject?, fallback: Paint): Paint {
        if (o == null) return fallback
        return Paint(
            main = o.optString("main").takeIf(PartColors::known) ?: fallback.main,
            trim = o.optString("trim").takeIf(PartColors::known) ?: fallback.trim,
        )
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String, fallback: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: fallback
}

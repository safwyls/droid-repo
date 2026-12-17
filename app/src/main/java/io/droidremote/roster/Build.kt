package io.droidremote.roster

import org.json.JSONArray
import org.json.JSONObject

/*
 * The build sheet: what a droid looks like and what's bolted to it. The droid can't report any of this
 * over Bluetooth, so it's entered by hand when the droid is claimed and only drives the drawing.
 *
 * Part slots per line follow Disney's Droid Depot page: R, C and A-LT parts fit each other, BB is its own.
 * The part catalog follows Bobby Sussman's "Droid Parts, series R, C & A-LT" chart (v1.0, Galaxy's Edge
 * Explorers). The part drawings are Sam's (safwyls). Colours not in the catalog can still be set by hand.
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

/** Dome shapes on the conveyor, named the way the chart and the cast members name them. BB heads count as domes. */
enum class DomeStyle(val label: String, val bb: Boolean = false) {
    R2("R2"), R3("R3"), R4("R4"), R5("R5"), R6("R6"), R0("R0"),
    C_FLAT("C, flat"), C_ROUND("C, round"), ALT("A-LT"),
    BB_ROUND("Round", bb = true), BB_FLAT("Flat", bb = true), BB_TALL("Tall", bb = true),
}

/** Body shapes. A BB body sphere's shape is its panel pattern. */
enum class BodyStyle(val label: String, val bb: Boolean = false) {
    R("R"), C("C"), ALT("A-LT"),
    BB_RINGS("Rings", bb = true), BB_HUB("Hub", bb = true), BB_WEDGE("Wedge", bb = true),
    BB_PLAIN("Plain", bb = true), BB_CUTAWAY("Cutaway", bb = true),
}
enum class LegStyle(val label: String) { R("R legs"), C("C legs"), ALT("A-LT legs") }
enum class CenterStyle(val label: String) { LEG("Leg"), WHEEL("Wheel"), NONE("None") }

/**
 * [colors] lists the colours the part comes in, first is the default; empty means it has one look.
 * [lights] marks attachments wired to the accessory port.
 */
enum class Accessory(
    val label: String,
    val lights: Boolean = false,
    val astromechOnly: Boolean = true,
    val colors: List<String> = emptyList(),
    /** The class its shapes carry in a body drawing; piece n of [pieces] carries "[cls]-n", counted from 1. */
    val cls: String? = null,
    /** The separate pieces it's made of, each of which can be a different colour. */
    val pieces: List<String> = emptyList(),
) {
    JETS("Jet attachments", lights = true),
    BLASTERS("Blaster attachments", lights = true),
    DETAIL("Body detail pieces", colors = listOf("red", "blue", "black"), cls = "detail", pieces = listOf("Upper piece", "Lower piece")),
    PANELS(
        "Accessory panels", colors = listOf("silver", "gold", "rosegold", "teal", "blue", "yellow", "purple"), cls = "panels",
        pieces = listOf("Left, tall", "Left, small", "Inner left", "Center", "Right"),
    ),
    STRIPS("A-LT accent strips", colors = listOf("red", "gray"), cls = "strips"),
    ARMS("C dome arms", colors = listOf("gray", "orange")),
    ANTENNA("C dome antenna"),
    EXTENDER("Body extender"),
    TOW_CABLE("Tow cable and crate"),
}

/** R-series utility tools. They sit on the body's tall front panels, three a side; [slot] counts in from the edge. */
enum class RTool(val label: String, val left: Boolean, val slot: Int) {
    ARTICULATED_ARM("Articulated arm", left = true, slot = 0),
    COMPUTER_TERMINAL("Computer terminal arm", left = true, slot = 1),
    POWER_CHARGE("Power charge arm", left = true, slot = 2),
    DATA_PROBE("Data probe", left = false, slot = 2),
    GRASPING_ARM("Grasping arm", left = false, slot = 1),
    UTILITY_SAW("Utility saw", left = false, slot = 0),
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
        Swatch("purple", "Purple", 0xFF7A4CB0),
        Swatch("red", "Red", 0xFFC8342A),
        Swatch("orange", "Orange", 0xFFE08A26),
        Swatch("amber", "Amber", 0xFFE9A030),
        Swatch("yellow", "Yellow", 0xFFE9CF52),
        Swatch("gold", "Gold", 0xFFC59F4C, metallic = true),
        Swatch("rosegold", "Rose gold", 0xFFC8948A, metallic = true),
        Swatch("clear", "Clear", 0xFFBFD4D8, clear = true),
    )
    private val byId = ALL.associateBy { it.id }
    private val HEX = Regex("#[0-9A-F]{6}")

    /** A colour mixed by hand is its own id: "#RRGGBB". */
    fun custom(id: String) = HEX.matches(id)
    fun custom(rgb: Int): String = "#%06X".format(rgb and 0xFFFFFF)

    /** Unknown ids fall back to white so an old or edited roster never breaks the drawing. */
    operator fun get(id: String): Swatch = byId[id]
        ?: if (custom(id)) Swatch(id, "Custom", 0xFF000000 or id.drop(1).toLong(16)) else ALL.first()
    fun known(id: String) = id in byId || custom(id)
}

/** Main colour and trim (stripes, panel detail) for one part. */
data class Paint(val main: String, val trim: String) {
    /** "Red and white", or "Clear over blue" for a clear top on a coloured base. */
    val words: String get() {
        val m = PartColors[main]; val t = PartColors[trim]
        return if (m.clear) "Clear over ${t.label.lowercase()}" else "${m.label} and ${t.label.lowercase()}"
    }
}

data class DroidBuild(
    val line: DroidLine = DroidLine.R,
    val domeStyle: DomeStyle = DomeStyle.R2,
    val dome: Paint = Paint("silver", "blue"),
    val bodyStyle: BodyStyle = BodyStyle.R,
    val body: Paint = Paint("white", "gray"),
    val legStyle: LegStyle = LegStyle.R,
    val legs: Paint = Paint("white", "blue"),
    val centerStyle: CenterStyle = CenterStyle.LEG,
    val center: Paint = Paint("white", "blue"),
    val accessories: Set<Accessory> = emptySet(),
    /** Colour of each fitted accessory that comes in more than one. */
    val accents: Map<Accessory, String> = emptyMap(),
    /** Pieces of an accessory painted differently from the rest of it, by class: "detail-2" to "blue". */
    val pieceColors: Map<String, String> = emptyMap(),
    /** Tools on an R body's front panels. */
    val tools: Set<RTool> = emptySet(),
) {
    /** An accessory takes the colours it's sold in, or one mixed by hand. */
    fun accent(a: Accessory): String = accents[a]?.takeIf { it in a.colors || PartColors.custom(it) } ?: a.colors.firstOrNull() ?: "gray"

    /** Colour of piece [n] (from 1) of an accessory: its own if it has one, else the accessory's. */
    fun pieceColor(a: Accessory, n: Int): String = pieceColors["${a.cls}-$n"]?.takeIf(PartColors::known) ?: accent(a)
    fun withPieceColor(a: Accessory, n: Int, color: String) = copy(pieceColors = pieceColors + ("${a.cls}-$n" to color))
    /** True when some piece of [a] differs from the rest. */
    fun mixed(a: Accessory) = a.pieces.indices.any { pieceColor(a, it + 1) != accent(a) }

    /** A new line starts from that line's stock parts; accessories that still fit stay on. */
    fun withLine(l: DroidLine): DroidBuild = defaultFor(l).copy(
        accessories = if (l.astromech) accessories else accessories.filterNot { it.astromechOnly }.toSet(),
        accents = accents,
        pieceColors = pieceColors,
        tools = if (l.astromech) tools else emptySet(),
    )

    fun toggle(t: RTool) = copy(tools = if (t in tools) tools - t else tools + t)
    /** Jets and blasters share the accessory port, so fitting one takes the other off. */
    fun toggle(a: Accessory) = copy(accessories = when {
        a in accessories -> accessories - a
        a in PORT -> accessories - PORT + a
        else -> accessories + a
    })
    /** One colour for the whole accessory: its pieces all take it. */
    fun withAccent(a: Accessory, color: String) =
        copy(accents = accents + (a to color), pieceColors = pieceColors.filterKeys { !it.startsWith("${a.cls}-") })

    companion object {
        fun defaultFor(l: DroidLine): DroidBuild = when (l) {
            DroidLine.R -> DroidBuild()
            DroidLine.C -> PartsCatalog.apply(DroidBuild(line = l), "dome-c-orange", "body-c-white", "legs-c-white")
            DroidLine.ALT -> PartsCatalog.apply(DroidBuild(line = l), "dome-alt-white", "body-alt-white", "legs-alt-white")
            DroidLine.BB -> PartsCatalog.apply(DroidBuild(line = l, centerStyle = CenterStyle.NONE), "dome-bb-round-white", "body-bb-hub-orange")
        }

        /** Attachments that plug into the accessory port: one at a time. */
        val PORT = setOf(Accessory.JETS, Accessory.BLASTERS)

        fun forPersonality(p: Int) = defaultFor(DroidLine.fromPersonality(p) ?: DroidLine.R)
    }
}

enum class Slot(val label: String) { DOME("Dome"), BODY("Body"), LEGS("Legs") }

/** One part off the conveyor: a shape in its factory colours. Leg sets bring their center piece. */
data class CatalogPart(
    val id: String,
    val slot: Slot,
    /** Series stamp, as the chart labels it: R2, R5, C, A-LT. */
    val series: String,
    val paint: Paint,
    val dome: DomeStyle = DomeStyle.R2,
    val body: BodyStyle = BodyStyle.R,
    val legs: LegStyle = LegStyle.R,
    val center: CenterStyle = CenterStyle.LEG,
    val centerPaint: Paint = paint,
) {
    val name: String get() = "$series ${(if (bb && slot == Slot.DOME) "head" else slot.label.lowercase())}, ${paint.words.lowercase()}"
    val bb: Boolean get() = when (slot) { Slot.DOME -> dome.bb; Slot.BODY -> body.bb; Slot.LEGS -> false }

    fun applyTo(b: DroidBuild): DroidBuild = when (slot) {
        Slot.DOME -> b.copy(domeStyle = dome, dome = paint)
        Slot.BODY -> b.copy(bodyStyle = body, body = paint)
        Slot.LEGS -> b.copy(legStyle = legs, legs = paint, centerStyle = center, center = centerPaint)
    }

    fun fitted(b: DroidBuild): Boolean = when (slot) {
        Slot.DOME -> b.domeStyle == dome && b.dome == paint
        Slot.BODY -> b.bodyStyle == body && b.body == paint
        Slot.LEGS -> b.legStyle == legs && b.legs == paint
    }
}

object PartsCatalog {
    private fun dome(id: String, series: String, s: DomeStyle, main: String, trim: String) =
        CatalogPart("dome-$id", Slot.DOME, series, Paint(main, trim), dome = s)
    private fun body(id: String, series: String, s: BodyStyle, main: String, trim: String) =
        CatalogPart("body-$id", Slot.BODY, series, Paint(main, trim), body = s)
    private fun legs(id: String, series: String, s: LegStyle, main: String, trim: String, center: CenterStyle, cMain: String = main, cTrim: String = trim) =
        CatalogPart("legs-$id", Slot.LEGS, series, Paint(main, trim), legs = s, center = center, centerPaint = Paint(cMain, cTrim))

    val ALL: List<CatalogPart> = listOf(
        dome("r2-black", "R2", DomeStyle.R2, "black", "gray"),
        dome("r2-red", "R2", DomeStyle.R2, "red", "white"),
        dome("r2-blue", "R2", DomeStyle.R2, "silver", "blue"),
        dome("r2-purple", "R2", DomeStyle.R2, "silver", "purple"),
        dome("r3-blue", "R3", DomeStyle.R3, "clear", "blue"),
        dome("r3-orange", "R3", DomeStyle.R3, "clear", "orange"),
        dome("r3-black", "R3", DomeStyle.R3, "clear", "black"),
        dome("r4-purple", "R4", DomeStyle.R4, "purple", "white"),
        dome("r4-orange", "R4", DomeStyle.R4, "white", "orange"),
        dome("r5-blue", "R5", DomeStyle.R5, "blue", "white"),
        dome("r5-white", "R5", DomeStyle.R5, "white", "gray"),
        dome("r5-black", "R5", DomeStyle.R5, "black", "gray"),
        dome("r0-black", "R0", DomeStyle.R0, "black", "orange"),
        dome("r0-white", "R0", DomeStyle.R0, "white", "black"),
        dome("r6-black", "R6", DomeStyle.R6, "black", "white"),
        dome("r6-red", "R6", DomeStyle.R6, "red", "white"),
        dome("r6-purple", "R6", DomeStyle.R6, "purple", "white"),
        dome("c-orange", "C", DomeStyle.C_FLAT, "orange", "yellow"),
        dome("c-black", "C", DomeStyle.C_FLAT, "black", "red"),
        dome("c-blue", "C", DomeStyle.C_FLAT, "blue", "gray"),
        dome("c-gray", "C", DomeStyle.C_ROUND, "gray", "yellow"),
        dome("alt-clear", "A-LT", DomeStyle.ALT, "clear", "black"),
        dome("alt-white", "A-LT", DomeStyle.ALT, "white", "red"),

        body("r-black", "R", BodyStyle.R, "black", "gray"),
        body("r-red", "R", BodyStyle.R, "red", "gray"),
        body("r-white", "R", BodyStyle.R, "white", "gray"),
        body("c-white", "C", BodyStyle.C, "white", "gray"),
        body("c-blue", "C", BodyStyle.C, "blue", "gray"),
        body("alt-white", "A-LT", BodyStyle.ALT, "white", "red"),
        body("alt-black", "A-LT", BodyStyle.ALT, "black", "gray"),

        legs("r-white", "R", LegStyle.R, "white", "blue", CenterStyle.LEG),
        legs("r-red", "R", LegStyle.R, "red", "gray", CenterStyle.LEG),
        legs("r-black", "R", LegStyle.R, "black", "gray", CenterStyle.LEG),
        legs("c-white", "C", LegStyle.C, "white", "yellow", CenterStyle.WHEEL, "gray", "black"),
        legs("c-blue", "C", LegStyle.C, "blue", "gray", CenterStyle.WHEEL, "gray", "black"),
        legs("alt-white", "A-LT", LegStyle.ALT, "white", "red", CenterStyle.NONE),
        legs("alt-black", "A-LT", LegStyle.ALT, "black", "gray", CenterStyle.NONE),

        // BB units: heads and body spheres, each drawn in its own colours
        dome("bb-round-white", "BB", DomeStyle.BB_ROUND, "white", "amber"),
        dome("bb-round-orange", "BB", DomeStyle.BB_ROUND, "orange", "silver"),
        dome("bb-round-black", "BB", DomeStyle.BB_ROUND, "black", "silver"),
        dome("bb-round-purple", "BB", DomeStyle.BB_ROUND, "purple", "white"),
        dome("bb-flat-black", "BB", DomeStyle.BB_FLAT, "black", "blue"),
        dome("bb-flat-purple", "BB", DomeStyle.BB_FLAT, "purple", "blue"),
        dome("bb-flat-white", "BB", DomeStyle.BB_FLAT, "white", "orange"),
        dome("bb-tall-blue", "BB", DomeStyle.BB_TALL, "blue", "black"),
        dome("bb-tall-white", "BB", DomeStyle.BB_TALL, "white", "gray"),
        dome("bb-tall-amber", "BB", DomeStyle.BB_TALL, "amber", "gray"),
        body("bb-hub-orange", "BB", BodyStyle.BB_HUB, "white", "orange"),
        body("bb-hub-purple", "BB", BodyStyle.BB_HUB, "purple", "white"),
        body("bb-hub-black", "BB", BodyStyle.BB_HUB, "black", "gray"),
        body("bb-rings-black", "BB", BodyStyle.BB_RINGS, "white", "black"),
        body("bb-rings-purple", "BB", BodyStyle.BB_RINGS, "white", "purple"),
        body("bb-rings-amber", "BB", BodyStyle.BB_RINGS, "white", "amber"),
        body("bb-wedge-orange", "BB", BodyStyle.BB_WEDGE, "orange", "black"),
        body("bb-plain-blue", "BB", BodyStyle.BB_PLAIN, "blue", "gray"),
        body("bb-cutaway-amber", "BB", BodyStyle.BB_CUTAWAY, "amber", "white"),
    )
    private val byId = ALL.associateBy { it.id }

    operator fun get(id: String): CatalogPart? = byId[id]
    fun of(slot: Slot) = ALL.filter { it.slot == slot }
    /** The parts of one slot that fit a line: BB parts for BB units, the rest for astromechs. */
    fun of(slot: Slot, line: DroidLine) = of(slot).filter { it.bb == !line.astromech }

    /** The catalog part in that slot of [b], or null when it's been painted by hand. */
    fun fitted(b: DroidBuild, slot: Slot): CatalogPart? = of(slot).firstOrNull { it.fitted(b) }

    fun apply(b: DroidBuild, vararg ids: String): DroidBuild = ids.fold(b) { acc, id -> byId.getValue(id).applyTo(acc) }
}

object BuildCodec {
    fun encode(b: DroidBuild): JSONObject = JSONObject().apply {
        put("line", b.line.name)
        put("domeStyle", b.domeStyle.name)
        put("dome", paint(b.dome))
        put("bodyStyle", b.bodyStyle.name)
        put("body", paint(b.body))
        put("legStyle", b.legStyle.name)
        put("legs", paint(b.legs))
        put("centerStyle", b.centerStyle.name)
        put("center", paint(b.center))
        put("accessories", JSONArray().apply { b.accessories.sortedBy { it.ordinal }.forEach { put(it.name) } })
        put("accents", JSONObject().apply { b.accents.toSortedMap(compareBy { it.ordinal }).forEach { (a, c) -> put(a.name, c) } })
        if (b.pieceColors.isNotEmpty()) put("pieces", JSONObject().apply { b.pieceColors.toSortedMap().forEach { (k, c) -> put(k, c) } })
        put("tools", JSONArray().apply { b.tools.sortedBy { it.ordinal }.forEach { put(it.name) } })
    }

    /** Missing or unknown fields fall back to the line's defaults; null only if it isn't an object at all. */
    fun decode(o: JSONObject?): DroidBuild? {
        if (o == null) return null
        val line = enumOr(o.optString("line"), DroidLine.R)
        val d = DroidBuild.defaultFor(line)
        // a BB unit takes BB parts only, an astromech none; earlier BB sheets had no shapes at all
        fun fits(bb: Boolean) = bb == !line.astromech
        val domeStyle = enumOr(o.optString("domeStyle"), d.domeStyle).takeIf { fits(it.bb) }
        val bodyStyle = enumOr(o.optString("bodyStyle"), d.bodyStyle).takeIf { fits(it.bb) }
        val accents = buildMap {
            o.optJSONObject("accents")?.let { a ->
                a.keys().forEach { k ->
                    val acc = Accessory.entries.firstOrNull { it.name == k }; val c = a.optString(k)
                    if (acc != null && (c in acc.colors || PartColors.custom(c))) put(acc, c)
                }
            }
        }
        val pieceKeys = Accessory.entries.flatMap { a -> a.pieces.indices.map { "${a.cls}-${it + 1}" } }
        val pieces = buildMap {
            o.optJSONObject("pieces")?.let { p -> p.keys().forEach { k -> val c = p.optString(k); if (k in pieceKeys && PartColors.known(c)) put(k, c) } }
        }
        return DroidBuild(
            line = line,
            domeStyle = domeStyle ?: d.domeStyle,
            dome = if (domeStyle == null) d.dome else paint(o.optJSONObject("dome"), d.dome),
            bodyStyle = bodyStyle ?: d.bodyStyle,
            body = if (bodyStyle == null) d.body else paint(o.optJSONObject("body"), d.body),
            legStyle = enumOr(o.optString("legStyle"), d.legStyle),
            legs = paint(o.optJSONObject("legs"), d.legs),
            centerStyle = enumOr(o.optString("centerStyle"), d.centerStyle),
            center = paint(o.optJSONObject("center"), d.center),
            accessories = o.optJSONArray("accessories")?.let { arr ->
                (0 until arr.length()).mapNotNull { i -> Accessory.entries.firstOrNull { it.name == arr.optString(i) } }.toSet()
                    // older builds could have both in the port; keep the jets
                    .let { s -> if (s.containsAll(DroidBuild.PORT)) s - Accessory.BLASTERS else s }
            } ?: emptySet(),
            accents = accents,
            pieceColors = pieces,
            tools = o.optJSONArray("tools")?.let { arr ->
                (0 until arr.length()).mapNotNull { i -> RTool.entries.firstOrNull { it.name == arr.optString(i) } }.toSet()
            } ?: emptySet(),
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

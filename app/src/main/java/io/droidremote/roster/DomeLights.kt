package io.droidremote.roster

import io.droidremote.protocol.RUnitLed
import org.json.JSONObject

/*
 * Which dome lights each dome shell shows, and where. Every dome seems to sit over the same light board,
 * with the shell's openings deciding what shows through, and no one has published a map per dome.
 * So the owner finds out with the light check (Lights tab), and the answer is kept per dome shape.
 */

/** Where on the dome a light shows, as the owner saw it during the check. */
enum class LightSpot(val label: String) { LEFT("Left"), MID("Middle"), RIGHT("Right"), NONE("Not visible") }

/** The three dome light bits, in the order the check tests them. */
val DOME_LIGHT_BITS = listOf(RUnitLed.HEAD_LEFT, RUnitLed.HEAD_MIDDLE, RUnitLed.HEAD_RIGHT)

object DomeLights {
    /** Before a check: each bit where its name says, except the A-LT, whose dome has no right light. */
    fun defaults(s: DomeStyle): Map<Int, LightSpot> = mapOf(
        RUnitLed.HEAD_LEFT to LightSpot.LEFT,
        RUnitLed.HEAD_MIDDLE to LightSpot.MID,
        RUnitLed.HEAD_RIGHT to if (s == DomeStyle.ALT) LightSpot.NONE else LightSpot.RIGHT,
    )

    /** What a dome shows: the owner's check if there is one, else the defaults. */
    fun spots(s: DomeStyle, checked: Map<DomeStyle, Map<Int, LightSpot>>): Map<Int, LightSpot> =
        checked[s]?.let { c -> defaults(s) + c } ?: defaults(s)

    fun encode(m: Map<DomeStyle, Map<Int, LightSpot>>): String = JSONObject().apply {
        m.forEach { (style, spots) -> put(style.name, JSONObject().apply { spots.forEach { (bit, spot) -> put(bit.toString(), spot.name) } }) }
    }.toString()

    /** Bad or unknown entries are dropped, so a broken pref falls back to the defaults. */
    fun decode(json: String?): Map<DomeStyle, Map<Int, LightSpot>> {
        if (json.isNullOrBlank()) return emptyMap()
        return runCatching {
            val o = JSONObject(json)
            o.keys().asSequence().mapNotNull { k ->
                val style = DomeStyle.entries.firstOrNull { it.name == k } ?: return@mapNotNull null
                val inner = o.optJSONObject(k) ?: return@mapNotNull null
                val spots = inner.keys().asSequence().mapNotNull { b ->
                    val bit = b.toIntOrNull()?.takeIf { it in DOME_LIGHT_BITS } ?: return@mapNotNull null
                    val spot = LightSpot.entries.firstOrNull { it.name == inner.optString(b) } ?: return@mapNotNull null
                    bit to spot
                }.toMap()
                if (spots.isEmpty()) null else style to spots
            }.toMap()
        }.getOrDefault(emptyMap())
    }
}

package io.droidremote.roster

import org.json.JSONArray
import org.json.JSONObject

/**
 * Tracks heard to play nothing, per personality chip. A chip holds 12 audio groups, and how many tracks each
 * group has varies from chip to chip; nobody has published the counts. Asking for a track a chip doesn't have
 * does nothing, and the droid doesn't say so. So the owner marks the silent ones, and every droid with that
 * chip shares the marks.
 */
data class SilentTracks(val byChip: Map<Int, Set<Track>> = emptyMap()) {
    data class Track(val group: Int, val track: Int)

    fun of(chip: Int): Set<Track> = byChip[chip].orEmpty()

    fun isSilent(chip: Int, group: Int, track: Int) = Track(group, track) in of(chip)

    fun toggle(chip: Int, group: Int, track: Int): SilentTracks {
        val t = Track(group, track)
        val now = of(chip).let { if (t in it) it - t else it + t }
        return SilentTracks(if (now.isEmpty()) byChip - chip else byChip + (chip to now))
    }

    fun encode(): String = JSONObject().apply {
        byChip.toSortedMap().forEach { (chip, tracks) ->
            put(chip.toString(), JSONArray().apply { tracks.sortedWith(compareBy({ it.group }, { it.track })).forEach { put("${it.group}:${it.track}") } })
        }
    }.toString()

    companion object {
        /** Anything unreadable comes back empty, so a bad save never breaks the Sound tab. */
        fun decode(s: String?): SilentTracks {
            if (s.isNullOrBlank()) return SilentTracks()
            val o = runCatching { JSONObject(s) }.getOrNull() ?: return SilentTracks()
            val map = buildMap {
                o.keys().forEach { k ->
                    val chip = k.toIntOrNull() ?: return@forEach
                    val arr = o.optJSONArray(k) ?: return@forEach
                    val set = (0 until arr.length()).mapNotNull { i ->
                        val parts = arr.optString(i).split(':')
                        val g = parts.getOrNull(0)?.toIntOrNull(); val t = parts.getOrNull(1)?.toIntOrNull()
                        if (g != null && t != null) Track(g, t) else null
                    }.toSet()
                    if (set.isNotEmpty()) put(chip, set)
                }
            }
            return SilentTracks(map)
        }
    }
}

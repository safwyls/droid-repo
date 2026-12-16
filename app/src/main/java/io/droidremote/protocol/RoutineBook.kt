package io.droidremote.protocol

import org.json.JSONArray
import org.json.JSONObject

/** A routine the owner wrote and saved. */
data class SavedRoutine(val name: String, val text: String)

/**
 * The routines on hand: the presets that ship with the app, which can't be changed, then the owner's own.
 * Names are unique across both, ignoring case and surrounding spaces.
 */
data class RoutineBook(val saved: List<SavedRoutine> = emptyList()) {
    /** Presets first, then the owner's, in the order they were saved. */
    val all: List<SavedRoutine> get() = PRESET_ROUTINES.map { (n, t) -> SavedRoutine(n, t) } + saved

    fun isPreset(name: String) = PRESET_ROUTINES.keys.any { it.equals(name.trim(), ignoreCase = true) }

    fun find(name: String): SavedRoutine? = all.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }

    /**
     * Why [name] can't be saved over [replacing] (the routine being edited, if it's the owner's), or null if
     * it can.
     */
    fun nameProblem(name: String, replacing: String? = null): String? {
        val n = name.trim()
        return when {
            n.isEmpty() -> "Give it a name."
            n.length > MAX_NAME -> "Keep the name under $MAX_NAME characters."
            isPreset(n) -> "That's a preset's name."
            saved.any { it.name.equals(n, ignoreCase = true) && !it.name.equals(replacing?.trim(), ignoreCase = true) } -> "You already have a routine with that name."
            else -> null
        }
    }

    /**
     * Save [text] as [name]. With [replacing] (one of the owner's routines) it's updated in place, renamed if the
     * name changed; otherwise it's added at the end. Call [nameProblem] first: a bad name is refused here.
     */
    fun save(name: String, text: String, replacing: String? = null): RoutineBook {
        require(nameProblem(name, replacing) == null) { nameProblem(name, replacing)!! }
        val r = SavedRoutine(name.trim(), text)
        val i = replacing?.let { old -> saved.indexOfFirst { it.name.equals(old.trim(), ignoreCase = true) } } ?: -1
        return RoutineBook(if (i >= 0) saved.toMutableList().also { it[i] = r } else saved + r)
    }

    fun delete(name: String) = RoutineBook(saved.filterNot { it.name.equals(name.trim(), ignoreCase = true) })

    /** [base], or the first of "base 2", "base 3"… that's free. */
    fun freeName(base: String): String {
        val b = base.trim().ifEmpty { "My routine" }.take(MAX_NAME - 3)
        if (nameProblem(b) == null) return b
        return (2..999).map { "$b $it" }.first { nameProblem(it) == null }
    }

    fun encode(): String = JSONArray().apply {
        saved.forEach { put(JSONObject().put("name", it.name).put("text", it.text)) }
    }.toString()

    companion object {
        const val MAX_NAME = 40

        /** Anything unreadable is skipped, so one bad entry never loses the rest. */
        fun decode(s: String?): RoutineBook {
            val arr = runCatching { JSONArray(s ?: return RoutineBook()) }.getOrNull() ?: return RoutineBook()
            var book = RoutineBook()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("name"); val text = o.optString("text")
                if (book.nameProblem(name) == null) book = book.save(name, text)
            }
            return book
        }
    }
}

/**
 * The routine open in the editor. [source] is the routine it was opened from (null for a new one). Opening a
 * preset gives a copy to save under a new name: presets stay as they ship.
 */
data class RoutineDraft(val name: String, val text: String, val source: String? = null) {
    /** The owner's routine this draft saves over, if it came from one. */
    fun replacing(book: RoutineBook): String? = source?.takeUnless { book.isPreset(it) }

    /** Differs from what it was opened from (a new routine is unsaved until saved). */
    fun dirty(book: RoutineBook): Boolean {
        val from = source?.let(book::find) ?: return true
        return from.text != text || (!book.isPreset(from.name) && from.name != name.trim())
    }

    fun nameProblem(book: RoutineBook) = book.nameProblem(name, replacing(book))

    companion object {
        fun open(book: RoutineBook, name: String): RoutineDraft? {
            val r = book.find(name) ?: return null
            return if (book.isPreset(r.name)) RoutineDraft(book.freeName("${r.name} (mine)"), r.text, r.name)
            else RoutineDraft(r.name, r.text, r.name)
        }

        fun new(book: RoutineBook) = RoutineDraft(book.freeName("My routine"), "# your routine\n", null)
    }
}

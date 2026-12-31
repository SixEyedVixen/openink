package io.github.parthkinkar.openink.ui

import org.json.JSONArray
import org.json.JSONObject

internal enum class BarPlace { BAR, MENU, HIDDEN }

/** Which buttons are on a bar, which in its ⋯ menu and which are hidden, by id and in order. */
internal data class BarLayout(val bar: List<String>, val menu: List<String>, val hidden: List<String> = emptyList()) {
    fun of(place: BarPlace) = when (place) { BarPlace.BAR -> bar; BarPlace.MENU -> menu; BarPlace.HIDDEN -> hidden }

    fun placeOf(id: String): BarPlace? = BarPlace.entries.firstOrNull { id in of(it) }

    /** [id] taken to [to], just before [before] or else at the end. */
    fun moved(id: String, to: BarPlace, before: String? = null): BarLayout {
        if (before == id) return this
        fun list(place: BarPlace): List<String> {
            val rest = of(place) - id
            if (place != to) return rest
            val at = rest.indexOf(before).takeIf { it >= 0 } ?: rest.size
            return rest.take(at) + id + rest.drop(at)
        }
        return BarLayout(list(BarPlace.BAR), list(BarPlace.MENU), list(BarPlace.HIDDEN))
    }

    /** This layout for the buttons there are now ([all], as they are to begin with): new ones where they belong, those that are gone left out. */
    fun completed(all: BarLayout): BarLayout {
        val known = (all.bar + all.menu + all.hidden).toSet()
        val placed = HashSet<String>()
        fun keep(ids: List<String>) = ids.filter { it in known && placed.add(it) }
        val b = keep(bar); val m = keep(menu); val h = keep(hidden)
        fun new(ids: List<String>) = ids.filter { it !in placed }
        return BarLayout(b + new(all.bar), m + new(all.menu), h + new(all.hidden))
    }

    fun toJson(): JSONObject = JSONObject().put("bar", JSONArray(bar)).put("menu", JSONArray(menu)).put("hidden", JSONArray(hidden))

    companion object {
        fun read(o: JSONObject?): BarLayout? {
            if (o == null) return null
            fun list(name: String) = o.optJSONArray(name)?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()
            return BarLayout(list("bar"), list("menu"), list("hidden"))
        }
    }
}

/** How the user arranged a bar (null = as it comes), and what to do when they change it. */
internal class BarSaved(val layout: BarLayout?, val onLayout: (BarLayout?) -> Unit)

/** The place in the row for something dropped at [x]: the id it goes before, or null for the end. [spots]: each button's middle. */
internal fun dropBefore(x: Float, spots: List<Pair<String, Float>>): String? = spots.firstOrNull { it.second > x }?.first

package io.github.parthkinkar.openink.ui

import io.github.parthkinkar.openink.canvas.EraserSize
import io.github.parthkinkar.openink.model.TargetType
import io.github.parthkinkar.openink.settings.ToolId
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

    /**
     * The toolbar's arrangement as Settings has its tools: [hidden] ones hidden, and those on the bar in
     * the [order] given there. Undo and Redo aren't in Settings; they stay where they were put.
     */
    fun withTools(order: List<String>, hidden: Set<String>): BarLayout {
        var l = this
        for (t in order) {
            val at = l.placeOf(t)
            if (t in hidden) { if (at != BarPlace.HIDDEN) l = l.moved(t, BarPlace.HIDDEN) }
            else if (at == null || at == BarPlace.HIDDEN) l = l.moved(t, BarPlace.BAR)
        }
        val known = order.toSet()
        val sorted = order.filter { it in l.bar }.iterator()
        return l.copy(bar = l.bar.map { if (it in known) sorted.next() else it })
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

/** True where a line belongs before the button: a new group starts there. None at all once the groups are mixed up. */
internal fun groupStarts(groups: List<Int>): List<Boolean> {
    val starts = groups.indices.map { it > 0 && groups[it] != groups[it - 1] }
    return if (starts.count { it } + 1 > groups.toSet().size) groups.map { false } else starts
}

/** The place in the row for something dropped at [x], or in the column at that height: the id it goes before, or null for the end. [spots]: each button's middle. */
internal fun dropBefore(x: Float, spots: List<Pair<String, Float>>): String? = spots.firstOrNull { it.second > x }?.first

/** The kinds of things among the buttons of a bar. */
internal val KindIds = TargetType.entries.map { it.name }

/** Where the buttons are until the user moves them. */
internal val LeftBarStandard = BarLayout(listOf("stylus", "pages", "search", "summarize", "settings", "switch"), emptyList())
internal val RightBarStandard = BarLayout(
    listOf("focus", "record", "night", "view"),
    listOf("split", "hidenotes", "marks", "tasks", "related", "layers", "export", "original", "template", "savetemplate", "fold", "unfold", "clear", "deletepage"),
)
internal val ToolBarStandard = BarLayout(listOf("undo", "redo") + ToolId.entries.map { it.name }, emptyList())

/** Where the buttons of these two bars are until the user moves them: the kinds of things are behind ⋯, which shows when they aren't the usual ones. */
internal val EraserBarStandard = BarLayout(listOf("mode") + EraserSize.entries.map { it.name } + listOf("ink", "highlighter"), KindIds)
internal val LassoBarStandard = BarLayout(listOf("mode", "touch", "locked", "shot", "paste"), KindIds)

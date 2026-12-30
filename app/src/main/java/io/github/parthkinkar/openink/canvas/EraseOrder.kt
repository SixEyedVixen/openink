package io.github.parthkinkar.openink.canvas

import io.github.parthkinkar.openink.model.Element

/**
 * Where the objects of each region lay before an eraser swipe, so undo puts what was erased back in
 * its place among the others (under or over them). [note] must be called before the first change.
 */
internal class EraseOrder {
    private val before = HashMap<String, Map<String, Int>>()

    fun note(key: String, elements: List<Element>) {
        if (key !in before) before[key] = elements.withIndex().associate { (i, e) -> e.id to i }
    }

    /** What went, from the bottom up: put back in this order at [positions], each lands where it was. */
    fun sorted(key: String, removed: List<Element>): List<Element> {
        val at = before[key] ?: return removed
        return removed.sortedBy { at[it.id] ?: Int.MAX_VALUE }
    }

    fun positions(key: String, removed: List<Element>): Map<String, Int> {
        val at = before[key] ?: return emptyMap()
        return removed.mapNotNull { e -> at[e.id]?.let { e.id to it } }.toMap()
    }

    fun clear() = before.clear()

    companion object {
        /** Where [added] lie in [now], with the lowest first. */
        fun after(now: List<Element>, added: List<Element>): Pair<List<Element>, Map<String, Int>> {
            val at = now.withIndex().associate { (i, e) -> e.id to i }
            return added.sortedBy { at[it.id] ?: Int.MAX_VALUE } to added.mapNotNull { e -> at[e.id]?.let { e.id to it } }.toMap()
        }
    }
}

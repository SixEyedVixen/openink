package io.github.parthkinkar.openink

import io.github.parthkinkar.openink.ui.BarLayout
import io.github.parthkinkar.openink.ui.BarPlace
import io.github.parthkinkar.openink.ui.SelectionBarStandard
import io.github.parthkinkar.openink.ui.ShapeBarStandard
import io.github.parthkinkar.openink.ui.dropBefore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BarLayoutTest {
    private val l = BarLayout(listOf("a", "b", "c"), listOf("x", "y"))

    @Test fun `a button moves between the bar, the menu and what's hidden`() {
        assertEquals(BarLayout(listOf("a", "y", "b", "c"), listOf("x")), l.moved("y", BarPlace.BAR, before = "b"))
        assertEquals(BarLayout(listOf("a", "b", "c", "x"), listOf("y")), l.moved("x", BarPlace.BAR))
        assertEquals(BarLayout(listOf("b", "c"), listOf("x", "y", "a")), l.moved("a", BarPlace.MENU))
        val hidden = l.moved("b", BarPlace.HIDDEN)
        assertEquals(BarLayout(listOf("a", "c"), listOf("x", "y"), listOf("b")), hidden)
        assertEquals(BarPlace.HIDDEN, hidden.placeOf("b"))
        assertEquals(BarLayout(listOf("a", "c"), listOf("x", "y", "b")), hidden.moved("b", BarPlace.MENU))
    }

    @Test fun `within the bar it changes places`() {
        assertEquals(listOf("c", "a", "b"), l.moved("c", BarPlace.BAR, before = "a").bar)
        assertEquals(listOf("b", "c", "a"), l.moved("a", BarPlace.BAR).bar)
        assertEquals(l, l.moved("b", BarPlace.BAR, before = "b"))
        assertEquals("a place that's gone is the end", listOf("b", "c", "a"), l.moved("a", BarPlace.BAR, before = "?").bar)
    }

    @Test fun `new buttons show up and old ones go away`() {
        val saved = BarLayout(listOf("x", "a", "gone"), listOf("b", "a"), listOf("y"))
        assertEquals(BarLayout(listOf("x", "a", "c"), listOf("b", "new"), listOf("y")), saved.completed(BarLayout(listOf("a", "b", "c"), listOf("x", "y", "new"))))
    }

    @Test fun `it survives a restart`() {
        val arranged = SelectionBarStandard.moved("lock", BarPlace.BAR, before = "copy").moved("colour", BarPlace.MENU).moved("shot", BarPlace.HIDDEN)
        assertEquals(arranged, BarLayout.read(JSONObject(arranged.toJson().toString()))?.completed(SelectionBarStandard))
        assertNull(BarLayout.read(null))
    }

    @Test fun `every button is in one place`() {
        for (s in listOf(SelectionBarStandard, ShapeBarStandard)) (s.bar + s.menu + s.hidden).let { assertEquals(it.size, it.toSet().size) }
    }

    @Test fun `dropped before the first button whose middle is further on`() {
        val spots = listOf("a" to 10f, "b" to 30f)
        assertEquals("a", dropBefore(5f, spots)); assertEquals("b", dropBefore(10f, spots)); assertNull(dropBefore(31f, spots))
    }
}

package io.github.parthkinkar.openink

import io.github.parthkinkar.openink.canvas.LineStyle
import io.github.parthkinkar.openink.canvas.ShapeHandles
import io.github.parthkinkar.openink.canvas.ShapeOutlines
import io.github.parthkinkar.openink.canvas.ShapeMemory
import io.github.parthkinkar.openink.canvas.ShapeStyle
import io.github.parthkinkar.openink.canvas.ShapeStyles
import io.github.parthkinkar.openink.model.ShapeKind
import io.github.parthkinkar.openink.ui.MAX_PINS
import io.github.parthkinkar.openink.ui.ShapePages
import io.github.parthkinkar.openink.ui.moved
import io.github.parthkinkar.openink.ui.pinned
import io.github.parthkinkar.openink.ui.placeAfter
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** The look every kind of shape remembers, and the shapes on the bar. */
class ShapeStyleTest {
    private val teal20 = 0x3312B886
    private val white = 0xFFFFFFFF.toInt()
    private val blue = 0xFF1C7ED6.toInt()

    /** What the settings do: from the look now to another. */
    private fun ShapeStyles.set(kind: ShapeKind, change: (ShapeStyle) -> ShapeStyle) = changed(kind, of(kind), change(of(kind)))

    private val all = ShapeStyles(memory = ShapeMemory.ALL)

    private val set = all
        .set(ShapeKind.RECTANGLE) { it.copy(strokeArgb = white, fillArgb = teal20, cornerRadius = 12f) }
        .set(ShapeKind.AXES_2D) { it.copy(strokeArgb = blue, strokeWidth = 10f, origin = 0.2f) }

    @Test fun everyRectangleIsDrawnLikeTheLast() {
        repeat(3) { n ->
            val e = set.of(ShapeKind.RECTANGLE).shape(ShapeKind.RECTANGLE, "r$n", 100f + n, 50f, 80f, 40f)
            assertEquals(white, e.strokeArgb); assertEquals(teal20, e.fillArgb); assertEquals(12f, e.cornerRadius, 0f); assertEquals(2f, e.strokeWidth, 0f)
        }
    }

    @Test fun kindsDontChangeEachOther() {
        val axes = set.of(ShapeKind.AXES_2D)
        assertEquals(blue, axes.strokeArgb); assertEquals(10f, axes.strokeWidth, 0f); assertNull(axes.fillArgb); assertEquals(0f, axes.cornerRadius, 0f)
        val rect = set.of(ShapeKind.RECTANGLE)
        assertEquals(2f, rect.strokeWidth, 0f); assertEquals(ShapeStyle.MIDDLE, rect.origin, 0f)
        assertEquals("a kind that was never changed", ShapeStyle(), set.of(ShapeKind.ELLIPSE))
    }

    @Test fun keptAcrossRestarts() {
        assertEquals(set, ShapeStyles.read(JSONObject(set.toJson().toString()), ShapeStyle()))
        val old = ShapeStyle(strokeArgb = blue, strokeWidth = 5f, lineStyle = LineStyle.DASHED)
        assertEquals("from before kinds had their own look", old, ShapeStyles.read(null, old).of(ShapeKind.STAR))
    }

    @Test fun restylingAPlacedShapeIsRemembered() {
        val e = ShapeStyle().shape(ShapeKind.ELLIPSE, "e", 0f, 0f, 60f, 60f)
        val after = all.learned(e, e.copy(fillArgb = teal20, lineStyle = "DOTTED"))
        assertEquals(teal20, after.of(ShapeKind.ELLIPSE).fillArgb); assertEquals(LineStyle.DOTTED, after.of(ShapeKind.ELLIPSE).lineStyle)
        assertEquals(ShapeStyle(), after.of(ShapeKind.RECTANGLE))
        val pen = e.copy(byPen = true)
        assertEquals("not from one drawn with the pen", all, all.learned(pen, pen.copy(fillArgb = teal20)))
    }

    @Test fun nothingIsRememberedUnlessAskedTo() {
        assertEquals(ShapeMemory.OFF, ShapeStyles().memory)
        val e = ShapeStyle().shape(ShapeKind.RECTANGLE, "e", 0f, 0f, 60f, 60f)
        assertEquals("a placed shape doesn't change the next ones", ShapeStyles(), ShapeStyles().learned(e, e.copy(fillArgb = teal20, strokeArgb = blue)))
        // Chosen before drawing: for the next shape, whichever kind that is, and then gone.
        val chosen = ShapeStyles().set(ShapeKind.RECTANGLE) { it.copy(fillArgb = teal20, strokeArgb = 0x801C7ED6.toInt()) }
        assertEquals(teal20, chosen.of(ShapeKind.RECTANGLE).fillArgb); assertEquals(teal20, chosen.of(ShapeKind.ELLIPSE).fillArgb)
        assertEquals(0x801C7ED6.toInt(), chosen.of(ShapeKind.RECTANGLE).strokeArgb)
        val after = chosen.drawn(ShapeKind.RECTANGLE)
        assertNull(after.of(ShapeKind.RECTANGLE).fillArgb); assertNull(after.of(ShapeKind.ELLIPSE).fillArgb)
        assertEquals("the line stays as chosen, like a pen's, but not see-through", blue, after.of(ShapeKind.STAR).strokeArgb)
        assertEquals("nor after a restart", after, ShapeStyles.read(JSONObject(chosen.toJson().toString()), ShapeStyle()))
    }

    @Test fun changingAPlacedShapeIsForThatOne() {
        val e = ShapeStyle(strokeArgb = white, fillArgb = teal20).shape(ShapeKind.RECTANGLE, "e", 0f, 0f, 60f, 60f)
        val styles = ShapeStyles()
        val shown = styles.shown(e)
        assertEquals("the bar shows the shape's own look", white, shown.strokeArgb); assertEquals(teal20, shown.fillArgb)
        val bare = styles.changed(ShapeKind.RECTANGLE, shown, shown.copy(fillArgb = null), placed = true)
        assertEquals("its fill can be taken away", styles, bare)
        assertNull(shown.copy(fillArgb = null).restyled(e, shown).fillArgb)
        val pale = styles.changed(ShapeKind.RECTANGLE, shown, shown.copy(strokeArgb = 0x40FFFFFF, fillArgb = blue), placed = true)
        assertEquals("neither the opacity nor the fill is for the next one", styles, pale)
        val thick = styles.changed(ShapeKind.RECTANGLE, shown, shown.copy(strokeWidth = 9f), placed = true)
        assertEquals("a line width picked on the bar is", 9f, thick.of(ShapeKind.LINE).strokeWidth, 0f)
    }

    @Test fun onlyPinnedShapesRemember() {
        val some = ShapeStyles(memory = ShapeMemory.PINNED, pins = listOf(ShapeKind.RECTANGLE))
            .set(ShapeKind.RECTANGLE) { it.copy(strokeArgb = blue, fillArgb = teal20) }.drawn(ShapeKind.RECTANGLE)
        assertEquals(teal20, some.of(ShapeKind.RECTANGLE).fillArgb); assertEquals(blue, some.of(ShapeKind.RECTANGLE).strokeArgb)
        assertEquals("the others don't", ShapeStyle(), some.of(ShapeKind.ELLIPSE))
        assertNull(some.set(ShapeKind.ELLIPSE) { it.copy(fillArgb = teal20) }.drawn(ShapeKind.ELLIPSE).of(ShapeKind.ELLIPSE).fillArgb)
        assertNull("taken off the bar", some.copy(pins = listOf(ShapeKind.LINE)).of(ShapeKind.RECTANGLE).fillArgb)
        assertEquals(some, ShapeStyles.read(JSONObject(some.toJson().toString()), ShapeStyle()))
        assertEquals("switched off and on again", some, some.copy(memory = ShapeMemory.OFF).copy(memory = ShapeMemory.PINNED))
    }

    @Test fun roundingAndAxesBelongToTheirKind() {
        val s = ShapeStyles().set(ShapeKind.RECTANGLE) { it.copy(cornerRadius = 12f) }.set(ShapeKind.AXES_2D) { it.copy(origin = 0.2f, allRays = false) }.drawn(ShapeKind.RECTANGLE)
        assertEquals(12f, s.of(ShapeKind.RECTANGLE).cornerRadius, 0f); assertEquals(0.2f, s.of(ShapeKind.AXES_2D).origin, 0f)
        assertEquals(false, s.of(ShapeKind.AXES_2D).allRays); assertEquals(ShapeStyle(), s.of(ShapeKind.ELLIPSE))
    }

    @Test fun onlyShapesWithAnInsideAreFilled() {
        val filled = ShapeStyle(fillArgb = teal20, cornerRadius = 9f)
        for (k in ShapeKind.entries) {
            val e = filled.shape(k, "k", 0f, 0f, 80f, 60f)
            assertEquals("$k", if (ShapeOutlines.fillable(k)) teal20 else null, e.fillArgb); assertEquals("$k", if (k == ShapeKind.RECTANGLE) 9f else 0f, e.cornerRadius, 0f)
        }
        val line = ShapeStyle().shape(ShapeKind.LINE, "l", 0f, 0f, 80f, 12f)
        assertNull(filled.restyled(line, ShapeStyle()).fillArgb)
    }

    @Test fun theOriginMovesAlongTheFrame() {
        for (k in listOf(ShapeKind.AXES, ShapeKind.AXES_2D)) {
            assertEquals("as before in the middle", ShapeStyle().shape(k, "a", 100f, 100f, 80f, 60f).points, emptyList<Float>())
            for (at in listOf(0f, 0.1f, 0.3f, 0.7f, 0.9f, 1f)) for (all in listOf(true, false)) {
                val e = ShapeStyle(origin = at, allRays = all).shape(k, "a", 100f, 100f, 80f, 60f)
                val lines = ShapeOutlines.of(e).filter { !it.hidden }.flatMap { it.parts.flatten() }.map { ShapeHandles.placed(e, it.x, it.y) }
                // Arrow heads stand out a little beside a ray on the edge.
                assertTrue("$k $at $all ${lines.minOf { it.x }} ${lines.maxOf { it.x }} ${lines.minOf { it.y }} ${lines.maxOf { it.y }}", lines.isNotEmpty() && lines.all { it.x in 54f..146f && it.y in 64f..136f })
            }
        }
        val low = ShapeStyle(origin = 0.2f).rays(ShapeKind.AXES_2D).first()
        val high = ShapeStyle(origin = 0.8f).rays(ShapeKind.AXES_2D).first()
        assertTrue("up and to the right", high.x > low.x && high.y < low.y)
        assertFalse("one quadrant starts in its corner", ShapeStyle(allRays = false).originMoves(ShapeKind.AXES_2D))
    }

    @Test fun pinsAndTheirOrder() {
        val pins = listOf(ShapeKind.AXES, ShapeKind.LINE, ShapeKind.RECTANGLE)
        assertEquals(pins + ShapeKind.STAR, pinned(pins, ShapeKind.STAR)); assertEquals(pins - ShapeKind.LINE, pinned(pins, ShapeKind.LINE))
        assertEquals("the last one stays", listOf(ShapeKind.LINE), pinned(listOf(ShapeKind.LINE), ShapeKind.LINE))
        val full = ShapeKind.entries.take(MAX_PINS)
        assertEquals(full, pinned(full, ShapeKind.entries[MAX_PINS]))
        assertEquals("every shape is on one page", ShapeKind.entries.toSet(), ShapePages.flatMap { it.second }.toSet())
        assertEquals(ShapeKind.entries.size, ShapePages.sumOf { it.second.size })

        assertEquals(listOf("b", "c", "a"), moved(listOf("a", "b", "c"), 0, 2)); assertEquals(listOf("c", "a", "b"), moved(listOf("a", "b", "c"), 2, 0))
        assertEquals(listOf("a"), moved(listOf("a"), 0, 5))
        assertEquals(2, placeAfter(0, 70f, 34f, 4)); assertEquals(0, placeAfter(2, -500f, 34f, 4)); assertEquals(3, placeAfter(2, 500f, 34f, 4)); assertEquals(1, placeAfter(1, 12f, 34f, 4))
        assertEquals("not laid out yet", 1, placeAfter(1, 50f, 0f, 4))
    }

    @Test fun aShapeWithoutABorderIsOnlyItsFill() {
        val start = ShapeStyles()
        val red = 0xFFFF0000.toInt()
        val from = start.of(ShapeKind.RECTANGLE)
        val filled = from.coloured { withFill(red) }
        val bare = filled.coloured { withStroke(null) }
        assertEquals(0, bare.strokeArgb ushr 24); assertEquals(red, bare.fillArgb)
        val next = start.changed(ShapeKind.RECTANGLE, from, bare)
        assertEquals(bare, next.of(ShapeKind.RECTANGLE))
        assertTrue(ShapeOutlines.borderless(next.of(ShapeKind.RECTANGLE).shape(ShapeKind.RECTANGLE, "s", 0f, 0f, 40f, 30f)))
        // A line has nothing but its line, so it's never drawn without one.
        assertEquals(from.strokeArgb, next.of(ShapeKind.LINE).shape(ShapeKind.LINE, "l", 0f, 0f, 40f, 12f).strokeArgb)
        // Without memory the next one starts with a border again.
        assertEquals(from, next.drawn(ShapeKind.RECTANGLE).of(ShapeKind.RECTANGLE))
        // Taking the fill away brings the border back, and no border without a fill takes the colour as the fill.
        assertEquals(from.strokeArgb, bare.coloured { withFill(null) }.strokeArgb)
        assertEquals(from.strokeArgb, from.coloured { withStroke(null) }.fillArgb)
    }
}

package io.github.parthkinkar.openink

import io.github.parthkinkar.openink.canvas.LineStyle
import io.github.parthkinkar.openink.canvas.ShapeHandles
import io.github.parthkinkar.openink.canvas.ShapeOutlines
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

    private val set = ShapeStyles()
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
        val after = ShapeStyles().learned(e, e.copy(fillArgb = teal20, lineStyle = "DOTTED"))
        assertEquals(teal20, after.of(ShapeKind.ELLIPSE).fillArgb); assertEquals(LineStyle.DOTTED, after.of(ShapeKind.ELLIPSE).lineStyle)
        assertEquals(ShapeStyle(), after.of(ShapeKind.RECTANGLE))
        val pen = e.copy(byPen = true)
        assertEquals("not from one drawn with the pen", ShapeStyles(), ShapeStyles().learned(pen, pen.copy(fillArgb = teal20)))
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
}

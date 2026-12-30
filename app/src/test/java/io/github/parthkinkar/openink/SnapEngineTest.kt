package io.github.parthkinkar.openink

import io.github.parthkinkar.openink.canvas.AngleSnap
import io.github.parthkinkar.openink.canvas.ShapePoint
import io.github.parthkinkar.openink.canvas.SnapEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/** Lining shapes up with each other, squares, and lines at 45° steps. */
class SnapEngineTest {
    private val box = SnapEngine.ofBox(100f, 100f, 200f, 160f)
    private fun one(x: Float, y: Float) = listOf(ShapePoint(x, y))

    @Test fun linesUpWithSidesAndMiddles() {
        val s = SnapEngine(box).snap(one(203f, 300f), 5f)
        assertEquals(-3f, s.dx, 0f); assertEquals(0f, s.dy, 0f); assertTrue(s.onX); assertFalse(s.onY)
        val g = s.guides.single()
        assertEquals("from the nearest corner", 200f, g.x0, 0f); assertEquals(160f, g.y0, 0f); assertEquals(200f, g.x1, 0f); assertEquals(300f, g.y1, 0f)
        val middle = SnapEngine(box).snap(one(400f, 131f), 5f)
        assertEquals(-1f, middle.dy, 0f); assertEquals(1, middle.guides.size)
        assertEquals("both ways at once", 2, SnapEngine(box).snap(one(152f, 98f), 5f).guides.size)
        assertTrue(SnapEngine(box).snap(one(300f, 300f), 5f).guides.isEmpty())
        assertTrue(SnapEngine(emptyList()).snap(one(3f, 3f), 5f).guides.isEmpty())
    }

    @Test fun theNearestWinsAndHoldsOnALittle() {
        val e = SnapEngine(listOf(ShapePoint(100f, 0f), ShapePoint(106f, 0f)))
        assertEquals(1f, e.snap(one(105f, 50f), 4f).dx, 0f)
        assertEquals("still holds outside the tolerance", -5f, e.snap(one(111f, 50f), 4f).dx, 0f)
        assertEquals("then lets go", 0f, e.snap(one(112.5f, 50f), 4f).dx, 0f)
        assertEquals("and doesn't come back at once", 0f, e.snap(one(111f, 50f), 4f).dx, 0f)
    }

    @Test fun onlyTheWayItMoves() {
        val s = SnapEngine(box).snap(one(101f, 101f), 5f, alongX = true, alongY = false)
        assertTrue(s.onX); assertFalse(s.onY); assertEquals(0f, s.dy, 0f)
    }

    @Test fun nearlySquareBecomesSquare() {
        fun sq(x: Float, y: Float, sx: Float = x, sy: Float = y, onX: Boolean = false, onY: Boolean = false) = SnapEngine.square(0f, 0f, x, y, sx, sy, onX, onY, 6f)
        sq(100f, 96f).let { assertTrue(it.square); assertEquals(98f, it.at.x, 0f); assertEquals(98f, it.at.y, 0f) }
        sq(-100f, 96f).let { assertEquals(-98f, it.at.x, 0f); assertEquals(98f, it.at.y, 0f) }
        assertFalse(sq(100f, 80f).square)
        sq(100f, 96f, sx = 102f, onX = true).let { assertTrue(it.square && it.onX); assertEquals("both fit", 102f, it.at.y, 0f) }
        sq(100f, 97f, sx = 101f, sy = 95f, onX = true, onY = true).let { assertFalse("two lines are nearer", it.square); assertEquals(95f, it.at.y, 0f) }
        sq(100f, 99f, sx = 103f, sy = 94f, onX = true, onY = true).let { assertTrue(it.square && it.onX && !it.onY); assertEquals(103f, it.at.y, 0f) }
        assertFalse("too small to tell", sq(6f, 4f).square)
    }

    private fun at(degrees: Double, length: Double = 100.0) = ShapePoint((length * cos(Math.toRadians(degrees))).toFloat(), (-length * sin(Math.toRadians(degrees))).toFloat())
    private fun AngleSnap.turn(degrees: Double) = at(degrees).let { turn(0f, 0f, it.x, it.y) }

    @Test fun anglesLockInTwoSteps() {
        for (m in 0 until 360 step 45) {
            val lock = AngleSnap().turn(m + 2.0)
            assertTrue("$m", lock.locked); assertEquals(m.toFloat(), lock.degrees, 0f); assertEquals("$m.0°", lock.label)
            assertEquals("exactly on it", m.toFloat(), AngleSnap.degrees(0f, 0f, lock.x, lock.y).let { if (it > 359.9f) 0f else it }, 0.01f)
            val hint = AngleSnap().turn(m + 7.0)
            assertFalse(hint.locked); assertEquals(m.toFloat(), hint.near!!, 0f); assertEquals(m + 7f, hint.degrees, 0.01f)
            assertNull(AngleSnap().turn(m + 14.0).near)
        }
        assertEquals("353.3°", AngleSnap().turn(353.3).label)
        assertTrue("from below too", AngleSnap().turn(357.0).let { it.locked && it.degrees == 0f })
        val a = AngleSnap()
        assertTrue(a.turn(47.0).locked); assertTrue("holds on", a.turn(49.2).locked); assertFalse(a.turn(50.0).locked); assertFalse("not back at once", a.turn(49.2).locked)
    }

    @Test fun aBusyPageStaysQuick() {
        val targets = (0 until 20000).map { ShapePoint((it * 37 % 5000).toFloat(), (it * 91 % 7000).toFloat()) }
        val e = SnapEngine(targets)
        val start = System.nanoTime()
        repeat(2000) { e.snap(box.map { p -> ShapePoint(p.x + it * 0.7f, p.y + it * 0.3f) }, 5f) }
        val each = (System.nanoTime() - start) / 2000 / 1e6
        assertTrue("$each ms", each < 4.0)
    }
}

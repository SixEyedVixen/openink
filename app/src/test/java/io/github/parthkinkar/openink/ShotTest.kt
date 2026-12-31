package io.github.parthkinkar.openink

import io.github.parthkinkar.openink.canvas.ShotMath
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot

/** The pictures the screenshot tool takes. */
class ShotTest {
    @Test fun anOutlineGoesRoundEverything() {
        val points = floatArrayOf(0f, 0f, 100f, 0f, 100f, 50f, 0f, 50f, 40f, 20f)
        val line = ShotMath.outline(points, 10f)
        assertEquals(-10f, (0 until line.size / 2).minOf { line[it * 2] }, 0.01f); assertEquals(60f, (0 until line.size / 2).maxOf { line[it * 2 + 1] }, 0.01f)
        // No point is nearer than the margin to any side.
        for (i in 0 until line.size / 2) {
            val j = (i + 1) % (line.size / 2)
            val dx = line[j * 2] - line[i * 2]; val dy = line[j * 2 + 1] - line[i * 2 + 1]
            for (k in 0 until points.size / 2) {
                val away = ((points[k * 2] - line[i * 2]) * dy - (points[k * 2 + 1] - line[i * 2 + 1]) * dx) / hypot(dx, dy)
                assertTrue("$i $k $away", kotlin.math.abs(away) > 9.7f)
            }
        }
        assertTrue("a single dot too", ShotMath.outline(floatArrayOf(5f, 5f), 10f).size >= 16)
    }

    @Test fun onlyTheRimOfManyPointsCounts() {
        val random = java.util.Random(7)
        val points = FloatArray(40_000) { i -> if (i % 2 == 0) random.nextFloat() * 500f else 200f + random.nextGaussian().toFloat() * 60f }
        val xs = points.filterIndexed { i, _ -> i % 2 == 0 }
        val few = ShotMath.Extent(xs.min(), xs.max()).also { for (i in 0 until points.size / 2) it.add(points[i * 2], points[i * 2 + 1]) }.points()
        assertTrue("${few.size}", few.size <= 4096)
        val line = ShotMath.outline(few, 10f)
        // Everything is still inside, with nearly the margin all round.
        for (i in 0 until line.size / 2) {
            val j = (i + 1) % (line.size / 2)
            val dx = line[j * 2] - line[i * 2]; val dy = line[j * 2 + 1] - line[i * 2 + 1]
            val turn = if ((0 until line.size / 2).sumOf { k -> val n = (k + 1) % (line.size / 2); (line[k * 2] * line[n * 2 + 1] - line[n * 2] * line[k * 2 + 1]).toDouble() } > 0) 1f else -1f
            for (k in 0 until points.size / 2) assertTrue("$i $k", turn * (dx * (points[k * 2 + 1] - line[i * 2 + 1]) - dy * (points[k * 2] - line[i * 2])) / hypot(dx, dy) > 9.7f)
        }
        assertEquals("one point", 8, ShotMath.Extent(5f, 5f).also { it.add(5f, 5f) }.points().size)
        assertEquals("none", 0, ShotMath.Extent(Float.MAX_VALUE, -Float.MAX_VALUE).points().size)
    }

    @Test fun darkSquaresForLightInk() {
        val clear = 0
        fun light(vararg p: Int) = ShotMath.mostlyLight(p)
        assertTrue(light(clear, clear, 0xFFFFFFFF.toInt(), 0xFFF1F3F5.toInt())); assertFalse(light(clear, 0xFF1B1B1F.toInt()))
        assertFalse("mostly dark", light(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFF202020.toInt())); assertFalse("nothing at all", light(clear, clear))
        assertTrue("yellow", light(0xFFFFD43B.toInt()))
    }
}

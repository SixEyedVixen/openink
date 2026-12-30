package io.github.parthkinkar.openink

import io.github.parthkinkar.openink.canvas.AlignTo
import io.github.parthkinkar.openink.canvas.InkLockBlock
import io.github.parthkinkar.openink.canvas.ShapeDrag
import io.github.parthkinkar.openink.canvas.ShapeHandles
import io.github.parthkinkar.openink.canvas.ShotMath
import io.github.parthkinkar.openink.canvas.Stretch
import io.github.parthkinkar.openink.canvas.Tables
import io.github.parthkinkar.openink.canvas.layered
import io.github.parthkinkar.openink.model.*
import io.github.parthkinkar.openink.storage.ElementCodec
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.hypot

/** What More does: lining up, layers, resizing freely, locking; and the pictures the screenshot tool takes. */
class ArrangeTest {
    private val everything: List<Element> = listOf(
        ImageElement("p", 50f, 50f, 40f, 40f, 0f, "a.png"), TextElement("x", 50f, 50f, 40f, 20f, 0f, "words", 12f, 0),
        ShapeElement("s", 50f, 50f, 40f, 40f, 0f, ShapeKind.RECTANGLE, 0, 1f, null), TapeElement("k", 50f, 50f, 40f, 10f, 0f, 0xFFFFD43B.toInt(), TapePattern.SOLID),
        StickyElement("n", 50f, 50f, 40f, 40f, 0f, "hi", 12f, 0, 0), Tables.create("t", 2, 2, 100f, 60f).copy(cx = 100f, cy = 100f),
        PdfPageElement("f", 50f, 50f, 40f, 40f, 0f, "a.pdf", 0), TaskMarkElement("d", 50f, 50f, 20f, 20f, 0f, "task", 12f), LinkMarkElement("l", 50f, 50f, 20f, 20f, 0f, "nb", null, 15f),
    )

    @Test fun liningUp() {
        val all = LinkBox(0f, 0f, 100f, 200f)
        val b = LinkBox(30f, 50f, 50f, 60f)
        assertEquals(-30f to 0f, AlignTo.LEFT.shift(b, all)); assertEquals(10f to 0f, AlignTo.CENTER.shift(b, all)); assertEquals(50f to 0f, AlignTo.RIGHT.shift(b, all))
        assertEquals(0f to -50f, AlignTo.TOP.shift(b, all)); assertEquals(0f to 45f, AlignTo.MIDDLE.shift(b, all)); assertEquals(0f to 140f, AlignTo.BOTTOM.shift(b, all))
    }

    @Test fun frontAndBack() {
        fun move(front: Boolean, vararg ids: Int) = layered(listOf(0, 1, 2, 3, 4), front, { it == 0 }) { it in ids }
        assertEquals(listOf(0, 2, 4, 1, 3), move(true, 3, 1)); assertEquals("not behind the PDF page", listOf(0, 1, 3, 2, 4), move(false, 1, 3))
        assertEquals(listOf(0, 1, 2, 3, 4), move(true, 4))
    }

    @Test fun lockedThingsAreSavedLocked() {
        val locked = everything.map { it.withLock(true) }
        assertTrue(locked.all { it.locked }); assertEquals(everything, locked.map { it.withLock(false) })
        assertEquals(locked, ElementCodec.decode(ElementCodec.encode(locked))); assertEquals(everything, ElementCodec.decode(ElementCodec.encode(everything)))
        assertFalse("nothing is added for the rest", "locked" in ElementCodec.encode(everything))
    }

    @Test fun lockedInkIsSavedLocked() {
        fun file(vararg locked: Boolean) = ByteArrayOutputStream().also { InkLockBlock.write(DataOutputStream(it), locked.toList()) }.toByteArray()
        fun read(bytes: ByteArray) = InkLockBlock.read(DataInputStream(ByteArrayInputStream(bytes)))
        assertEquals(setOf(1, 3), read(file(false, true, false, true))); assertEquals("no trace of it otherwise", 0, file(false, false).size)
        assertEquals(emptySet<Int>(), read(ByteArray(0)))
        assertEquals("cut off", setOf(1), read(file(false, true, false, true).dropLast(4).toByteArray()))
        val other = DataInputStream(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4, 5)))
        assertEquals(emptySet<Int>(), InkLockBlock.read(other)); assertEquals("what isn't it stays to be read", 1, other.read())
    }

    @Test fun resizingFreely() {
        val r = ShapeElement("s", 0f, 0f, 40f, 30f, 0f, ShapeKind.RECTANGLE, 0, 2f, null, cornerRadius = 4f)
        val wide = Stretch.element(r, 4f, 1f, 10f, 20f) as ShapeElement
        assertEquals(160f, wide.width, 0.01f); assertEquals(30f, wide.height, 0.01f); assertEquals(4f, wide.strokeWidth, 0.01f); assertEquals(8f, wide.cornerRadius, 0.01f); assertEquals(10f, wide.cx, 0f)
        val turned = Stretch.element(r.copy(rotation = 90f), 4f, 1f, 0f, 0f)
        assertEquals("its height lies sideways", 40f, turned.width, 0.01f); assertEquals(120f, turned.height, 0.01f)
        // A line ends exactly where its ends went.
        val line = ShapeElement("l", 0f, 0f, hypot(60f, 80f), 12f, Math.toDegrees(Math.atan2(80.0, 60.0)).toFloat(), ShapeKind.LINE, 0, 2f, null)
        val end = ShapeHandles.end(Stretch.element(line, 2f, 0.5f, 0f, 0f) as ShapeElement, 1)
        assertEquals(60f, end.x, 0.01f); assertEquals(20f, end.y, 0.01f)
        val t = Stretch.element(everything.first { it is TableElement }, 2f, 3f, 5f, 6f) as TableElement
        assertEquals(200f, t.width, 0.01f); assertEquals(180f, t.height, 0.5f); assertEquals(5f, t.cx, 0.01f)
        val note = Stretch.element(everything.first { it is StickyElement }, 4f, 1f, 0f, 0f)
        assertEquals("notes stay as they are for their size", note.width, note.height, 0.01f); assertEquals(80f, note.width, 0.01f)
    }

    @Test fun aShapeKeepsItsProportions() {
        for (turn in listOf(0f, 30f)) {
            val e = ShapeElement("s", 200f, 200f, 100f, 60f, turn, ShapeKind.STAR, 0, 2f, null)
            for (h in ShapeHandles.box(e)) {
                val still = ShapeHandles.box(e).first { it.id == ShapeHandles.opposite(h.id) }
                val now = ShapeDrag(e, h, emptyList(), 8f, evenly = true).by((h.x - still.x) * 0.5f, (h.y - still.y) * 0.5f, 4f).shape
                assertEquals("$turn ${h.id}", 150f, now.width, 0.05f); assertEquals("$turn ${h.id}", 90f, now.height, 0.05f)
                val after = ShapeHandles.box(now).first { it.id == still.id }
                assertEquals("$turn ${h.id}", still.x, after.x, 0.05f); assertEquals("$turn ${h.id}", still.y, after.y, 0.05f)
            }
        }
    }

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

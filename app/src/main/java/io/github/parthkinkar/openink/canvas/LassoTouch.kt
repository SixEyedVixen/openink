package io.github.parthkinkar.openink.canvas

import androidx.ink.strokes.Stroke
import io.github.parthkinkar.openink.model.Element
import io.github.parthkinkar.openink.model.LinkMarkElement
import io.github.parthkinkar.openink.model.PdfPageElement
import io.github.parthkinkar.openink.model.ShapeElement
import io.github.parthkinkar.openink.model.TableElement
import io.github.parthkinkar.openink.model.TaskMarkElement
import kotlin.math.cos
import kotlin.math.sin

/**
 * The lasso's "Select on touch": what the loop so much as touches counts, not only what lies in it.
 * The loop is [n] points, closed from the last to the first, in the coordinates of the object's region.
 */
object LassoTouch {

    /**
     * Whether the loop touches [e]. Of a shape, its lines count (and its filling, if it has one). A
     * table and a PDF page are what one writes on: a loop drawn inside one is about what's there, so
     * they only count when the loop crosses their edge. Ticks and link badges go with their writing.
     */
    fun touches(e: Element, xs: FloatArray, ys: FloatArray, n: Int): Boolean {
        if (n < 3 || e is LinkMarkElement || e is TaskMarkElement) return false
        // Far away: most objects of a page.
        val far = kotlin.math.hypot(e.width, e.height) / 2 + ((e as? ShapeElement)?.strokeWidth ?: 0f)
        if ((0 until n).minOf { xs[it] } > e.cx + far || (0 until n).maxOf { xs[it] } < e.cx - far ||
            (0 until n).minOf { ys[it] } > e.cy + far || (0 until n).maxOf { ys[it] } < e.cy - far) return false

        val lines = outline(e)
        val reach = (e as? ShapeElement)?.let { it.strokeWidth / 2 } ?: 0f
        for (i in 0 until n) {
            val j = if (i == n - 1) 0 else i + 1
            for (line in lines) for (k in 0 until line.size / 2 - 1)
                if (Eraser.segmentToSegment(xs[i], ys[i], xs[j], ys[j], line[k * 2], line[k * 2 + 1], line[k * 2 + 2], line[k * 2 + 3]) <= reach) return true
        }
        // The loop crosses no line of it, so each line is all inside the loop or all outside.
        if (lines.any { SelectionMath.inside(it[0], it[1], xs, ys, n) }) return true
        if (e is TableElement || e is PdfPageElement || (e is ShapeElement && e.fillArgb == null)) return false
        // The loop lies within it.
        return lines.any { line ->
            val m = line.size / 2
            SelectionMath.inside(xs[0], ys[0], FloatArray(m) { line[it * 2] }, FloatArray(m) { line[it * 2 + 1] }, m)
        }
    }

    /** The lines of [e] as x, y, x, y…: a shape's own, or the edge of the box. */
    private fun outline(e: Element): List<FloatArray> {
        val a = Math.toRadians(e.rotation.toDouble())
        val c = cos(a).toFloat()
        val s = sin(a).toFloat()
        fun placed(points: List<Pair<Float, Float>>) = FloatArray(points.size * 2) { i ->
            val (x, y) = points[i / 2]
            if (i % 2 == 0) e.cx + x * c - y * s else e.cy + x * s + y * c
        }
        // Each line whole, not in its straight and smooth parts: to tell what's inside it.
        if (e is ShapeElement) return ShapeOutlines.of(e).map { o -> placed(o.parts.flatten().map { it.x to it.y }) }.filter { it.size >= 4 }
        val w = e.width / 2
        val h = e.height / 2
        return listOf(placed(listOf(-w to -h, w to -h, w to h, -w to h, -w to -h)))
    }

    /** Whether the loop touches the ink of [stroke]. */
    fun touches(stroke: Stroke, xs: FloatArray, ys: FloatArray, n: Int): Boolean {
        if (n < 3) return false
        val b = stroke.shape.computeBoundingBox() ?: return false
        val inputs = stroke.inputs
        val count = inputs.size
        if (count == 0) return false
        val reach = stroke.brush.size / 2
        val px = FloatArray(count)
        val py = FloatArray(count)
        for (i in 0 until count) { val p = inputs[i]; px[i] = p.x; py[i] = p.y }
        // Any one point in the loop will do; if the loop crosses none of the ink, they're all in or all out.
        if (SelectionMath.inside(px[0], py[0], xs, ys, n) || SelectionMath.inside(px[count - 1], py[count - 1], xs, ys, n)) return true
        for (i in 0 until n) {
            val j = if (i == n - 1) 0 else i + 1
            if (minOf(xs[i], xs[j]) > b.xMax || maxOf(xs[i], xs[j]) < b.xMin || minOf(ys[i], ys[j]) > b.yMax || maxOf(ys[i], ys[j]) < b.yMin) continue
            if (crosses(px, py, reach, xs[i], ys[i], xs[j], ys[j])) return true
        }
        return false
    }

    /** Whether the line through ([px], [py]), [reach] thick to either side, meets the segment a–b. */
    fun crosses(px: FloatArray, py: FloatArray, reach: Float, ax: Float, ay: Float, bx: Float, by: Float): Boolean {
        if (px.size == 1) return Eraser.segmentToSegment(px[0], py[0], px[0], py[0], ax, ay, bx, by) <= reach
        for (i in 0 until px.size - 1) if (Eraser.segmentToSegment(px[i], py[i], px[i + 1], py[i + 1], ax, ay, bx, by) <= reach) return true
        return false
    }
}

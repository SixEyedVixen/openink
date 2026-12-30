package io.github.parthkinkar.openink.canvas

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import androidx.ink.strokes.Stroke
import io.github.parthkinkar.openink.model.Element
import kotlin.math.cos
import kotlin.math.sin

/**
 * What a screenshot is taken of: the [strokes] and [elements] (each with the origin of its region) in
 * an [area] of the document, and the [loop] round them (x, y, x, y…). [drawn] = the loop was drawn by
 * hand, so it's what the picture starts with; else it was made to fit, and the picture starts as a rectangle.
 */
class Shot internal constructor(
    val area: RectF, internal val loop: FloatArray, val drawn: Boolean,
    internal val strokes: List<Triple<Stroke, Float, Float>>, internal val elements: List<Triple<Element, Float, Float>>,
) {
    /** Makes everything outside the loop see-through in a picture of [area]. */
    internal fun cutOut(picture: Bitmap): Bitmap = picture.apply {
        val sx = width / area.width()
        val sy = height / area.height()
        val path = Path().apply {
            for (i in 0 until loop.size / 2) {
                val x = (loop[i * 2] - area.left) * sx
                val y = (loop[i * 2 + 1] - area.top) * sy
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
            fillType = Path.FillType.INVERSE_EVEN_ODD
        }
        Canvas(this).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
    }

    companion object {
        /** A smaller loop was a tap or a slip. */
        const val SMALLEST = 8f
    }
}

/** The arithmetic of screenshots (pure, unit-tested). */
internal object ShotMath {
    /**
     * The outermost of many points: a page of writing has hundreds of thousands, and only those at the
     * rim matter for [outline]. Cuts the way from [left] to [right] into strips and keeps how far
     * each one's points reach.
     */
    class Extent(private val left: Float, right: Float) {
        private val width = ((right - left) / STRIPS).takeIf { it.isFinite() && it > 0f } ?: 1f
        private val x0 = FloatArray(STRIPS) { Float.MAX_VALUE }
        private val y0 = FloatArray(STRIPS) { Float.MAX_VALUE }
        private val x1 = FloatArray(STRIPS) { -Float.MAX_VALUE }
        private val y1 = FloatArray(STRIPS) { -Float.MAX_VALUE }

        fun add(x: Float, y: Float) {
            val i = ((x - left) / width).toInt().coerceIn(0, STRIPS - 1)
            if (x < x0[i]) x0[i] = x
            if (x > x1[i]) x1[i] = x
            if (y < y0[i]) y0[i] = y
            if (y > y1[i]) y1[i] = y
        }

        /** The corners of what was reached in each strip (x, y, x, y…): nothing that was added lies outside of them. */
        fun points(): FloatArray {
            val used = (0 until STRIPS).filter { x0[it] <= x1[it] }
            val out = FloatArray(used.size * 8)
            var n = 0
            for (i in used) for (x in floatArrayOf(x0[i], x1[i])) for (y in floatArrayOf(y0[i], y1[i])) { out[n++] = x; out[n++] = y }
            return out
        }

        private companion object { const val STRIPS = 512 }
    }

    /** The tightest line without dents round [points] (x, y, x, y…), [pad] away from them. */
    fun outline(points: FloatArray, pad: Float): FloatArray {
        val inner = hull(points)
        val out = FloatArray(inner.size * CORNERS)
        var n = 0
        for (i in 0 until inner.size / 2) for (k in 0 until CORNERS) {
            val a = 2 * Math.PI * k / CORNERS
            out[n++] = inner[i * 2] + (cos(a) * pad).toFloat()
            out[n++] = inner[i * 2 + 1] + (sin(a) * pad).toFloat()
        }
        return hull(out)
    }

    /** Round each point there are this many places: enough to look round. */
    private const val CORNERS = 16

    private fun hull(points: FloatArray): FloatArray {
        val p = (0 until points.size / 2).map { points[it * 2] to points[it * 2 + 1] }.distinct().sortedWith(compareBy({ it.first }, { it.second }))
        if (p.size < 3) return p.flatMap { listOf(it.first, it.second) }.toFloatArray()
        fun half(list: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
            val out = ArrayList<Pair<Float, Float>>()
            for (q in list) {
                while (out.size >= 2) {
                    val (ax, ay) = out[out.size - 2]
                    val (bx, by) = out.last()
                    if ((bx - ax) * (q.second - ay) - (by - ay) * (q.first - ax) > 0f) break
                    out.removeAt(out.size - 1)
                }
                out += q
            }
            return out.dropLast(1)
        }
        return (half(p) + half(p.asReversed())).flatMap { listOf(it.first, it.second) }.toFloatArray()
    }

    /** What's in these pixels (ARGB) is mostly light: on light squares it couldn't be seen. */
    fun mostlyLight(pixels: IntArray): Boolean {
        var light = 0.0
        var seen = 0.0
        for (p in pixels) {
            val a = p ushr 24
            if (a < 16) continue
            seen += a
            light += a * (0.299 * (p shr 16 and 0xFF) + 0.587 * (p shr 8 and 0xFF) + 0.114 * (p and 0xFF)) / 255
        }
        return seen > 0 && light / seen > 0.6
    }
}

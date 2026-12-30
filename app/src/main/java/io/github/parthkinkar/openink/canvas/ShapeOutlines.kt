package io.github.parthkinkar.openink.canvas

import io.github.parthkinkar.openink.model.ShapeElement
import io.github.parthkinkar.openink.model.ShapeKind
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/** A point in a shape's own box: (0, 0) is its centre, y points down. */
data class ShapePoint(val x: Float, val y: Float)

/**
 * One line of a shape, drawn without lifting the pen. Each of [parts] is smooth or straight and
 * starts where the one before ends; corners are only between parts. [hidden] = an edge at the back of
 * a solid, drawn dashed.
 */
class ShapeOutline(val parts: List<List<ShapePoint>>, val closed: Boolean = false, val hidden: Boolean = false)

/**
 * The lines every [ShapeKind] is made of. Painting, erasing, the toolbar's icons and the preview all
 * use these, so they can't differ. Plain geometry, in points, without anything of Android's.
 */
object ShapeOutlines {

    /** Kinds drawn point by point: the user adds a point with every tap. */
    val POINT_KINDS = setOf(ShapeKind.CURVE, ShapeKind.POLYLINE, ShapeKind.POLYGON)

    fun of(e: ShapeElement): List<ShapeOutline> = of(e.shape, e.width / 2, e.height / 2, e.strokeWidth, e.points, e.mirrored)

    /**
     * The lines of a [kind] in a box of 2 [hw] × 2 [hh]. [points] (x, y, x, y… as fractions of the
     * box, 0 = centre, ±0.5 = edge) are the user's own for [POINT_KINDS]; without them there's an example.
     */
    fun of(kind: ShapeKind, hw: Float, hh: Float, strokeWidth: Float, points: List<Float> = emptyList(), mirrored: Boolean = false): List<ShapeOutline> {
        val lines = lines(kind, hw, hh, strokeWidth, points)
        if (!mirrored) return lines
        return lines.map { o -> ShapeOutline(o.parts.map { part -> part.map { ShapePoint(-it.x, it.y) } }, o.closed, o.hidden) }
    }

    private fun lines(kind: ShapeKind, hw: Float, hh: Float, strokeWidth: Float, points: List<Float>): List<ShapeOutline> {
        /** A point given in the unit box (-1…1). */
        fun p(x: Float, y: Float) = ShapePoint(x * hw, y * hh)
        fun polygon(vararg v: ShapePoint) = ShapeOutline(straight(v.toList() + v.first()), closed = true)
        fun line(vararg v: ShapePoint, hidden: Boolean = false) = ShapeOutline(straight(v.toList()), hidden = hidden)
        fun curve(points: List<ShapePoint>, closed: Boolean = false, hidden: Boolean = false) = ShapeOutline(listOf(points), closed, hidden)
        /** Part of an ellipse around ([cx], [cy]), in degrees: 0 = right, 90 = down. */
        fun arc(cx: Float, cy: Float, rx: Float, ry: Float, from: Float, to: Float): List<ShapePoint> {
            val n = (abs(to - from) / 2.5f).toInt().coerceAtLeast(2)
            return (0..n).map { i ->
                val t = (from + (to - from) * i / n) * PI / 180
                ShapePoint(cx + (rx * cos(t)).toFloat(), cy + (ry * sin(t)).toFloat())
            }
        }
        fun graph(y: (Double) -> Double) = listOf(curve((0..128).map { i -> val x = -1.0 + i / 64.0; p(x.toFloat(), y(x).toFloat()) }))
        /** A straight arrow; its head has the size of [ShapeKind.ARROW]'s, or less on a short one. */
        fun arrow(from: ShapePoint, to: ShapePoint): List<ShapeOutline> {
            val length = hypot(to.x - from.x, to.y - from.y).coerceAtLeast(0.01f)
            val ux = (to.x - from.x) / length
            val uy = (to.y - from.y) / length
            val head = (strokeWidth * 4).coerceAtLeast(6f).coerceAtMost(length / 2)
            val side = head * 0.6f
            return listOf(line(from, to), line(
                ShapePoint(to.x - ux * head - uy * side, to.y - uy * head + ux * side), to,
                ShapePoint(to.x - ux * head + uy * side, to.y - uy * head - ux * side),
            ))
        }
        // How far the round ends of solids seem to bulge, and how deep a box seems to go.
        val tilt = minOf(hh * 0.4f, hw * 0.3f)
        val depth = minOf(hw, hh) * 0.6f

        return when (kind) {
            ShapeKind.RECTANGLE -> listOf(polygon(p(-1f, -1f), p(1f, -1f), p(1f, 1f), p(-1f, 1f)))
            ShapeKind.ELLIPSE -> listOf(curve(arc(0f, 0f, hw, hh, 0f, 360f), closed = true))
            ShapeKind.LINE -> listOf(line(p(-1f, 0f), p(1f, 0f)))
            ShapeKind.ARROW -> arrow(p(-1f, 0f), p(1f, 0f))

            ShapeKind.TRIANGLE -> listOf(polygon(p(0f, -1f), p(1f, 1f), p(-1f, 1f)))
            ShapeKind.DIAMOND -> listOf(polygon(p(0f, -1f), p(1f, 0f), p(0f, 1f), p(-1f, 0f)))
            ShapeKind.PARALLELOGRAM -> listOf(polygon(p(-0.5f, -1f), p(1f, -1f), p(0.5f, 1f), p(-1f, 1f)))
            ShapeKind.TRAPEZOID -> listOf(polygon(p(-0.5f, -1f), p(0.5f, -1f), p(1f, 1f), p(-1f, 1f)))
            ShapeKind.HEXAGON -> listOf(polygon(p(-0.5f, -1f), p(0.5f, -1f), p(1f, 0f), p(0.5f, 1f), p(-0.5f, 1f), p(-1f, 0f)))
            ShapeKind.BLOCK_ARROW -> {
                // The head is as long as half the arrow is high, so a long arrow doesn't get a long head.
                val neck = (hw - hh).coerceAtLeast(-hw * 0.2f)
                listOf(polygon(p(-1f, -0.45f), ShapePoint(neck, -0.45f * hh), ShapePoint(neck, -hh), p(1f, 0f), ShapePoint(neck, hh), ShapePoint(neck, 0.45f * hh), p(-1f, 0.45f)))
            }
            ShapeKind.STAR -> {
                val raw = (0 until 10).map { i ->
                    val r = if (i % 2 == 0) 1.0 else 0.5
                    val t = -PI / 2 + i * PI / 5
                    ShapePoint((r * cos(t)).toFloat(), (r * sin(t)).toFloat())
                }
                listOf(polygon(*filling(raw, -hw, -hh, hw, hh).toTypedArray()))
            }
            ShapeKind.PIE -> listOf(ShapeOutline(listOf(arc(0f, 0f, hw, hh, 0f, 270f)) + straight(listOf(p(0f, -1f), p(0f, 0f), p(1f, 0f))), closed = true))
            ShapeKind.ARC -> listOf(curve(arc(0f, 0f, hw, hh, 0f, 270f)))
            ShapeKind.HEART -> {
                val half = (0..36).map { i ->
                    val t = i * PI / 36
                    ShapePoint((16 * sin(t).pow(3)).toFloat(), -(13 * cos(t) - 5 * cos(2 * t) - 2 * cos(3 * t) - cos(4 * t)).toFloat())
                }
                val whole = filling(half + half.asReversed().drop(1).map { ShapePoint(-it.x, it.y) }, -hw, -hh, hw, hh)
                listOf(ShapeOutline(listOf(whole.subList(0, 37), whole.subList(36, whole.size)), closed = true))
            }

            ShapeKind.CURVE -> listOf(curve(spline(placed(points, hw, hh).ifEmpty { listOf(p(-1f, 1f), p(-0.5f, -0.8f), p(0.4f, 0.8f), p(1f, -1f)) })))
            ShapeKind.POLYLINE -> listOf(line(*placed(points, hw, hh).ifEmpty { listOf(p(-1f, 1f), p(-0.35f, -1f), p(0.3f, 1f), p(1f, -1f)) }.toTypedArray()))
            ShapeKind.POLYGON -> placed(points, hw, hh).ifEmpty { listOf(p(-1f, 0f), p(-0.2f, -1f), p(1f, -0.7f), p(0.4f, 1f)) }.let { v ->
                listOf(if (v.size < 3) line(*v.toTypedArray()) else polygon(*v.toTypedArray()))
            }

            ShapeKind.SPHERE -> listOf(
                curve(arc(0f, 0f, hw, hh, 0f, 360f), closed = true),
                curve(arc(0f, 0f, hw, tilt, 0f, 180f)),
                curve(arc(0f, 0f, hw, tilt, 180f, 360f), hidden = true),
            )
            ShapeKind.HEMISPHERES -> {
                // Two halves with a gap between them; the lower one shows its flat side.
                val flat = tilt * 0.4f
                val gap = hh * 0.08f
                val top = -gap - flat
                val bottom = gap + flat
                listOf(
                    ShapeOutline(listOf(arc(0f, top, hw, hh + top, 180f, 360f), arc(0f, top, hw, flat, 0f, 180f)), closed = true),
                    curve(arc(0f, top, hw, flat, 180f, 360f), hidden = true),
                    curve(arc(0f, bottom, hw, hh - bottom, 0f, 180f)),
                    curve(arc(0f, bottom, hw, flat, 0f, 360f), closed = true),
                )
            }
            ShapeKind.CONE -> {
                val base = hh - tilt
                listOf(
                    ShapeOutline(listOf(listOf(ShapePoint(-hw, base), p(0f, -1f)), listOf(p(0f, -1f), ShapePoint(hw, base)), arc(0f, base, hw, tilt, 0f, 180f)), closed = true),
                    curve(arc(0f, base, hw, tilt, 180f, 360f), hidden = true),
                )
            }
            ShapeKind.CYLINDER -> {
                val end = hh - tilt
                listOf(
                    curve(arc(0f, -end, hw, tilt, 0f, 360f), closed = true),
                    ShapeOutline(listOf(listOf(ShapePoint(hw, -end), ShapePoint(hw, end)), arc(0f, end, hw, tilt, 0f, 180f), listOf(ShapePoint(-hw, end), ShapePoint(-hw, -end)))),
                    curve(arc(0f, end, hw, tilt, 180f, 360f), hidden = true),
                )
            }
            ShapeKind.CUBOID -> {
                // The front is at the lower left, the back at the upper right.
                val right = hw - depth
                val top = -hh + depth
                val left = -hw + depth
                val bottom = hh - depth
                listOf(
                    polygon(ShapePoint(-hw, top), ShapePoint(right, top), ShapePoint(right, hh), ShapePoint(-hw, hh)),
                    line(ShapePoint(-hw, top), ShapePoint(left, -hh), ShapePoint(hw, -hh), ShapePoint(hw, bottom), ShapePoint(right, hh)),
                    line(ShapePoint(right, top), ShapePoint(hw, -hh)),
                    line(ShapePoint(left, -hh), ShapePoint(left, bottom), ShapePoint(hw, bottom), hidden = true),
                    line(ShapePoint(left, bottom), ShapePoint(-hw, hh), hidden = true),
                )
            }
            ShapeKind.PYRAMID -> listOf(
                polygon(p(0f, -1f), p(1f, 0.55f), p(0f, 1f), p(-1f, 0.55f)),
                line(p(0f, -1f), p(0f, 1f)),
                line(p(-1f, 0.55f), p(1f, 0.55f), hidden = true),
            )
            ShapeKind.PRISM -> listOf(
                polygon(p(-1f, -0.4f), p(1f, -0.4f), p(1f, 1f), p(-1f, 1f)),
                line(p(-1f, -0.4f), p(0.4f, -1f), p(1f, -0.4f)),
                line(p(0.4f, -1f), p(0.4f, 0.4f), hidden = true),
                line(p(-1f, 1f), p(0.4f, 0.4f), p(1f, 1f), hidden = true),
            )

            ShapeKind.SINE -> graph { x -> -sin(PI * (x + 1)) }
            ShapeKind.COSINE -> graph { x -> -cos(PI * (x + 1)) }
            ShapeKind.PARABOLA -> graph { x -> 1 - 2 * x * x }
            ShapeKind.CUBIC -> graph { x -> -x * x * x }
            ShapeKind.AXES -> {
                val origin = p(-0.3f, 0.4f)
                arrow(origin, p(-0.3f, -1f)) + arrow(origin, p(1f, 0.4f)) + arrow(origin, p(-1f, 1f))
            }

            ShapeKind.BRACE -> {
                val r = minOf(hw, hh / 2)
                // From the right end round into the upright, and round again into the point on the left.
                val top = quad(ShapePoint(hw, -hh), ShapePoint(0f, -hh), ShapePoint(0f, -hh + r))
                val point = quad(ShapePoint(0f, -r), ShapePoint(0f, 0f), ShapePoint(-hw, 0f))
                val upper = top + point
                listOf(ShapeOutline(listOf(upper, upper.asReversed().map { ShapePoint(it.x, -it.y) })))
            }
            ShapeKind.SPEECH_BOX -> listOf(polygon(p(-1f, -1f), p(1f, -1f), p(1f, 0.45f), p(0.65f, 0.45f), p(0.4f, 1f), p(0.15f, 0.45f), p(-1f, 0.45f)))
            ShapeKind.SPEECH_BUBBLE -> {
                // An ellipse with a gap at the lower right, where the tail is.
                val round = arc(0f, -0.25f * hh, hw, 0.75f * hh, 75f, 395f)
                val tip = p(0.5f, 1f)
                listOf(ShapeOutline(listOf(round, listOf(round.last(), tip), listOf(tip, round.first())), closed = true))
            }
            ShapeKind.THOUGHT -> {
                val bumps = 8
                val raw = (0 until bumps).map { b ->
                    (0..12).map { i ->
                        val t = 2 * PI * (b + i / 12.0) / bumps
                        val r = 0.82 + 0.18 * sin(PI * i / 12).pow(0.7)
                        ShapePoint((r * cos(t)).toFloat(), (r * sin(t)).toFloat())
                    }
                }
                val cloud = filling(raw.flatten(), -hw, -hh, hw, 0.45f * hh).chunked(13)
                val r = minOf(hw, hh)
                fun bubble(x: Float, bottom: Float, size: Float) = curve(arc(x * hw, bottom * hh - size * r, size * r, size * r, 0f, 360f), closed = true)
                listOf(ShapeOutline(cloud, closed = true), bubble(0.5f, 0.78f, 0.13f), bubble(0.68f, 1f, 0.08f))
            }
        }
    }

    /** The box around [points] (document coordinates, x, y, x, y…), and the points as fractions of it. */
    class Fitted(val cx: Float, val cy: Float, val width: Float, val height: Float, val points: List<Float>)

    /** Fits a box round a [POINT_KINDS] shape through [points]; a curve's bends count too. */
    fun fit(kind: ShapeKind, points: List<ShapePoint>): Fitted {
        val drawn = if (kind == ShapeKind.CURVE) spline(points) else points
        val left = drawn.minOf { it.x }
        val top = drawn.minOf { it.y }
        val width = (drawn.maxOf { it.x } - left).coerceAtLeast(1f)
        val height = (drawn.maxOf { it.y } - top).coerceAtLeast(1f)
        val cx = (left + drawn.maxOf { it.x }) / 2
        val cy = (top + drawn.maxOf { it.y }) / 2
        return Fitted(cx, cy, width, height, points.flatMap { listOf((it.x - cx) / width, (it.y - cy) / height) })
    }

    /** [e]'s own points around its centre; none for a shape that has none. An unturned shape only. */
    fun pointsOf(e: ShapeElement): List<ShapePoint> = placed(e.points, e.width / 2, e.height / 2)

    private fun placed(points: List<Float>, hw: Float, hh: Float): List<ShapePoint> =
        points.chunked(2).filter { it.size == 2 }.map { (x, y) -> ShapePoint(x * 2 * hw, y * 2 * hh) }.takeIf { it.size >= 2 }.orEmpty()

    private fun straight(points: List<ShapePoint>) = points.zipWithNext { a, b -> listOf(a, b) }

    private fun quad(a: ShapePoint, control: ShapePoint, b: ShapePoint) = (0..12).map { i ->
        val t = i / 12f
        val u = 1 - t
        ShapePoint(u * u * a.x + 2 * u * t * control.x + t * t * b.x, u * u * a.y + 2 * u * t * control.y + t * t * b.y)
    }

    /** A smooth curve through every one of [v] (Catmull-Rom). */
    private fun spline(v: List<ShapePoint>): List<ShapePoint> {
        if (v.size < 3) return v
        val out = mutableListOf(v.first())
        for (i in 0 until v.size - 1) {
            val a = v[(i - 1).coerceAtLeast(0)]
            val b = v[i]
            val c = v[i + 1]
            val d = v[(i + 2).coerceAtMost(v.size - 1)]
            for (k in 1..24) {
                val t = k / 24f
                fun at(a: Float, b: Float, c: Float, d: Float) =
                    0.5f * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t)
                out += if (k == 24) c else ShapePoint(at(a.x, b.x, c.x, d.x), at(a.y, b.y, c.y, d.y))
            }
        }
        return out
    }

    /** [points] stretched to touch all four sides of a box. */
    private fun filling(points: List<ShapePoint>, left: Float, top: Float, right: Float, bottom: Float): List<ShapePoint> {
        val x0 = points.minOf { it.x }
        val y0 = points.minOf { it.y }
        val kx = (right - left) / (points.maxOf { it.x } - x0)
        val ky = (bottom - top) / (points.maxOf { it.y } - y0)
        return points.map { ShapePoint(left + (it.x - x0) * kx, top + (it.y - y0) * ky) }
    }
}

package io.github.parthkinkar.openink.canvas

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** A dashed line shown while something lines up, with a mark at both ends. */
data class Guide(val x0: Float, val y0: Float, val x1: Float, val y1: Float)

/** How far to move what's being dragged so it lines up, and the lines that show with what. */
class Snapped(val dx: Float, val dy: Float, val onX: Boolean, val onY: Boolean, val guides: List<Guide>)

/**
 * Lines up what's being dragged (its anchors: corners, middles, ends) with the [targets] of what lies
 * around it, separately across and down. The targets are sorted once per drag, so each move only looks
 * at the few that are near. A line once found holds on a little longer than it takes to find it, so it
 * doesn't flicker. Plain geometry in document coordinates; one engine per drag.
 */
class SnapEngine(targets: List<ShapePoint>) {
    private val byX = targets.filter { it.x.isFinite() && it.y.isFinite() }.sortedBy { it.x }
    private val byY = byX.sortedBy { it.y }

    /** What it's lined up with now: which anchor, and the target's x (or y). */
    private class Held(val anchor: Int, val at: Float)
    private var heldX: Held? = null
    private var heldY: Held? = null

    /** [anchors] as the pointer has them; the same ones in the same order all through a drag. */
    fun snap(anchors: List<ShapePoint>, tolerance: Float, alongX: Boolean = true, alongY: Boolean = true): Snapped {
        heldX = if (alongX) hold(byX, anchors, heldX, tolerance) { it.x } else null
        heldY = if (alongY) hold(byY, anchors, heldY, tolerance) { it.y } else null
        val x = heldX
        val y = heldY
        val dx = x?.let { it.at - anchors[it.anchor].x } ?: 0f
        val dy = y?.let { it.at - anchors[it.anchor].y } ?: 0f
        val guides = buildList {
            if (x != null) {
                val from = anchors[x.anchor].let { ShapePoint(it.x + dx, it.y + dy) }
                nearest(byX, x.at, { it.x }) { abs(it.y - from.y) }?.let { add(Guide(it.x, it.y, from.x, from.y)) }
            }
            if (y != null) {
                val from = anchors[y.anchor].let { ShapePoint(it.x + dx, it.y + dy) }
                nearest(byY, y.at, { it.y }) { abs(it.x - from.x) }?.let { add(Guide(it.x, it.y, from.x, from.y)) }
            }
        }
        return Snapped(dx, dy, x != null, y != null, guides)
    }

    private inline fun hold(sorted: List<ShapePoint>, anchors: List<ShapePoint>, held: Held?, tolerance: Float, of: (ShapePoint) -> Float): Held? {
        if (held != null && held.anchor < anchors.size && abs(of(anchors[held.anchor]) - held.at) <= tolerance * RELEASE) return held
        var best: Held? = null
        var bestOff = tolerance
        for ((i, a) in anchors.withIndex()) {
            val v = of(a)
            val k = firstAtLeast(sorted, v, of)
            for (t in intArrayOf(k - 1, k)) {
                val target = of(sorted.getOrNull(t) ?: continue)
                val off = abs(target - v)
                if (off < bestOff || best == null && off <= tolerance) { best = Held(i, target); bestOff = off }
            }
        }
        return best
    }

    /** The one of the targets at [at] that lies nearest; their line may go through several. */
    private inline fun nearest(sorted: List<ShapePoint>, at: Float, of: (ShapePoint) -> Float, far: (ShapePoint) -> Float): ShapePoint? {
        var i = firstAtLeast(sorted, at - SAME, of)
        var best: ShapePoint? = null
        while (i < sorted.size && of(sorted[i]) <= at + SAME) {
            val t = sorted[i++]
            if (best == null || far(t) < far(best)) best = t
        }
        return best
    }

    private inline fun firstAtLeast(sorted: List<ShapePoint>, v: Float, of: (ShapePoint) -> Float): Int {
        var from = 0
        var to = sorted.size
        while (from < to) {
            val mid = (from + to) / 2
            if (of(sorted[mid]) < v) from = mid + 1 else to = mid
        }
        return from
    }

    companion object {
        /** How near counts, in dp on the screen. */
        const val TOLERANCE_DP = 6f
        private const val RELEASE = 1.5f
        private const val SAME = 0.05f

        /** What others line up with on a box: its corners (if it has any), the middles of its sides, its centre. */
        fun ofBox(left: Float, top: Float, right: Float, bottom: Float, corners: Boolean = true): List<ShapePoint> {
            val cx = (left + right) / 2
            val cy = (top + bottom) / 2
            val sides = listOf(ShapePoint(cx, cy), ShapePoint(left, cy), ShapePoint(right, cy), ShapePoint(cx, top), ShapePoint(cx, bottom))
            return if (corners) sides + listOf(ShapePoint(left, top), ShapePoint(right, top), ShapePoint(right, bottom), ShapePoint(left, bottom)) else sides
        }

        /**
         * A corner dragged away from the fixed one at ([ax], [ay]): made as wide as high when it's nearly so.
         * ([rawX], [rawY]) is where the pointer has it, ([x], [y]) where it lined up ([onX], [onY]) with
         * something. What it lined up with stays if the square can go along; if not, the nearer one wins.
         * Returns the corner, and whether it's square.
         */
        fun square(ax: Float, ay: Float, rawX: Float, rawY: Float, x: Float, y: Float, onX: Boolean, onY: Boolean, tolerance: Float): Square {
            val w = abs(rawX - ax)
            val h = abs(rawY - ay)
            val plain = Square(ShapePoint(x, y), false, onX, onY)
            if (abs(w - h) > tolerance || max(w, h) < tolerance * 2) return plain
            fun at(side: Float) = ShapePoint(ax + if (rawX < ax) -side else side, ay + if (rawY < ay) -side else side)
            val wide = abs(x - ax)
            val high = abs(y - ay)
            return when {
                !onX && !onY -> Square(at((w + h) / 2), true, false, false)
                !onY -> Square(at(wide), true, true, false)
                !onX -> Square(at(high), true, false, true)
                abs(wide - high) < 0.01f -> Square(ShapePoint(x, y), true, true, true)
                abs(w - h) >= max(abs(x - rawX), abs(y - rawY)) -> plain
                abs(x - rawX) <= abs(y - rawY) -> Square(at(wide), true, true, false)
                else -> Square(at(high), true, false, true)
            }
        }
    }

    /** See [square]: where the corner goes, if that makes a square, and which lines it still keeps to. */
    class Square(val at: ShapePoint, val square: Boolean, val onX: Boolean, val onY: Boolean)
}

/**
 * Turns the end of a line to a multiple of 45° when it's near one. Angles are as in maths: 0 to the
 * right, 90 up, 180 to the left, 270 down. One per drag: it holds on to an angle a little longer than
 * it takes to find it.
 */
class AngleSnap {
    private var held: Int? = null

    /** The line's end, its angle (0 until 360), the multiple of 45° it's near, and whether it's exactly there. */
    class Turned(val x: Float, val y: Float, val degrees: Float, val near: Float?, val locked: Boolean) {
        /** As shown beside the line's start: "353.3°". */
        val label: String get() = label(degrees)
    }

    fun turn(x0: Float, y0: Float, x: Float, y: Float): Turned {
        val length = hypot(x - x0, y - y0)
        if (length < 0.01f) return Turned(x, y, 0f, null, false)
        val angle = degrees(x0, y0, x, y)
        val multiple = (angle / STEP).roundToInt() * STEP
        val off = abs(angle - multiple)
        val nearest = multiple.toInt() % 360
        held = if (off <= if (held == nearest) RELEASE else LOCK) nearest else null
        if (held == null) return Turned(x, y, angle, nearest.toFloat().takeIf { off <= HINT }, false)
        val a = nearest * PI / 180
        // The pointer straight across onto the ray, so the end stays beside it.
        val ux = cos(a).toFloat()
        val uy = -sin(a).toFloat()
        val along = (x - x0) * ux + (y - y0) * uy
        // Exactly level or upright: no rounding left over.
        return Turned(
            if (nearest % 180 == 90) x0 else x0 + ux * along, if (nearest % 180 == 0) y0 else y0 + uy * along,
            nearest.toFloat(), nearest.toFloat(), true,
        )
    }

    companion object {
        private const val STEP = 45f
        /** Within so many degrees it locks, lets go again, or only shows where it would lock. */
        const val LOCK = 3.5f
        const val RELEASE = 4.5f
        const val HINT = 10f

        fun degrees(x0: Float, y0: Float, x: Float, y: Float): Float {
            val d = Math.toDegrees(atan2((y0 - y).toDouble(), (x - x0).toDouble()))
            val a = (if (d < 0) d + 360 else d).toFloat()
            return if (a >= 360f) 0f else a
        }

        fun label(degrees: Float): String {
            val tenths = (degrees * 10).roundToInt() % 3600
            return "${tenths / 10}.${tenths % 10}°"
        }
    }
}

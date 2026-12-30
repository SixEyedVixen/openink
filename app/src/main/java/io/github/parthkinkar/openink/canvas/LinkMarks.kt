package io.github.parthkinkar.openink.canvas

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import io.github.parthkinkar.openink.model.Element
import io.github.parthkinkar.openink.model.LinkMarkElement
import kotlin.math.cos
import kotlin.math.sin

/**
 * Drawing and finding links on pages ([LinkMarkElement]): a thin highlight around what was linked, with
 * a tiny badge at its corner. A badge on a page by itself is only the badge, a little larger.
 */
object LinkMarks {
    private const val BLUE = 0xFF3B5BDB.toInt()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0xFFE8EDFF.toInt() }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = BLUE; strokeCap = Paint.Cap.ROUND }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0x143B5BDB }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0x8C3B5BDB.toInt(); strokeWidth = 0.6f }
    /** How far the highlight is from what was linked, points. */
    private const val PAD = 1.5f

    /** The badge's radius: much less than [LinkMarkElement.markSize], which is the room it's given. */
    fun radius(e: LinkMarkElement) = e.markSize * (if (e.isAround) 0.22f else 0.32f)

    /** Draws the badge; the canvas is at the box centre, already rotated (see ElementPainter). */
    fun draw(canvas: Canvas, e: LinkMarkElement) {
        val r = radius(e)
        val x = e.circleX
        val y = e.circleY
        if (e.isAround) {
            val box = RectF(-e.width / 2 - PAD, -e.height / 2 - PAD, x + PAD, e.height / 2 + PAD)
            val round = minOf(4f, box.height() / 3)
            canvas.drawRoundRect(box, round, round, glow)
            canvas.drawRoundRect(box, round, round, edge)
        }
        canvas.drawCircle(x, y, r, fill)
        line.strokeWidth = r * 0.14f
        canvas.drawCircle(x, y, r - line.strokeWidth / 2, line)
        // The link: the outer halves of two rounded links and the bar joining them.
        line.strokeWidth = r * 0.17f
        val h = r * 0.27f
        val out = r * 0.62f
        val gap = r * 0.16f
        val save = canvas.save()
        canvas.translate(x, y)
        for (side in 0..1) {
            canvas.drawArc(RectF(-out, -h, -out + 2 * h, h), 90f, 180f, false, line)
            canvas.drawLine(-out + h, -h, -gap, -h, line)
            canvas.drawLine(-out + h, h, -gap, h, line)
            canvas.rotate(180f)
        }
        canvas.drawLine(-r * 0.24f, 0f, r * 0.24f, 0f, line)
        canvas.restoreToCount(save)
    }

    /** Region coordinates of a badge's centre (rotation included). */
    fun circleCenter(e: LinkMarkElement): Pair<Float, Float> {
        val a = Math.toRadians(e.rotation.toDouble())
        val x = e.circleX; val y = e.circleY
        return (e.cx + x * cos(a) - y * sin(a)).toFloat() to (e.cy + x * sin(a) + y * cos(a)).toFloat()
    }

    /** The badge at (x, y) (region coordinates), with [slop] extra reach. */
    fun hit(elements: List<Element>, x: Float, y: Float, slop: Float): LinkMarkElement? =
        elements.asReversed().firstOrNull { e ->
            e is LinkMarkElement && run {
                val (cx, cy) = circleCenter(e)
                val reach = radius(e) + slop
                (x - cx) * (x - cx) + (y - cy) * (y - cy) <= reach * reach
            }
        } as LinkMarkElement?
}

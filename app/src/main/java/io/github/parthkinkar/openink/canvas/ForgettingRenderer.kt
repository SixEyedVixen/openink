package io.github.parthkinkar.openink.canvas

import android.graphics.Canvas
import android.graphics.Matrix
import androidx.ink.brush.ExperimentalInkCustomBrushApi
import androidx.ink.geometry.AffineTransform
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.InProgressStroke
import androidx.ink.strokes.Stroke
import java.util.WeakHashMap

/**
 * Draws ink as paths without piling them up. Ink's own renderer keeps the outline of every stroke it
 * ever drew for as long as the stroke exists, so a notebook with 25,000 strokes took hundreds of
 * megabytes once its pages had been seen. This one starts over with a new renderer now and then
 * ([Renewed]). Like Ink's own, for one thread at a time.
 */
@OptIn(ExperimentalInkCustomBrushApi::class)
internal class ForgettingRenderer(keep: Int, betweenFrames: Boolean, make: () -> CanvasStrokeRenderer) : CanvasStrokeRenderer {
    private val renderers = Renewed(keep, betweenFrames, make)

    /** On screen: before each frame. */
    fun frame() = renderers.frame()

    override fun draw(canvas: Canvas, stroke: Stroke, strokeToScreenTransform: AffineTransform, textureAnimationProgress: Float) =
        // The outline belongs to the shape: a copy in another colour shares it.
        renderers.of(stroke.shape).draw(canvas, stroke, strokeToScreenTransform, textureAnimationProgress)

    override fun draw(canvas: Canvas, stroke: Stroke, strokeToScreenTransform: Matrix, textureAnimationProgress: Float) =
        renderers.of(stroke.shape).draw(canvas, stroke, strokeToScreenTransform, textureAnimationProgress)

    override fun draw(canvas: Canvas, inProgressStroke: InProgressStroke, strokeToScreenTransform: AffineTransform, textureAnimationProgress: Float) =
        renderers.now.draw(canvas, inProgressStroke, strokeToScreenTransform, textureAnimationProgress)

    override fun draw(canvas: Canvas, inProgressStroke: InProgressStroke, strokeToScreenTransform: Matrix, textureAnimationProgress: Float) =
        renderers.now.draw(canvas, inProgressStroke, strokeToScreenTransform, textureAnimationProgress)
}

/**
 * Something that remembers what it was used for, made anew once that is [keep] things. For drawing
 * on screen only [betweenFrames], and not while the last frame needed much of it: with more than
 * [keep] on screen at once, every frame would have to start from nothing.
 */
internal class Renewed<T>(private val keep: Int, private val betweenFrames: Boolean, private val make: () -> T) {
    var now: T = make()
        private set
    private var known = WeakHashMap<Any, Unit>()
    private var used = 0

    fun of(thing: Any): T {
        used++
        if (known.containsKey(thing)) return now
        if (!betweenFrames && known.size >= keep) renew()
        known[thing] = Unit
        return now
    }

    fun frame() {
        if (betweenFrames && known.size >= maxOf(keep, 2 * used)) renew()
        used = 0
    }

    private fun renew() {
        now = make()
        known = WeakHashMap()
    }
}

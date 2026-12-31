package io.github.parthkinkar.openink.storage

import androidx.ink.strokes.Stroke
import io.github.parthkinkar.openink.canvas.Brushes
import io.github.parthkinkar.openink.model.Element
import io.github.parthkinkar.openink.model.StickyElement
import io.github.parthkinkar.openink.model.assetFiles
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs

/**
 * Whether two copied selections hold the same things. Where on the page they were copied, on which
 * layer and what they're called inside the notebook doesn't count; anything one can see or change does.
 */
internal object SameCopy {
    /** Moving something on the page changes its numbers a little: less than can be seen (points). */
    private const val PLACE = 0.05
    private const val OTHER = 0.001
    private val PLACES = setOf("cx", "cy", "w", "h")
    /** Names, times and the layer; pictures are compared by what's in their files. */
    private val IGNORED = setOf("id", "layerId", "asset", "members", "created", "recording", "recordedAt", "rowIds", "colIds")

    fun sameSize(aWidth: Float, aHeight: Float, bWidth: Float, bHeight: Float) = abs(aWidth - bWidth) <= PLACE && abs(aHeight - bHeight) <= PLACE

    fun same(a: ClipContent, b: ClipContent): Boolean =
        a.strokes.size == b.strokes.size && a.elements.size == b.elements.size &&
            sameElements(a.elements, b.elements) && sameInk(a.strokes, b.strokes) && samePictures(a, b)

    fun sameElements(a: List<Element>, b: List<Element>): Boolean {
        fun json(l: List<Element>) = JSONObject(ElementCodec.encode(l)).getJSONArray("elements")
        if (!same(json(a), json(b), OTHER)) return false
        // Handwriting on sticky notes isn't in there.
        return a.zip(b).all { (x, y) -> x !is StickyElement || y is StickyElement && abs(x.inkBaseWidth - y.inkBaseWidth) <= PLACE && sameInk(x.ink, y.ink) }
    }

    private fun sameInk(a: List<Stroke>, b: List<Stroke>) = a.size == b.size && a.indices.all { same(a[it], b[it]) }

    private fun same(a: Stroke, b: Stroke): Boolean {
        val p = a.brush
        val q = b.brush
        if (a.inputs.size != b.inputs.size || p.colorIntArgb != q.colorIntArgb || abs(p.size - q.size) > OTHER || Brushes.keyOf(p.family) != Brushes.keyOf(q.family)) return false
        return (0 until a.inputs.size).all { i ->
            val x = a.inputs[i]
            val y = b.inputs[i]
            abs(x.x - y.x) <= PLACE && abs(x.y - y.y) <= PLACE && abs(x.pressure - y.pressure) <= 0.02
        }
    }

    private fun samePictures(a: ClipContent, b: ClipContent): Boolean {
        val x = a.elements.flatMap { it.assetFiles }
        val y = b.elements.flatMap { it.assetFiles }
        return x.size == y.size && x.zip(y).distinct().all { (n, m) -> sameFile(File(a.assetDir, n), File(b.assetDir, m)) }
    }

    /** A file that's gone is like no other: a copy without its picture isn't kept in place of a whole one. */
    private fun sameFile(a: File, b: File): Boolean {
        if (!a.isFile || !b.isFile || a.length() != b.length()) return false
        // A picture keeps its name when it's pasted, and no two have the same one.
        if (a.name == b.name) return true
        a.inputStream().buffered().use { x ->
            b.inputStream().buffered().use { y ->
                while (true) {
                    val c = x.read()
                    if (c != y.read()) return false
                    if (c < 0) return true
                }
            }
        }
    }

    private fun same(a: Any?, b: Any?, within: Double): Boolean = when {
        a is JSONObject && b is JSONObject -> {
            val keys = (a.keys().asSequence() + b.keys().asSequence()).toSet() - IGNORED
            keys.all { a.has(it) && b.has(it) && same(a.get(it), b.get(it), if (it in PLACES) PLACE else OTHER) }
        }
        a is JSONArray && b is JSONArray -> a.length() == b.length() && (0 until a.length()).all { same(a.get(it), b.get(it), within) }
        a is Number && b is Number -> abs(a.toDouble() - b.toDouble()) <= within
        else -> a == b
    }
}

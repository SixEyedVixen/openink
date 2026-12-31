package io.github.parthkinkar.openink.storage

import io.github.parthkinkar.openink.model.TapeElement
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import androidx.ink.strokes.Stroke
import io.github.parthkinkar.openink.canvas.AssetCache
import io.github.parthkinkar.openink.canvas.Brushes
import io.github.parthkinkar.openink.canvas.ElementPainter
import io.github.parthkinkar.openink.model.Element
import io.github.parthkinkar.openink.model.ImageElement
import io.github.parthkinkar.openink.model.ShapeElement
import io.github.parthkinkar.openink.model.StickyElement
import io.github.parthkinkar.openink.model.TextElement
import io.github.parthkinkar.openink.model.assetFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

/**
 * One copied selection in the clipboard panel. [label] says what it holds ("Ink", "Picture", "3 items").
 * [recent]: also among the library's recent things ([LibraryIndex.recent]), unless it was put in a pack or taken off there.
 */
data class ClipEntry(val id: String, val time: Long, val label: String, val width: Float, val height: Float, val recent: Boolean = true) {
    fun asItem() = LibraryItem(LibraryItem.COPY + id, LibraryKind.GROUP, label, pack = "", width = width, height = height, createdAt = time)
}

/** A copied selection read back from disk, ready to paste; its pictures are in [assetDir]. */
class ClipContent(val strokes: List<Stroke>, val elements: List<Element>, val assetDir: File, val width: Float, val height: Float)

/**
 * The last [MAX] selections copied in Openink (lasso Copy / Cut), kept on this tablet across
 * notebooks and restarts: `files/clipboard/<id>/` holds `ink`, `objects.json`, `notes/` (own-note ink), `assets/` (copies of
 * its pictures, so it can still be pasted after its notebook is deleted) and `thumb.png`; the order
 * is in `index.json`. Never synced. Every disk call runs on [DiskDispatcher].
 */
class ClipboardHistory(private val root: File) {

    private val _entries = MutableStateFlow<List<ClipEntry>>(emptyList())
    /** Newest first. */
    val entries: StateFlow<List<ClipEntry>> = _entries

    private val index = File(root, "index.json")

    /** Reads the list (call once, on the disk thread). */
    fun load() {
        val list = runCatching {
            val a = JSONObject(index.readText()).getJSONArray("entries")
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                ClipEntry(o.getString("id"), o.getLong("time"), o.optString("label"), o.optDouble("w").toFloat(), o.optDouble("h").toFloat(), o.optBoolean("recent", true))
            }
        }.getOrDefault(emptyList())
        _entries.value = list.filter { File(root, it.id).isDirectory }
        dropRepeats()
    }

    /** Older versions kept the same thing again each time it was copied: only the newest of those stays. */
    private fun dropRepeats() {
        val kept = ArrayList<ClipEntry>()
        val gone = _entries.value.filter { e ->
            val again = kept.any { it.label == e.label && SameCopy.sameSize(it.width, it.height, e.width, e.height) && isSame(it, read(e.id)) }
            if (!again) kept += e
            again
        }
        if (gone.isEmpty()) return
        save(kept)
        gone.forEach { File(root, it.id).deleteRecursively() }
    }

    /** False too when either can't be read: then both stay. */
    private fun isSame(entry: ClipEntry, content: ClipContent?): Boolean =
        content != null && runCatching { read(entry.id)?.let { SameCopy.same(it, content) } }.getOrNull() == true

    fun thumbFile(id: String) = File(root, "$id/thumb.png")

    /**
     * Adds a copy (strokes/objects placed with the selection's top-left at 0,0; pictures read from
     * [sourceAssets]). The oldest entries beyond [MAX] are deleted. Something that's there already
     * isn't added again: it moves to the front.
     */
    fun add(strokes: List<Stroke>, elements: List<Element>, sourceAssets: File?, width: Float, height: Float) {
        if (strokes.isEmpty() && elements.isEmpty()) return
        val label = labelOf(strokes, elements)
        val content = ClipContent(strokes, elements, sourceAssets ?: root, width, height)
        val there = _entries.value.firstOrNull { it.label == label && SameCopy.sameSize(it.width, it.height, width, height) && isSame(it, content) }
        if (there != null) {
            save(listOf(there.copy(time = System.currentTimeMillis(), recent = true)) + _entries.value.filter { it.id != there.id })
            return
        }
        val id = UUID.randomUUID().toString()
        val dir = File(root, id).apply { mkdirs() }
        val assets = File(dir, "assets").apply { mkdirs() }
        if (sourceAssets != null) {
            for (name in elements.flatMap { it.assetFiles }.distinct()) {
                runCatching { File(sourceAssets, name).copyTo(File(assets, name), overwrite = true) }
            }
        }
        writeAtomically(File(dir, "ink")) { StrokeCodec.write(strokes, it) }
        StickyInkSidecar.save(dir, elements)
        writeAtomically(File(dir, "objects.json")) { it.write(ElementCodec.encode(elements).toByteArray()) }
        runCatching {
            val thumb = render(strokes, elements, assets, width, height)
            writeAtomically(File(dir, "thumb.png")) { thumb.compress(Bitmap.CompressFormat.PNG, 100, it) }
            thumb.recycle()
        }
        val entry = ClipEntry(id, System.currentTimeMillis(), label, width, height)
        val all = listOf(entry) + _entries.value
        all.drop(MAX).forEach { File(root, it.id).deleteRecursively() }
        save(all.take(MAX))
    }

    fun read(id: String): ClipContent? = runCatching {
        val e = _entries.value.firstOrNull { it.id == id } ?: return null
        val dir = File(root, id)
        val strokes = File(dir, "ink").inputStream().use { StrokeCodec.read(it) }
        val elements = StickyInkSidecar.merge(dir, ElementCodec.decode(File(dir, "objects.json").readText()))
        ClipContent(strokes, elements, File(dir, "assets"), e.width, e.height)
    }.getOrNull()

    fun delete(id: String) {
        File(root, id).deleteRecursively()
        save(_entries.value.filter { it.id != id })
    }

    /** Not among the library's recent things any more; it stays in the clipboard. */
    fun leaveRecent(id: String) = save(_entries.value.map { if (it.id == id) it.copy(recent = false) else it })

    fun clear() {
        _entries.value.forEach { File(root, it.id).deleteRecursively() }
        save(emptyList())
    }

    private fun save(list: List<ClipEntry>) {
        _entries.value = list
        val a = JSONArray(list.map { JSONObject().put("id", it.id).put("time", it.time).put("label", it.label).put("w", it.width.toDouble()).put("h", it.height.toDouble()).put("recent", it.recent) })
        root.mkdirs()
        writeAtomically(index) { it.write(JSONObject().put("entries", a).toString().toByteArray()) }
    }

    companion object {
        const val MAX = 20
        private const val THUMB_PX = 320f

        /** A small transparent picture of the copy, longest side [THUMB_PX]. */
        internal fun render(strokes: List<Stroke>, elements: List<Element>, assets: File, width: Float, height: Float): Bitmap {
            val pad = 6f
            val w = width + 2 * pad
            val h = height + 2 * pad
            val s = (THUMB_PX / maxOf(w, h, 1f)).coerceAtMost(3f)
            val bitmap = Bitmap.createBitmap((w * s).roundToInt().coerceAtLeast(1), (h * s).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val m = Matrix().apply { setTranslate(pad, pad); postScale(s, s) }
            canvas.setMatrix(m)
            val pictures = AssetCache(assets).blocking
            for (e in elements) if (e !is TapeElement) ElementPainter.draw(canvas, e, pictures)
            val renderer = Brushes.createOffscreenRenderer()
            io.github.parthkinkar.openink.canvas.InkOrder.draw(canvas, strokes, dark = false) { renderer.draw(canvas, it, m) }
            for (e in elements) if (e is TapeElement) ElementPainter.draw(canvas, e, pictures)
            return bitmap
        }

        fun loadThumb(file: File): Bitmap? = runCatching { BitmapFactory.decodeFile(file.path) }.getOrNull()

        /** What a copy holds, in a few words. */
        fun labelOf(strokes: List<Stroke>, elements: List<Element>): String {
            if (elements.isEmpty()) return "Ink"
            val count = strokes.size.coerceAtMost(1) + elements.size
            if (count > 1) return if (strokes.isNotEmpty()) "Ink and ${elements.size} ${if (elements.size == 1) "object" else "objects"}" else "${elements.size} objects"
            return when (elements.single()) {
                is TapeElement -> "Tape"
                is ImageElement -> "Picture"
                is StickyElement -> "Sticky note"
                is io.github.parthkinkar.openink.model.TableElement -> "Table"
                is TextElement -> "Text box"
                is ShapeElement -> "Shape"
                else -> "PDF page"
            }
        }
    }
}

package io.github.parthkinkar.openink.canvas

import io.github.parthkinkar.openink.model.LinkBox
import io.github.parthkinkar.openink.model.LinkMarkElement
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import kotlin.math.abs

/**
 * A link belongs to the things it was made from. Objects are named in the badge
 * ([LinkMarkElement.members]); ink has no names, so it carries the badge's id instead
 * ([InkMarks.linkOf]). When any of them changes, the badge's box is worked out anew from what is
 * left, and the badge goes with the last of them. Badges without members (older ones, and those put
 * on a page by themselves) are left as they are.
 */
object LinkRegions {
    /** The box of a badge at the right of [area], kept left of [limit]. */
    fun box(area: LinkBox, markSize: Float, limit: Float = Float.MAX_VALUE): LinkBox {
        val right = minOf(area.right + markSize * Flip.LINK_ROOM, limit)
        val left = minOf(area.left, right - markSize)
        val half = maxOf(area.bottom - area.top, markSize) / 2
        val middle = (area.top + area.bottom) / 2
        return LinkBox(left, middle - half, right, middle + half)
    }

    /** What [boxes] cover together; null for none. */
    fun union(boxes: List<LinkBox>): LinkBox? =
        if (boxes.isEmpty()) null else LinkBox(boxes.minOf { it.left }, boxes.minOf { it.top }, boxes.maxOf { it.right }, boxes.maxOf { it.bottom })

    /** [mark] upright around [area] (coordinates of the region it's in). */
    fun placed(mark: LinkMarkElement, area: LinkBox, limit: Float = Float.MAX_VALUE): LinkMarkElement {
        val b = box(area, mark.markSize, limit)
        val room = (b.right - area.right).coerceAtLeast(0f).takeIf { it < mark.markSize * Flip.LINK_ROOM - 0.01f }
        return mark.copy(cx = (b.left + b.right) / 2, cy = (b.top + b.bottom) / 2, width = b.right - b.left, height = b.bottom - b.top, rotation = 0f, room = room)
    }

    /** Whether [mark] is from a version that didn't save its room, and the page's edge ([limit]) left it less than usual. */
    fun squeezed(mark: LinkMarkElement, limit: Float): Boolean =
        mark.room == null && mark.rotation == 0f && mark.width > mark.markSize * 1.01f && abs(mark.cx + mark.width / 2 - limit) < 0.5f

    /**
     * Such a badge with the room it really has. [boxes]: what's on the page, by the id of its link
     * (ink) or its own (objects); if none of it names this link, it's what lies in the badge's box.
     */
    fun measured(mark: LinkMarkElement, limit: Float, boxes: List<Pair<String?, LinkBox>>): LinkMarkElement {
        if (!squeezed(mark, limit)) return mark
        val across = mark.cx - mark.width / 2..mark.cx + mark.width / 2
        val down = mark.cy - mark.height / 2..mark.cy + mark.height / 2
        val own = boxes.filter { (id, _) -> id == mark.id || id in mark.members }
            .ifEmpty { boxes.filter { (_, b) -> (b.left + b.right) / 2 in across && (b.top + b.bottom) / 2 in down } }
        val end = own.maxOfOrNull { it.second.right } ?: return mark
        val room = (mark.cx + mark.width / 2 - end).coerceAtLeast(0f)
        return if (room < mark.markSize * Flip.LINK_ROOM - 0.01f) mark.copy(room = room) else mark
    }

    /** [mark] without the objects in [taken] (they got a link of their own). */
    fun without(mark: LinkMarkElement, taken: Set<String>): LinkMarkElement =
        if (mark.members.none { it in taken }) mark else mark.copy(members = mark.members.filterNot { it in taken })

    /**
     * What becomes of a badge that a step touched. [left]: boxes of its members that still exist
     * (the badge's own region's coordinates). [lost]: the step took members away or changed them.
     * Null = the badge goes too.
     */
    fun follow(mark: LinkMarkElement, left: List<LinkBox>, lost: Boolean, limit: Float = Float.MAX_VALUE): LinkMarkElement? {
        val area = union(left) ?: return if (lost) null else mark
        return placed(mark, area, limit)
    }

    /** The copy of a badge for copied things: [ids] = old → new object ids. Members that weren't copied are left out. */
    fun copied(mark: LinkMarkElement, id: String, ids: Map<String, String>) = mark.copy(id = id, members = mark.members.mapNotNull(ids::get))
}

/** The links strokes belong to, after the other blocks of an `.ink` file. Older versions of the app don't read this far. */
object InkLinkBlock {
    private const val MAGIC = 0x4C494E4B // "LINK"

    fun write(out: DataOutputStream, links: List<String?>) {
        val distinct = links.filterNotNull().distinct()
        if (distinct.isEmpty()) return
        val index = distinct.withIndex().associate { (i, l) -> l to i }
        out.writeInt(MAGIC)
        out.writeInt(distinct.size)
        distinct.forEach(out::writeUTF)
        out.writeInt(links.count { it != null })
        links.forEachIndexed { i, l -> if (l != null) { out.writeInt(i); out.writeInt(index.getValue(l)) } }
    }

    /** The badge ids by stroke index; empty for files without them ([data] must support mark/reset). Damage here never costs the ink. */
    fun read(data: DataInputStream): Map<Int, String> = try {
        data.mark(4)
        if (data.readInt() != MAGIC) { data.reset(); emptyMap() } else {
            val ids = ArrayList<String>()
            repeat(data.readInt()) { ids += data.readUTF() }
            val out = HashMap<Int, String>()
            repeat(data.readInt()) {
                val stroke = data.readInt()
                ids.getOrNull(data.readInt())?.let { out[stroke] = it }
            }
            out
        }
    } catch (_: IOException) {
        emptyMap()
    }
}

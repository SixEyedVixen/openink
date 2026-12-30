package io.github.parthkinkar.openink.export

import io.github.parthkinkar.openink.canvas.OutlineEntry
import io.github.parthkinkar.openink.model.LinkBox
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile

/**
 * Joins PDFs written by Android's PdfDocument into one, in order. PdfDocument keeps every page
 * (and every picture on it, uncompressed) in memory until the whole file is written, so big
 * notebooks are exported in parts and joined here, holding one object in memory at a time.
 *
 * Only for PdfDocument's own output: plain objects and one classic cross-reference table. Each
 * part's objects are copied under new numbers, and its page tree is hung under a new root.
 * PdfDocument can't write an outline, so that is added here too.
 */
object PdfJoiner {

    /**
     * A tappable place: [box] on page [from] (0-based, points from its top-left corner) leads to
     * height [y] of page [to], or to the web or email address [uri].
     */
    class Link(val from: Int, val box: LinkBox, val to: Int, val y: Float, val uri: String? = null)

    /** An address as a PDF string: plain ASCII, with what would end the string escaped. */
    private fun uriText(uri: String) = buildString {
        for (b in uri.toByteArray(Charsets.UTF_8)) {
            val v = b.toInt() and 0xFF
            when {
                v == '('.code || v == ')'.code || v == '\\'.code -> append('\\').append(v.toChar())
                v in 0x21..0x7E -> append(v.toChar())
                else -> append("%%%02X".format(java.util.Locale.ROOT, v))
            }
        }
    }

    /**
     * [outline]: chapters to write into the PDF; they lead to its pages (0-based) and heights from
     * the top. [links]: places in it that lead to others.
     */
    fun join(parts: List<File>, out: OutputStream, outline: List<OutlineEntry> = emptyList(), links: List<Link> = emptyList()) {
        val w = Counting(out)
        w.text("%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n")
        val offsets = ArrayList<Long>().apply { add(0); add(0); add(0) } // 0 = unused, 1 = catalog, 2 = page tree
        val kids = ArrayList<Int>()
        var pages = 0
        val sheets = ArrayList<Leaf>()
        // The pages' numbers in the new file are needed before the first page is written.
        var last = offsets.size - 1
        if (outline.isNotEmpty() || links.isNotEmpty()) for (part in parts) RandomAccessFile(part, "r").use { file ->
            val table = readTable(file)
            val catalog = String(file.bytes(table.span(table.root)), Charsets.ISO_8859_1)
            val tree = Regex("/Pages\\s+(\\d+)\\s+0\\s+R").find(catalog)?.groupValues?.get(1)?.toInt() ?: error("No page tree")
            val shift = last
            collectPages(file, table, tree, null, 0) { id, height -> sheets += Leaf(id + shift, height) }
            last += table.size - 1
        }
        /** Page object → the numbers its links get, after everything copied from the parts. */
        val linksOn = links.withIndex().groupBy({ (_, l) -> sheets[l.from].id }, { (i, _) -> last + 1 + i })
        for (part in parts) RandomAccessFile(part, "r").use { file ->
            val table = readTable(file)
            val shift = offsets.size - 1
            repeat(table.size - 1) { offsets.add(0) }
            val catalog = String(file.bytes(table.span(table.root)), Charsets.ISO_8859_1)
            val treeId = Regex("/Pages\\s+(\\d+)\\s+0\\s+R").find(catalog)?.groupValues?.get(1)?.toInt() ?: error("No page tree")
            for (id in 1 until table.size) {
                if (id == table.root || table.offsets[id] <= 0) continue
                var body = file.bytes(table.span(id))
                if (id == treeId) {
                    val text = String(body, Charsets.ISO_8859_1)
                    pages += Regex("/Count\\s+(\\d+)").find(text)?.groupValues?.get(1)?.toInt() ?: error("No page count")
                    kids += id + shift
                }
                body = renumber(body, shift)
                if (id == treeId) body = addParent(body)
                linksOn[id + shift]?.let { ids -> body = withEntry(body, "/Annots [${ids.joinToString(" ") { "$it 0 R" }}]") }
                offsets[id + shift] = w.count
                w.write(body)
                if (body.last() != '\n'.code.toByte()) w.text("\n")
            }
        }
        for (l in links) {
            val on = sheets[l.from]
            val to = sheets.getOrNull(l.to)?.takeIf { l.uri == null }
            fun n(v: Float) = "%.2f".format(java.util.Locale.ROOT, v)
            offsets += w.count
            w.text(
                "${offsets.size - 1} 0 obj\n<</Type /Annot/Subtype /Link/Border [0 0 0]" +
                    "/Rect [${n(l.box.left)} ${n(on.height - l.box.bottom)} ${n(l.box.right)} ${n(on.height - l.box.top)}]" +
                    (if (to != null) "/Dest [${to.id} 0 R /XYZ null ${n((to.height - l.y).coerceIn(0f, to.height))} null]" else "/A <</S /URI/URI (${uriText(l.uri.orEmpty())})>>") +
                    ">>\nendobj\n",
            )
        }
        offsets[1] = w.count
        val outlineId = offsets.size
        val chapters = if (outline.isEmpty()) emptyList() else outlineObjects(outline, sheets, outlineId)
        w.text("1 0 obj\n<</Type /Catalog\n/Pages 2 0 R${if (chapters.isEmpty()) "" else "\n/Outlines $outlineId 0 R"}>>\nendobj\n")
        offsets[2] = w.count
        w.text("2 0 obj\n<</Type /Pages\n/Count $pages\n/Kids [${kids.joinToString(" ") { "$it 0 R" }}]>>\nendobj\n")
        chapters.forEachIndexed { i, body ->
            offsets += w.count
            w.text("${outlineId + i} 0 obj\n$body\nendobj\n")
        }
        val start = w.count
        w.text("xref\n0 ${offsets.size}\n0000000000 65535 f \n")
        for (i in 1 until offsets.size) {
            w.text(if (offsets[i] > 0) "%010d 00000 n \n".format(java.util.Locale.ROOT, offsets[i]) else "0000000000 65535 f \n")
        }
        w.text("trailer\n<</Size ${offsets.size}\n/Root 1 0 R>>\nstartxref\n$start\n%%EOF\n")
        w.flush()
    }

    /** A page in the new file: its object's number and its height in points. */
    private class Leaf(val id: Int, val height: Float)

    /** The pages of a part in order; its page tree may have branches, which pass their size on. */
    private fun collectPages(file: RandomAccessFile, table: Table, id: Int, inherited: Float?, depth: Int, add: (Int, Float) -> Unit) {
        check(depth < 40) { "Page tree too deep" }
        val text = String(file.bytes(table.span(id)), Charsets.ISO_8859_1)
        val height = Regex("/MediaBox\\s*\\[\\s*\\S+\\s+\\S+\\s+\\S+\\s+([\\d.]+)").find(text)?.groupValues?.get(1)?.toFloatOrNull() ?: inherited
        val kids = Regex("/Kids\\s*\\[([^]]*)]").find(text)?.groupValues?.get(1) ?: return add(id, height ?: error("No page size"))
        Regex("(\\d+)\\s+0\\s+R").findAll(kids).forEach { collectPages(file, table, it.groupValues[1].toInt(), height, depth + 1, add) }
    }

    /** The outline as PDF objects numbered from [first] on, the outline itself first; chapters are folded. */
    private fun outlineObjects(outline: List<OutlineEntry>, sheets: List<Leaf>, first: Int): List<String> {
        val out = ArrayList<String>().apply { add("") }
        fun size(e: OutlineEntry): Int = 1 + e.children.sumOf(::size)
        /** Writes a level and returns the numbers of its first and last entry. */
        fun level(entries: List<OutlineEntry>, parent: Int): Pair<Int, Int> {
            var id = first + out.size
            val ids = entries.map { e -> id.also { id += size(e) } }
            entries.forEachIndexed { i, e ->
                val at = out.size
                out += ""
                val under = if (e.children.isEmpty()) "" else level(e.children, ids[i]).let { (a, b) -> "/First $a 0 R/Last $b 0 R/Count -${e.children.size}" }
                val title = (byteArrayOf(-2, -1) + e.title.toByteArray(Charsets.UTF_16BE)).joinToString("") { "%02X".format(java.util.Locale.ROOT, it) }
                val to = sheets[e.page]
                val place = e.y?.let { "/XYZ null ${"%.2f".format(java.util.Locale.ROOT, (to.height - it).coerceIn(0f, to.height))} null" } ?: "/Fit"
                out[at] = "<</Title <$title>/Parent $parent 0 R/Dest [${to.id} 0 R $place]" +
                    (if (i > 0) "/Prev ${ids[i - 1]} 0 R" else "") + (if (i < ids.lastIndex) "/Next ${ids[i + 1]} 0 R" else "") + "$under>>"
            }
            return ids.first() to ids.last()
        }
        val (a, b) = level(outline, first)
        out[0] = "<</Type /Outlines/First $a 0 R/Last $b 0 R/Count ${outline.size}>>"
        return out
    }

    /** Where each object of a part starts; an object ends where the next one (or the table) starts. */
    internal class Table(val offsets: LongArray, val root: Int, tableStart: Long) {
        private val starts = (offsets.filter { it > 0 } + tableStart).sorted()
        val size get() = offsets.size
        fun span(id: Int): Pair<Long, Long> {
            val from = offsets[id]
            return from to starts[starts.binarySearch(from) + 1]
        }
    }

    internal fun readTable(file: RandomAccessFile): Table {
        val tail = String(file.bytes(maxOf(0L, file.length() - 1024) to file.length()), Charsets.ISO_8859_1)
        val start = Regex("startxref\\s+(\\d+)").findAll(tail).last().groupValues[1].toLong()
        val text = String(file.bytes(start to file.length()), Charsets.ISO_8859_1)
        val head = Regex("^xref\\s+0\\s+(\\d+)\\s+").find(text) ?: error("Not a plain cross-reference table")
        val offsets = LongArray(head.groupValues[1].toInt())
        val entries = Regex("(\\d{10}) (\\d{5}) ([nf])").findAll(text, head.range.last + 1).iterator()
        for (i in offsets.indices) {
            val m = entries.next()
            if (m.groupValues[3] == "n") offsets[i] = m.groupValues[1].toLong()
        }
        val root = Regex("/Root\\s+(\\d+)\\s+0\\s+R").find(text, text.lastIndexOf("trailer"))?.groupValues?.get(1)?.toInt() ?: error("No root")
        return Table(offsets, root, start)
    }

    /**
     * Adds [shift] to the object's own number and to every reference ("12 0 R") in it. Text in
     * brackets and the data of a stream are copied as they are.
     */
    internal fun renumber(obj: ByteArray, shift: Int): ByteArray {
        val out = ByteArrayOutputStream(obj.size + 64)
        var i = 0
        var own = true
        fun at(p: Int) = if (p < obj.size) obj[p].toInt().toChar() else ' '
        while (i < obj.size) {
            val c = at(i)
            when {
                c == '(' -> {
                    val from = i
                    var depth = 0
                    do {
                        when (at(i)) { '\\' -> i++; '(' -> depth++; ')' -> depth-- }
                        i++
                    } while (depth > 0 && i < obj.size)
                    i = minOf(i, obj.size)
                    out.write(obj, from, i - from)
                }
                c in '0'..'9' && (i == 0 || at(i - 1).let { it.isWhitespace() || it == '[' }) -> {
                    val from = i
                    while (at(i) in '0'..'9') i++
                    val digits = String(obj, from, i - from, Charsets.ISO_8859_1)
                    val reference = at(i) == ' ' && at(i + 1) == '0' && at(i + 2) == ' ' && at(i + 3) == 'R' && !at(i + 4).isLetterOrDigit()
                    if (own || reference) out.write((digits.toInt() + shift).toString().toByteArray()) else out.write(obj, from, i - from)
                    own = false
                }
                c == 's' && at(i - 1).isWhitespace() && at(i + 6).let { it == '\n' || it == '\r' } && String(obj, i, 6, Charsets.ISO_8859_1) == "stream" -> {
                    out.write(obj, i, obj.size - i)
                    i = obj.size
                }
                else -> { out.write(obj[i].toInt()); i++ }
            }
        }
        return out.toByteArray()
    }

    /** A part's page tree becomes a branch of the new one (object 2). */
    private fun addParent(tree: ByteArray): ByteArray = withEntry(tree, "/Parent 2 0 R")

    /** An object's dictionary with one more entry at its start. */
    internal fun withEntry(obj: ByteArray, entry: String): ByteArray {
        val text = String(obj, Charsets.ISO_8859_1)
        val at = text.indexOf("<<") + 2
        return (text.substring(0, at) + entry + "\n" + text.substring(at)).toByteArray(Charsets.ISO_8859_1)
    }

    internal fun RandomAccessFile.bytes(span: Pair<Long, Long>): ByteArray {
        seek(span.first)
        return ByteArray((span.second - span.first).toInt()).also { readFully(it) }
    }

    private class Counting(private val out: OutputStream) {
        var count = 0L
        fun write(b: ByteArray) { out.write(b); count += b.size }
        fun text(s: String) = write(s.toByteArray(Charsets.ISO_8859_1))
        fun flush() = out.flush()
    }
}

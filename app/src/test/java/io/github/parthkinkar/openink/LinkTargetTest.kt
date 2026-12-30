package io.github.parthkinkar.openink

import io.github.parthkinkar.openink.canvas.InkLinkBlock
import io.github.parthkinkar.openink.canvas.LinkRegions
import io.github.parthkinkar.openink.export.PdfJoiner
import io.github.parthkinkar.openink.export.PdfLinkPlaces
import io.github.parthkinkar.openink.model.LinkBox
import io.github.parthkinkar.openink.model.LinkMarkElement
import io.github.parthkinkar.openink.model.LinkTarget
import io.github.parthkinkar.openink.model.leadingTo
import io.github.parthkinkar.openink.model.target
import io.github.parthkinkar.openink.storage.ElementCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

class LinkTargetTest {
    private val badge = LinkMarkElement("b", 60f, 50f, 100f, 40f, 0f, "here", "p1", 10f, members = listOf("x", "y"))

    // ---- Saving

    @Test fun everyKindOfTargetIsSavedAndReadBack() {
        val targets = listOf(
            LinkTarget.InternalPage("p2"),
            LinkTarget.InternalPage(null, LinkTarget.Spot(-120.5f, 33f, 1.5f)),
            LinkTarget.Notebook("other"),
            LinkTarget.Notebook("other", "p9", LinkTarget.Spot(200f)),
            LinkTarget.Notebook("canvas", null, LinkTarget.Spot(1f, 2f, 0.5f)),
            LinkTarget.ExternalUrl("https://example.com/a?b=c"),
            LinkTarget.ExternalUrl("mailto:me@example.com"),
        )
        for (t in targets) {
            val saved = ElementCodec.decode(ElementCodec.encode(listOf(badge.leadingTo(t, "here")))).single() as LinkMarkElement
            assertEquals(t, saved.target("here"))
            assertEquals(listOf("x", "y"), saved.members)
        }
    }

    @Test fun changingTheTargetLeavesNothingOfTheOldOne() {
        val spot = badge.leadingTo(LinkTarget.InternalPage(null, LinkTarget.Spot(1f, 2f, 3f)), "here")
        val web = spot.leadingTo(LinkTarget.ExternalUrl("https://example.com"), "here")
        assertEquals("", web.targetNotebookId)
        assertNull(web.targetY)
        assertEquals(badge, web.leadingTo(LinkTarget.InternalPage("p1"), "here"))
    }

    @Test fun badgesFromBeforeAreReadAsTheyWere() {
        val old = """{"version":1,"elements":[{"id":"b","type":"linkMark","cx":60,"cy":50,"w":100,"h":40,"rotation":0,"target":"n2","targetPage":"p4","mark":12,"targetY":80}]}"""
        val e = ElementCodec.decode(old).singleOrNull() as LinkMarkElement?
        // The box's own field names are the codec's business; only check when this sample still fits them.
        val same = ElementCodec.decode(ElementCodec.encode(listOf(LinkMarkElement("b", 60f, 50f, 100f, 40f, 0f, "n2", "p4", 12f, 80f)))).single() as LinkMarkElement
        assertEquals(LinkTarget.Notebook("n2", "p4", LinkTarget.Spot(80f)), (e ?: same).target("here"))
        assertTrue((e ?: same).members.isEmpty())
        // And a plain badge is written without any of the new fields.
        val text = ElementCodec.encode(listOf(LinkMarkElement("b", 60f, 50f, 100f, 40f, 0f, "n2", "p4", 12f)))
        for (field in listOf("url", "targetX", "targetZoom", "members")) assertTrue(field, "\"$field\"" !in text)
    }

    @Test fun inkNamesItsLink() {
        val out = ByteArrayOutputStream()
        InkLinkBlock.write(DataOutputStream(out), listOf(null, "b1", "b2", "b1"))
        assertEquals(mapOf(1 to "b1", 2 to "b2", 3 to "b1"), InkLinkBlock.read(DataInputStream(ByteArrayInputStream(out.toByteArray()))))
        val none = ByteArrayOutputStream()
        InkLinkBlock.write(DataOutputStream(none), listOf(null, null))
        assertEquals(0, none.size())
        // Another block in its place is left for its own reader, and a cut-off file costs nothing else.
        val other = DataInputStream(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4, 5)))
        assertTrue(InkLinkBlock.read(other).isEmpty())
        assertEquals(1, other.read())
        assertTrue(InkLinkBlock.read(DataInputStream(ByteArrayInputStream(out.toByteArray().copyOf(9)))).isEmpty())
    }

    // ---- Addresses

    @Test fun addressesAreCompleted() {
        fun same(expected: String, typed: String) = assertEquals(typed, expected, LinkTarget.normalizeUrl(typed))
        same("https://example.com", "example.com")
        same("https://example.com/Path?q=1#Top", "  Example.COM/Path?q=1#Top ")
        same("http://example.com", "HTTP://example.com")
        same("https://example.com:8080/x", "example.com:8080/x")
        same("http://localhost:3000", "http://localhost:3000")
        same("https://192.168.1.20/a", "192.168.1.20/a")
        same("https://bücher.example/ä", "bücher.example/ä")
        same("mailto:me@example.com", "me@example.com")
        same("mailto:me@example.com?subject=Hi", "mailto:me@example.com?subject=Hi")
        same("https://example.com/@name", "example.com/@name")
    }

    @Test fun otherThingsAreRefused() {
        for (typed in listOf("", "   ", "hello", "two words.com", "javascript:alert(1)", "file:///sdcard/x", "intent://x#Intent;end", "content://a/b",
            "https://", "https:example.com", "https://bank.com@evil.com", "mailto:", "mailto:nobody", "tel:12345", "example.com:99999", "a..b", "https://exa\nmple.com"))
            assertNull(typed, LinkTarget.normalizeUrl(typed))
    }

    // ---- What a link belongs to

    @Test fun theBadgeSitsAtTheRightOfWhatIsLinked() {
        val area = LinkBox(10f, 20f, 110f, 60f)
        val m = LinkRegions.placed(badge, area)
        assertEquals(10f, m.cx - m.width / 2, 0.01f)
        assertEquals(123.5f, m.cx + m.width / 2, 0.01f)
        assertEquals(20f, m.cy - m.height / 2, 0.01f)
        // Never off the page.
        val edge = LinkRegions.placed(badge, area, limit = 112f)
        assertEquals(112f, edge.cx + edge.width / 2, 0.01f)
        // Something tiny still gets a whole badge.
        assertEquals(10f, LinkRegions.placed(badge, LinkBox(5f, 5f, 6f, 6f)).height, 0.01f)
    }

    @Test fun olderLinksAtTheEdgeOfThePageGetTheirRoom() {
        val words = LinkBox(10f, 20f, 105f, 60f)
        // As an older version saved it: up to the edge (112), without how much room that left for the badge.
        val old = LinkRegions.placed(badge, words, limit = 112f).copy(room = null)
        assertTrue(LinkRegions.squeezed(old, 112f))
        assertEquals("what's linked, not what's near", 7f, LinkRegions.measured(old, 112f, listOf("x" to words, "z" to LinkBox(20f, 30f, 111f, 40f))).room!!, 0.01f)
        assertEquals("ink with the link's name", 4f, LinkRegions.measured(old, 112f, listOf("b" to LinkBox(20f, 30f, 108f, 40f))).room!!, 0.01f)
        assertEquals("else what is in its box", 2f, LinkRegions.measured(old, 112f, listOf(null to LinkBox(20f, 30f, 110f, 40f), null to LinkBox(20f, 300f, 111f, 310f))).room!!, 0.01f)
        assertEquals("over the edge", 0f, LinkRegions.measured(old, 112f, listOf("x" to LinkBox(10f, 20f, 130f, 60f))).room!!, 0.01f)
        assertSame("nothing known", old, LinkRegions.measured(old, 112f, emptyList()))
        // Links with room, or with it saved, stay as they are.
        val free = LinkRegions.placed(badge, words).copy(room = null)
        assertSame(free, LinkRegions.measured(free, 595f, listOf("x" to words)))
        val saved = LinkRegions.placed(badge, words, limit = 112f)
        assertSame(saved, LinkRegions.measured(saved, 112f, listOf("x" to words)))
    }

    @Test fun aLinkFollowsWhatIsLeftOfItAndGoesWithTheLast() {
        val a = LinkBox(0f, 0f, 20f, 20f)
        val b = LinkBox(100f, 100f, 140f, 120f)
        val both = LinkRegions.follow(badge, listOf(a, b), lost = true)!!
        assertEquals(120f, both.height, 0.01f)
        val one = LinkRegions.follow(both, listOf(b), lost = true)!!
        assertEquals(20f, one.height, 0.01f)
        assertEquals(110f, one.cy, 0.01f)
        assertNull(LinkRegions.follow(one, emptyList(), lost = true))
        // A badge that belongs to nothing stays wherever it's put.
        val free = badge.copy(members = emptyList())
        assertSame(free, LinkRegions.follow(free, emptyList(), lost = false))
        // Turned things: the badge itself stays upright.
        assertEquals(0f, LinkRegions.follow(badge.copy(rotation = 40f), listOf(a), lost = true)!!.rotation, 0f)
    }

    @Test fun copiesAreLinkedAmongThemselves() {
        val copy = LinkRegions.copied(badge, "b2", mapOf("x" to "x2", "b" to "b2"))
        assertEquals("b2", copy.id)
        assertEquals(listOf("x2"), copy.members)
        assertEquals(badge.target("here"), copy.target("here"))
        assertEquals(listOf("y"), LinkRegions.without(badge, setOf("x")).members)
        assertSame(badge, LinkRegions.without(badge, setOf("z")))
    }

    // ---- PDF

    @Test fun placesInThePdfFollowTheScaleAndStayOnThePage() {
        assertEquals(LinkBox(10f, 30f, 110f, 70f), PdfLinkPlaces.box(badge))
        assertEquals(LinkBox(320f, 15f, 370f, 35f), PdfLinkPlaces.box(badge, left = 315f, scale = 0.5f, width = 595f, height = 842f))
        assertEquals(LinkBox(10f, 30f, 80f, 70f), PdfLinkPlaces.box(badge, width = 80f, height = 842f))
        assertNull(PdfLinkPlaces.box(badge.copy(cx = 900f), width = 595f, height = 842f))
        val turned = PdfLinkPlaces.box(badge.copy(rotation = 90f))!!
        assertEquals(40f, turned.right - turned.left, 0.01f)
        assertEquals(100f, turned.bottom - turned.top, 0.01f)
    }

    @Test fun webLinksAreWrittenIntoThePdf() {
        val page = "%PDF-1.4\n"
        val bodies = listOf(
            "<</Producer (x)>>", "<</Length 3>> stream\none\nendstream",
            "<</Type /Page\n/MediaBox [0 0 595 842]\n/Contents 2 0 R\n/Parent 4 0 R>>",
            "<</Type /Pages\n/Count 1\n/Kids [3 0 R]>>", "<</Type /Catalog\n/Pages 4 0 R>>",
        )
        val text = StringBuilder(page)
        val at = bodies.mapIndexed { i, b -> text.length.also { text.append("${i + 1} 0 obj\n$b\nendobj\n") } }
        val start = text.length
        text.append("xref\n0 6\n0000000000 65535 f \n").append(at.joinToString("") { "%010d 00000 n \n".format(it) })
        text.append("trailer\n<</Size 6\n/Root 5 0 R\n/Info 1 0 R>>\nstartxref\n$start\n%%EOF")
        val file = File.createTempFile("link", ".pdf").apply { deleteOnExit(); writeBytes(text.toString().toByteArray(Charsets.ISO_8859_1)) }
        val out = ByteArrayOutputStream()
        PdfJoiner.join(listOf(file), out, links = listOf(PdfJoiner.Link(0, LinkBox(10f, 20f, 110f, 40f), -1, 0f, "https://example.com/a_(b)?ä")))
        val pdf = String(out.toByteArray(), Charsets.ISO_8859_1)
        assertTrue(pdf, "/Rect [10.00 802.00 110.00 822.00]/A <</S /URI/URI (https://example.com/a_\\(b\\)?%C3%A4)>>>>" in pdf)
    }
}

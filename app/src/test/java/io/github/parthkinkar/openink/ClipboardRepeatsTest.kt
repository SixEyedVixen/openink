package io.github.parthkinkar.openink

import io.github.parthkinkar.openink.model.Element
import io.github.parthkinkar.openink.model.ImageElement
import io.github.parthkinkar.openink.model.ShapeElement
import io.github.parthkinkar.openink.model.ShapeKind
import io.github.parthkinkar.openink.storage.ClipboardHistory
import io.github.parthkinkar.openink.storage.SameCopy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Copying the same thing again moves it to the front of the clipboard and the library's recent things. */
class ClipboardRepeatsTest {
    private val base = Files.createTempDirectory("clips").toFile()
    @After fun clean() { base.deleteRecursively() }

    private val clips = File(base, "clipboard")
    private fun circle(id: String = "a", at: Float = 20f, size: Float = 40f, colour: Int = 0xFFFFFFFF.toInt()) =
        ShapeElement(id, at, at, size, size, 0f, ShapeKind.ELLIPSE, colour, 3f, null)
    private fun ClipboardHistory.copy(e: Element, assets: File? = null) = add(emptyList(), listOf(e), assets, e.width, e.height)
    private fun ClipboardHistory.ids() = entries.value.map { it.id }

    @Test fun theSameThingIsThereOnce() {
        val h = ClipboardHistory(clips)
        h.copy(circle()); val first = h.ids().single()
        h.copy(circle(colour = 0xFFE03131.toInt())); val red = h.ids().first()
        assertEquals(listOf(red, first), h.ids())
        // A pasted one has another name, and its place is a little off.
        h.copy(circle(id = "b", at = 20.004f))
        assertEquals("to the front", listOf(first, red), h.ids())
        assertEquals("kept", listOf(first, red), ClipboardHistory(clips).also { it.load() }.ids())
        assertEquals(setOf(first, red), clips.listFiles()!!.filter { it.isDirectory }.map { it.name }.toSet())
    }

    @Test fun takenOffRecentItIsBackWhenCopiedAgain() {
        val h = ClipboardHistory(clips)
        h.copy(circle()); h.leaveRecent(h.ids().single()); h.copy(circle())
        assertEquals(listOf(true), h.entries.value.map { it.recent })
    }

    @Test fun whatCanBeSeenToDifferStays() {
        val c = circle()
        for (other in listOf(circle(size = 41f), circle(colour = 0xFFFFFFFE.toInt()), c.copy(strokeWidth = 4f), c.copy(fillArgb = 0x33FFFFFF), c.copy(shape = ShapeKind.RECTANGLE), c.copy(locked = true)))
            assertFalse("$other", SameCopy.sameElements(listOf(c), listOf(other)))
        assertFalse(SameCopy.sameElements(listOf(c), listOf(c, c)))
        assertTrue(SameCopy.sameElements(listOf(c), listOf(c.copy(id = "z"))))
    }

    @Test fun picturesAreComparedByWhatIsInThem() {
        val from = File(base, "from").apply { mkdirs() }
        File(from, "one.png").writeText("a cat"); File(from, "same.png").writeText("a cat"); File(from, "dog.png").writeText("a dog")
        fun picture(name: String) = ImageElement("p", 10f, 10f, 20f, 20f, 0f, name)
        val h = ClipboardHistory(clips)
        h.copy(picture("one.png"), from); h.copy(picture("same.png"), from)
        assertEquals(1, h.ids().size)
        h.copy(picture("dog.png"), from)
        assertEquals(2, h.ids().size)
        h.copy(picture("lost.png"), from); h.copy(picture("lost.png"), from)
        assertEquals("nothing to compare", 4, h.ids().size)
    }

    @Test fun repeatsFromBeforeGoWhenTheListIsRead() {
        val h = ClipboardHistory(clips)
        h.copy(circle()); val old = h.ids().single()
        h.copy(circle(size = 60f)); val big = h.ids().first()
        // As an older version left it: the same circle once more, newer.
        File(clips, old).copyRecursively(File(clips, "newer"))
        val index = File(clips, "index.json")
        index.writeText(index.readText().replaceFirst("\"entries\":[", "\"entries\":[{\"id\":\"newer\",\"time\":9,\"label\":\"Shape\",\"w\":40,\"h\":40},"))
        val again = ClipboardHistory(clips).also { it.load() }
        assertEquals(listOf("newer", big), again.ids())
        assertFalse(File(clips, old).exists())
    }
}

package io.github.parthkinkar.openink

import io.github.parthkinkar.openink.storage.ViewStates
import io.github.parthkinkar.openink.storage.ViewStates.ViewState
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The slim Pages bar preference lives beside the tablet's viewport, not in the notebook. */
class ViewStatesTest {
    private fun withFile(test: (File) -> Unit) {
        val dir = kotlin.io.path.createTempDirectory("openink-view-states").toFile()
        try {
            test(File(dir, "view_states.json"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun aNewOrOlderNotebookStartsWithTheBarClosed() = withFile { file ->
        assertNull(ViewStates(file).get("new"))
        // Existing installations have no pagesRailOpen key. The original view must still restore.
        file.writeText("""{"old":{"region":"p24","x":12.5,"y":-9.25,"zoom":1.5,"zoomLocked":true}}""")
        val old = ViewStates(file).get("old")!!
        assertFalse(old.pagesRailOpen)
        assertEquals(ViewState("p24", 12.5f, -9.25f, 1.5f, zoomLocked = true), old)
    }

    @Test fun changingOnlyTheRailPreferenceRoundTripsAndKeepsTheView() = withFile { file ->
        val base = ViewState("p247", 42f, 60.5f, 2f, zoomLocked = true)
        val states = ViewStates(file)
        states.put("pdf", base)
        states.put("pdf", base.copy(pagesRailOpen = true))
        val reopened = ViewStates(file).get("pdf")!!
        assertEquals(base.copy(pagesRailOpen = true), reopened)
        val json = JSONObject(file.readText()).getJSONObject("pdf")
        assertTrue(json.getBoolean("pagesRailOpen"))
        assertTrue(json.getBoolean("zoomLocked"))
        assertEquals("p247", json.getString("region"))

        // Closing removes only the optional key; the file is still readable by older builds.
        states.put("pdf", base.copy(pagesRailOpen = false))
        assertEquals(base, ViewStates(file).get("pdf"))
        assertFalse(JSONObject(file.readText()).getJSONObject("pdf").has("pagesRailOpen"))
    }

    @Test fun eachNotebookAndItsSideNotesKeepTheirOwnPreference() = withFile { file ->
        val openPdf = ViewState("first", 2f, 3f, 1f, pagesRailOpen = true)
        val closedNotes = ViewState("notes1", 4f, 5f, 0.8f, zoomLocked = true)
        val canvas = ViewState(null, -100f, -200f, 2f)
        val states = ViewStates(file)
        states.put("pdf", openPdf)
        states.put("notes", closedNotes)
        states.put("canvas", canvas)

        val reopened = ViewStates(file)
        assertEquals(openPdf, reopened.get("pdf"))
        assertEquals(closedNotes, reopened.get("notes"))
        assertEquals(canvas, reopened.get("canvas"))
        // Existing notebook cleanup removes this local preference with the old viewport entry.
        reopened.remove(listOf("pdf", "missing"))
        val again = ViewStates(file)
        assertNull(again.get("pdf"))
        assertEquals(closedNotes, again.get("notes"))
        assertEquals(canvas, again.get("canvas"))
    }

    @Test fun malformedOptionalPreferenceDefaultsClosedWithoutLosingTheView() = withFile { file ->
        file.writeText("""{"pdf":{"region":"p5","x":5,"y":6,"zoom":1.25,"zoomLocked":true,"pagesRailOpen":"invalid"}}""")
        assertEquals(ViewState("p5", 5f, 6f, 1.25f, zoomLocked = true), ViewStates(file).get("pdf"))
    }

    @Test fun savedViewCanMoveWhileKeepingTheRailPreference() = withFile { file ->
        val first = ViewState("p1", 10f, 20f, 1.5f, pagesRailOpen = true)
        val next = first.copy(regionKey = "p25", x = 40f, y = 60f, zoom = 2f)
        ViewStates(file).apply {
            put("pdf", first)
            put("pdf", next)
        }
        assertEquals(next, ViewStates(file).get("pdf"))
        assertTrue(ViewStates(file).get("pdf")!!.pagesRailOpen)
    }
}

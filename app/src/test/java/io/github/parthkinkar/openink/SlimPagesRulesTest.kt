package io.github.parthkinkar.openink

import io.github.parthkinkar.openink.ui.PagesBarSize
import io.github.parthkinkar.openink.ui.SlimPagesFollow
import io.github.parthkinkar.openink.ui.SlimPagesIndex
import io.github.parthkinkar.openink.ui.SlimPagesThumbnails
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlimPagesRulesTest {
    private val pages = SlimPagesIndex(listOf("a", "b", "c", "d", "e"))

    @Test fun navigationUsesTheCurrentIndexOfTheStablePageId() {
        assertEquals(1, pages.indexOf("b"))
        assertEquals(3, SlimPagesIndex(listOf("e", "a", "d", "b", "c")).indexOf("b"))
        assertNull(SlimPagesIndex(listOf("a", "c")).indexOf("b"))
        assertNull(SlimPagesIndex(listOf("a", "a", "b")).indexOf("a"))
        assertNull(SlimPagesIndex(listOf("", "b")).indexOf(""))
        assertNull(pages.indexOf(null))
    }

    @Test fun documentPageChangeScrollsOnlyWhenThePageIsOffScreen() {
        val follow = SlimPagesFollow()
        assertNull(follow.observe("b", pages, setOf("a", "b"), false))
        assertNull(follow.observe("b", pages, setOf("d", "e"), false))
        assertEquals(2, follow.observe("c", pages, setOf("d", "e"), false))
        assertNull(follow.observe("c", pages, setOf("d", "e"), false))
        assertNull(follow.observe("d", pages, setOf("c", "d"), false))
    }

    @Test fun firstLayoutWaitsForRealVisibleItemsAndUsesLatestDocumentPage() {
        val follow = SlimPagesFollow()
        assertNull(follow.observe("d", pages, emptySet(), false))
        assertNull(follow.observe("e", pages, setOf("stale-page"), false))
        assertEquals(4, follow.observe("e", pages, setOf("a", "b"), false))
        assertNull(follow.observe("e", pages, setOf("a", "b"), false))
    }

    @Test fun userBrowsingDoesNotCauseNavigationOrSnapBack() {
        val follow = SlimPagesFollow()
        assertNull(follow.observe("a", pages, setOf("a", "b"), false))
        assertNull(follow.observe("a", pages, setOf("c", "d"), true))
        assertNull(follow.observe("a", pages, setOf("c", "d"), false))
        assertNull(follow.observe("b", pages, setOf("d", "e"), true))
        assertNull(follow.observe("b", pages, setOf("d", "e"), false))
        assertEquals(2, follow.observe("c", pages, setOf("d", "e"), false))
    }

    @Test fun browsingCancelsAnInitialFollowWaitingForLayout() {
        val follow = SlimPagesFollow()
        assertNull(follow.observe("e", pages, emptySet(), false))
        assertNull(follow.observe("e", pages, setOf("a"), true))
        assertNull(follow.observe("e", pages, setOf("a"), false))
        assertEquals(3, follow.observe("d", pages, setOf("a"), false))
    }

    @Test fun reorderWithoutDocumentChangeDoesNotMakeTheRailJump() {
        val follow = SlimPagesFollow()
        assertNull(follow.observe("a", pages, setOf("a", "b"), false))
        val reordered = SlimPagesIndex(listOf("b", "c", "d", "e", "a"))
        assertNull(follow.observe("a", reordered, setOf("b", "c"), false))
        assertEquals(3, follow.observe("e", reordered, setOf("b", "c"), false))
    }

    @Test fun currentPageCanChangeBeforeThePageListCatchesUp() {
        val follow = SlimPagesFollow()
        assertNull(follow.observe("new", pages, setOf("a", "b"), false))
        val updated = SlimPagesIndex(listOf("a", "b", "new", "c"))
        assertEquals(2, follow.observe("new", updated, setOf("a", "b"), false))
        assertNull(follow.observe("new", updated, setOf("a", "b"), false))
        assertNull(follow.observe(null, updated, setOf("a", "b"), false))
        assertEquals(2, follow.observe("new", updated, setOf("a", "b"), false))
    }

    @Test fun onlyVisibleCardsOfA500PagePdfCanRequestImages() {
        val pages = (1..500).map { "p$it" }
        val images = SlimPagesThumbnails()
        images.sync(SlimPagesIndex(pages))
        val visible = setOf("p250", "p251", "p252", "p253")
        val requested = pages.mapNotNull { images.request(it, visible, 140) }
        assertEquals(visible, requested.map { it.pageId }.toSet())
        assertEquals(4, requested.size)
        assertNull(images.request("p1", visible, 140))
        assertNull(images.request("p251", visible, 0))
        assertNull(images.request("unknown", setOf("unknown"), 140))
    }

    @Test fun thumbnailsBoundBothPixelEdgesEvenForUnusuallyTallPages() {
        assertEquals(140, SlimPagesThumbnails.boundedWidth(140, 600f, 800f))
        assertEquals(360, SlimPagesThumbnails.boundedWidth(1000, 600f, 800f))
        assertEquals(480, SlimPagesThumbnails.boundedWidth(1000, 800f, 600f))
        assertEquals(48, SlimPagesThumbnails.boundedWidth(140, 100f, 1000f))
        assertNull(SlimPagesThumbnails.boundedWidth(140, 1f, 1000f))
        assertNull(SlimPagesThumbnails.boundedWidth(140, Float.NaN, 800f))
        assertNull(SlimPagesThumbnails.boundedWidth(140, 600f, 0f))
        assertNull(SlimPagesThumbnails.boundedWidth(0, 600f, 800f))
        assertNull(SlimPagesThumbnails.boundedWidth(140, Float.MIN_VALUE, Float.MIN_VALUE))
        assertNull(SlimPagesThumbnails.boundedWidth(140, Float.POSITIVE_INFINITY, 800f))
        val images = SlimPagesThumbnails()
        images.sync(pages)
        assertNull(images.request("a", setOf("a"), 481))
    }

    @Test fun modifyingOnePageDoesNotInvalidateItsNeighbours() {
        val images = SlimPagesThumbnails()
        val visible = setOf("a", "b", "c")
        images.sync(pages)
        val a = images.request("a", visible, 140)!!
        val b = images.request("b", visible, 140)!!
        val c = images.request("c", visible, 140)!!
        images.invalidate("b")
        assertTrue(images.accepts(a, visible, 140))
        assertFalse(images.accepts(b, visible, 140))
        assertTrue(images.accepts(c, visible, 140))
        assertNotEquals(b, images.request("b", visible, 140))
        images.invalidate("e")
        assertNull(images.request("e", visible, 140))
        assertTrue(images.request("e", visible + "e", 140) != null)
    }

    @Test fun reorderPreservesImagesAndMetadataInvalidationIsExplicit() {
        val images = SlimPagesThumbnails()
        val visible = setOf("a", "b")
        images.sync(pages)
        val a = images.request("a", visible, 140)!!
        val b = images.request("b", visible, 140)!!
        val reordered = SlimPagesIndex(listOf("e", "c", "b", "a", "d"))
        images.sync(reordered)
        assertTrue(images.accepts(a, visible, 140))
        assertTrue(images.accepts(b, visible, 140))
        images.sync(reordered, setOf("a"))
        assertFalse(images.accepts(a, visible, 140))
        assertTrue(images.accepts(b, visible, 140))
    }

    @Test fun staleResultsFromRemovedRecreatedOrResizedCardsAreRejected() {
        val images = SlimPagesThumbnails()
        val visible = setOf("b")
        images.sync(pages)
        val before = images.request("b", visible, 140)!!
        assertFalse(images.accepts(before, emptySet(), 140))
        assertFalse(images.accepts(before, visible, 180))
        images.sync(SlimPagesIndex(listOf("a", "c")))
        assertNull(images.request("b", visible, 140))
        assertFalse(images.accepts(before, visible, 140))
        images.sync(pages)
        val after = images.request("b", visible, 140)!!
        assertNotEquals(before, after)
        assertFalse(images.accepts(before, visible, 140))
        assertTrue(images.accepts(after, visible, 140))
        images.sync(SlimPagesIndex(listOf("b", "b")))
        assertNull(images.request("b", visible, 140))
    }

    @Test fun barIsWideOnAWholeScreenAndSlimInHalfOfIt() {
        assertEquals(164f, PagesBarSize.of(1386f, 1374f)) // tablet lying down
        assertEquals(132f, PagesBarSize.of(866f, 854f)) // standing
        assertEquals(84f, PagesBarSize.of(690f, 680f)) // half of side by side
        assertEquals(64f, PagesBarSize.of(200f, 180f))
        assertEquals(0f, PagesBarSize.of(170f, 150f))
    }

    @Test fun barNeverSqueezesThePaper() {
        for (pane in 150..1600 step 10) {
            val available = pane - 140f // toolbar on a side
            val width = PagesBarSize.of(pane.toFloat(), available)
            assertTrue(width == 0f || available - width >= 112f)
            if (width > 0f) assertTrue(PagesBarSize.picture(width) in 40f..width - 22f)
        }
    }
}

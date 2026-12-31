package io.github.parthkinkar.openink

import io.github.parthkinkar.openink.canvas.InkCache
import io.github.parthkinkar.openink.canvas.Renewed
import org.junit.Assert.assertEquals
import org.junit.Test

class RenewedTest {
    private var made = 0
    private fun renewed(keep: Int, betweenFrames: Boolean) = Renewed(keep, betweenFrames) { ++made }

    @Test fun keepsUntilItIsFull() {
        val r = renewed(3, betweenFrames = false)
        val things = List(3) { Any() }
        repeat(5) { for (t in things) r.of(t) }
        assertEquals(1, made)
        r.of(Any())
        assertEquals(2, made)
    }

    @Test fun pagesScrolledThroughDoNotPileUp() {
        val r = renewed(100, betweenFrames = true)
        val pages = List(1_000) { Any() }
        for (frame in pages.chunked(10)) { r.frame(); for (t in frame) r.of(t) }
        assertEquals(10, made)
    }

    @Test fun moreOnScreenThanItKeepsStaysKnown() {
        val r = renewed(100, betweenFrames = true)
        val onScreen = List(350) { Any() }
        repeat(20) { r.frame(); for (t in onScreen) r.of(t) }
        assertEquals(1, made)
        // Away from there and standing still: forgotten.
        repeat(2) { r.frame() }
        assertEquals(2, made)
    }

    @Test fun neverChangesWithinAFrame() {
        val r = renewed(10, betweenFrames = true)
        r.frame()
        assertEquals(setOf(1), List(500) { r.of(Any()) }.toSet())
    }

    @Test fun pagesScrolledPastGoOldestFirst() {
        assertEquals(0, InkCache.tooMany(listOf(1000, 2000, 1000), 4000))
        assertEquals(1, InkCache.tooMany(listOf(3000, 3000, 1000), 4000))
        assertEquals(2, InkCache.tooMany(listOf(100, 3000, 3000), 4000))
        assertEquals(1, InkCache.tooMany(listOf(9000), 4000))
        assertEquals(0, InkCache.tooMany(emptyList(), 4000))
    }
}

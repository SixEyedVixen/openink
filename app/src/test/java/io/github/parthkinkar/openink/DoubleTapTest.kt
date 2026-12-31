package io.github.parthkinkar.openink

import io.github.parthkinkar.openink.settings.ToolId
import io.github.parthkinkar.openink.ui.DoubleTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DoubleTapTest {
    @Test fun twoQuickTapsOnTheSameTool() {
        var now = 1000L
        val taps = DoubleTap { now }
        fun tap(after: Long, id: ToolId): Boolean { now += after; return taps.isSecond(id) }
        assertEquals(listOf(false, true, false, true), listOf(tap(0, ToolId.PEN), tap(200, ToolId.PEN), tap(200, ToolId.PEN), tap(200, ToolId.PEN)))
        assertFalse(tap(100, ToolId.LASSO))
        assertFalse("another tool", tap(100, ToolId.PEN))
        assertFalse("too slow", tap(900, ToolId.PEN))
    }
}

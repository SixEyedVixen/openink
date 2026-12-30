package io.github.parthkinkar.openink

import androidx.compose.ui.geometry.Offset
import io.github.parthkinkar.openink.ui.panToShow
import org.junit.Assert.assertEquals
import org.junit.Test

/** Selecting a dot on the graph moves the graph only as far as needed to show it. */
class GraphPanTest {
    private fun show(x: Float, y: Float, pan: Offset = Offset.Zero) = panToShow(Offset(x, y), pan, left = 50f, top = 100f, right = 750f, bottom = 700f)

    @Test fun visibleDotStaysPut() = assertEquals(Offset(20f, 30f), show(300f, 300f, Offset(20f, 30f)))

    @Test fun hiddenDotComesJustInside() {
        assertEquals(Offset(-150f, 0f), show(900f, 300f))
        assertEquals(Offset(40f, 60f), show(10f, 40f))
        assertEquals(Offset(100f, -80f), show(-50f, 780f, Offset(0f, 0f)))
        assertEquals(Offset(-150f, 5f), show(900f, 300f, Offset(100f, 5f)))
    }

    @Test fun noRoomMeansTheMiddle() =
        assertEquals(Offset(0f, 150f - 40f), panToShow(Offset(100f, 40f), Offset.Zero, 0f, 200f, 300f, 100f))
}

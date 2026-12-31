package io.github.parthkinkar.openink.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import io.github.parthkinkar.openink.help.Feature
import io.github.parthkinkar.openink.help.Place
import io.github.parthkinkar.openink.help.Spot

/** From a found feature to its place, across screens. `MainActivity` opens the right screen, which then takes the rest. */
internal object FeatureJump {
    /** Settings opens at this row (its id in the settings search). */
    var setting by mutableStateOf<String?>(null)
    /** The library opens at this page (a [LibraryPage] name). */
    var libraryPage by mutableStateOf<String?>(null)
    /** This notebook opens ... */
    var notebook by mutableStateOf<String?>(null)
    /** ... and shows this feature. */
    var inNotebook by mutableStateOf<Feature?>(null)

    fun show(feature: Feature, notebookId: String?) {
        when (val p = feature.place) {
            is Place.InSettings -> setting = p.entry
            is Place.InLibrary -> libraryPage = p.page
            is Place.InToolbar, is Place.InNotebook -> if (notebookId != null) { inNotebook = feature; notebook = notebookId }
            null -> {}
        }
    }

    /** The row Settings should light up, once. */
    fun takeSetting(): String? = setting.also { setting = null }
}

/** Which button is lit up, because someone looked for what it does. Buttons join in with [spotlight]. */
internal object Spotlight {
    /** What the lit button may be called (its name depends on the layout and on whether it's on). */
    var names by mutableStateOf(emptyList<String>())
        private set

    fun light(spot: Spot) {
        names = when (spot) {
            Spot.STYLUS_ONLY -> listOf("Stylus only", "Fingers draw")
            Spot.PAGES, Spot.SLIM_PAGES -> listOf("Pages")
            Spot.SEARCH -> listOf("Search")
            Spot.SUMMARIZE -> listOf("Summarize")
            Spot.SWITCH -> listOf("Switch notebook", "Notes")
            Spot.NIGHT -> listOf("Night mode")
            Spot.VIEW_ONLY -> listOf("View only")
            Spot.RECORD -> listOf("Audio recording")
            Spot.FOCUS -> listOf("Focus timer")
            Spot.SIDE_BY_SIDE -> listOf("Side by side")
            Spot.HIDE_NOTES -> listOf("Hide my notes")
            Spot.MARKS -> listOf("Highlights & notes")
            Spot.TASKS -> listOf("Tasks")
            Spot.RELATED -> listOf("Related notes")
            Spot.EXPORT -> listOf("Export")
            Spot.TEMPLATE -> listOf("Page template", "Canvas template")
            Spot.SAVE_TEMPLATE -> listOf("Save page as template")
            Spot.FOLD -> listOf("Fold all sticky notes", "Open all sticky notes")
            Spot.CLEAR -> listOf("Clear page", "Clear canvas")
        }
    }

    fun light(tool: io.github.parthkinkar.openink.settings.ToolId) { names = listOf(tool.label) }

    fun off() { names = emptyList() }

    /** Whether [name] is lit. "Night mode is on" is the button "Night mode" too. */
    fun lights(name: String) = names.any { name == it || name.startsWith("$it ") || name.startsWith("$it:") }
}

/** A pulsing ring around the button called [name] while it's lit up; in a scrolling panel it also scrolls into view. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.spotlight(name: String, shape: Shape): Modifier {
    if (!Spotlight.lights(name)) return this
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(requester) { requester.bringIntoView() }
    val pulse by rememberInfiniteTransition(label = "spotlight").animateFloat(1f, 0.25f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "pulse")
    return this.bringIntoViewRequester(requester).border(3.dp, Oi.colors.primary.copy(alpha = pulse), shape)
}

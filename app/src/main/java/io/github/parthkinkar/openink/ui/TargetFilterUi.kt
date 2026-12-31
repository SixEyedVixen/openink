package io.github.parthkinkar.openink.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.parthkinkar.openink.model.TargetFilter
import io.github.parthkinkar.openink.model.TargetType

/**
 * What a tool works on, on the eraser and lasso cards: one-tap [presets], then a chip for each kind
 * of thing. "All" and "Reset" are at the right of the title ("Reset" only where it isn't the same).
 * Tapping the preset in use switches it off, which gives [off].
 */
@Composable
internal fun TargetFilterBlock(
    title: String, filter: TargetFilter, onChange: (TargetFilter) -> Unit,
    default: TargetFilter, presets: List<Pair<String, TargetFilter>>, off: TargetFilter = default,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CardLabel(title, Modifier.weight(1f))
            TextLink("All", enabled = !filter.isAll) { onChange(TargetFilter.ALL) }
            if (!default.isAll) TextLink("Reset", enabled = filter != default) { onChange(default) }
        }
        presets.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (name, f) -> FilterChip(if (default.isAll) "$name only" else name, filter == f, Modifier.weight(1f)) { onChange(if (filter == f) off else f) } }
            }
        }
        Spacer(Modifier.height(2.dp))
        TargetType.entries.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t -> FilterChip(t.label, t in filter, Modifier.weight(1f)) { onChange(filter.toggled(t)) } }
            }
        }
        if (filter.isEmpty) CardHint("Nothing is switched on, so this tool does nothing.")
    }
}

@Composable
private fun TextLink(text: String, enabled: Boolean, onClick: () -> Unit) {
    val c = Oi.colors
    Box(Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 8.dp, vertical = 5.dp)) {
        Text(text, style = SmallStrong, color = if (enabled) c.primary else c.textFaint)
    }
}

@Composable
internal fun FilterChip(label: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = Oi.colors
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.height(34.dp).clip(shape).background(if (on) c.primarySoft else c.field)
            .then(if (on) Modifier.border(1.dp, c.primary, shape) else Modifier)
            .clickable(onClick = onClick).semantics { selected = on }.padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = if (on) SmallStrong else SmallStyle, color = if (on) c.onPrimarySoft else c.textMuted, maxLines = 1) }
}

/** A tool's icon with a small dot at its corner while its filter isn't the usual one; amber when it can take whole tables, pictures or notes. */
@Composable
internal fun FilterDot(on: Boolean, warn: Boolean, icon: @Composable () -> Unit) {
    if (!on) { icon(); return }
    val c = Oi.colors
    Box(contentAlignment = Alignment.Center) {
        icon()
        Box(Modifier.align(Alignment.TopEnd).size(7.dp).background(if (warn) Color(0xFFF59F00) else c.primary, CircleShape).border(1.dp, c.card, CircleShape))
    }
}

/**
 * What a tool works on, in its settings bar: an icon for as many kinds as [places] allows, and a
 * button that opens the others. Tap one to switch it on or off, hold it for only that kind (again:
 * back to [default]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TargetIcons(tool: String, filter: TargetFilter, onChange: (TargetFilter) -> Unit, default: TargetFilter, places: Int) {
    val icons = kindsInBar(places)
    val others = TargetType.entries.drop(icons)
    TargetType.entries.take(icons).forEach { TargetIcon(tool, it, filter, onChange, default) }
    if (others.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Box {
        BarChoice("$tool: more kinds, ${others.count { it in filter }} of ${others.size} on", selected = open, onClick = { open = true }) { tint ->
            FilterDot(others.any { (it in filter) != (it in default) }, warn = others.any { it in filter && it !in default }) {
                SymIcon(Sym.MoreHoriz, size = 18.dp, tint = tint)
            }
        }
        OiMenu(expanded = open, onDismiss = { open = false }, width = menuWidth(others.size)) {
            // In a very narrow window they take two lines.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                others.forEach { TargetIcon(tool, it, filter, onChange, default) }
            }
        }
    }
}

/** Looks like a [BarChoice]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TargetIcon(tool: String, type: TargetType, filter: TargetFilter, onChange: (TargetFilter) -> Unit, default: TargetFilter) {
    val c = Oi.colors
    val on = type in filter
    val held = filter.held(type, default)
    Box(
        Modifier.hoverName(type.label).size(32.dp).clip(CircleShape)
            .then(if (on) Modifier.background(c.primarySoft).border(1.dp, c.primary, CircleShape) else Modifier)
            .combinedClickable(
                role = Role.Switch,
                onClickLabel = if (on) "switch off" else "switch on",
                onLongClickLabel = if (held == default) "bring back the usual kinds" else "switch on only ${type.label}",
                onLongClick = { onChange(held) },
                onClick = { onChange(filter.toggled(type)) },
            )
            .semantics { contentDescription = "$tool: ${type.label}"; toggleableState = ToggleableState(on) },
        contentAlignment = Alignment.Center,
    ) { TargetGlyph(type, if (on) c.onPrimarySoft else c.text) }
}

@Composable
private fun TargetGlyph(type: TargetType, tint: Color) {
    when (type) {
        TargetType.HANDWRITING -> PenIcon(tint, tint, size = 20.dp)
        TargetType.HIGHLIGHTER -> HighlighterIcon(tint, tint, size = 20.dp)
        TargetType.SHAPES -> SymIcon(Sym.Category, size = 18.dp, tint = tint)
        TargetType.TEXT -> SymIcon(Sym.TextFields, size = 18.dp, tint = tint)
        TargetType.PICTURES -> SymIcon(Sym.PhotoLibrary, size = 18.dp, tint = tint)
        TargetType.TAPE -> TapeGlyph(tint, tint.copy(alpha = 0.2f), glyphSize = 20.dp)
        TargetType.LINKS -> SymIcon(Sym.Link, size = 18.dp, tint = tint)
        TargetType.TABLES -> SymIcon(Sym.TableChart, size = 18.dp, tint = tint)
        TargetType.STICKY_NOTES -> StickyIcon(tint, Oi.colors.card, size = 20.dp)
    }
}

/** A round button in a settings bar with the gap to the next one. */
private val BarSlot = 36.dp

/** Sizes are rounded to whole pixels one by one, which adds up along a row. */
private val RoundingSpare = 4.dp

/** How wide the menu is that has this many round [buttons] in one row. */
internal fun menuWidth(buttons: Int): Dp = BarSlot * buttons + 12.dp + RoundingSpare

/** How long a settings bar is with this many round [buttons] and [dividers] and these [wide] pieces. */
internal fun barLength(buttons: Int, dividers: Int, wide: List<Dp>): Dp =
    wide.fold(12.dp + BarSlot * buttons + 7.dp * dividers) { sum, w -> sum + w + 4.dp }

/** How many more round buttons fit in a bar that can be [room] long and has [taken] in use. */
internal fun placesInBar(room: Dp, taken: Dp): Int =
    ((room - taken - RoundingSpare) / BarSlot).toInt().coerceAtLeast(0)

/** How many kinds get an icon of their own. If they don't all fit, the last place is for the button that opens the others. */
internal fun kindsInBar(places: Int): Int {
    val kinds = TargetType.entries.size
    return if (places >= kinds) kinds else (places - 1).coerceAtLeast(0)
}

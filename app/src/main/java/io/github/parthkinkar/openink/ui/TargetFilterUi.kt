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
 * What a tool works on, for its settings bar: a tap switches a kind on or off; held and let go, there's
 * only that kind (again: back to [default]). Held and dragged it changes its place, like any button.
 */
internal fun kindItems(tool: String, filter: TargetFilter, onChange: (TargetFilter) -> Unit, default: TargetFilter, group: Int): List<BarItem> = TargetType.entries.map { type ->
    BarItem(
        type.name, "$tool: ${type.label}", type in filter, title = type.label, small = true, stays = true, toggle = true, group = group,
        onHold = { onChange(filter.held(type, default)) }, onClick = { onChange(filter.toggled(type)) },
    ) { TargetGlyph(type, it) }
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

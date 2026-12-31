package io.github.parthkinkar.openink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider

/** A button that can be on a bar, or in its ⋯ menu. */
internal class BarItem(
    val id: String, val label: String,
    val selected: Boolean = false, val enabled: Boolean = true, val danger: Boolean = false,
    /** In the menu: one of the icons at the top, not a line of its own. */
    val small: Boolean = false,
    /** In the menu: a tap doesn't close it. */
    val stays: Boolean = false,
    /** What a tap opens beside the button. Always there, as it may have a dialog of its own. */
    val popup: (@Composable (open: Boolean, close: () -> Unit) -> Unit)? = null,
    /** A tap shows these icons to choose from: in the menu below the button, on the bar beside it. */
    val choices: List<BarChoiceItem>? = null,
    val onClick: () -> Unit = {},
    val icon: @Composable (Color) -> Unit,
)

internal class BarChoiceItem(val label: String, val onClick: () -> Unit, val icon: @Composable (Color) -> Unit)

/** [BarItem] with a symbol. */
internal fun symItem(id: String, sym: String, label: String, selected: Boolean = false, danger: Boolean = false, small: Boolean = false, onClick: () -> Unit) =
    BarItem(id, label, selected, danger = danger, small = small, onClick = onClick) { SymIcon(sym, size = 20.dp, tint = it) }

/** Actions that belong together behind one button, null if there are none. A group of one is that action's own button. */
internal fun groupItem(id: String, label: String, sym: String, actions: List<GroupAction>): BarItem? {
    if (actions.isEmpty()) return null
    actions.singleOrNull()?.let { only -> return symItem(id, only.sym, only.label, selected = only.active, onClick = only.onClick) }
    return menuItem(id, label, label, 240.dp, selected = actions.any { it.active }, icon = { SymIcon(sym, size = 20.dp, tint = it) }) { close ->
        actions.forEach { a -> OiMenuItem(a.label, a.sym, onClick = { close(); a.onClick() }) }
    }
}

/** [BarItem] that opens a menu. */
internal fun menuItem(
    id: String, label: String, menuLabel: String?, width: Dp, selected: Boolean = false, icon: @Composable (Color) -> Unit,
    menu: @Composable (close: () -> Unit) -> Unit,
) = BarItem(id, label, selected, icon = icon, popup = { open, close ->
    OiMenu(open, close, width = width) {
        if (menuLabel != null) OiMenuLabel(menuLabel)
        menu(close)
    }
})

/** Where what's being dragged would go. */
private sealed interface Drop {
    data class Bar(val before: String?) : Drop
    data object Menu : Drop
    data object Hide : Drop
}

private class Dragging(val item: BarItem, val from: BarPlace, val at: Offset, val drop: Drop?)

/**
 * A context bar the user arranges: hold a button and drag it to another place, onto ⋯ to put it in
 * that menu, or onto Hide; what's in the menu can be dragged onto the bar. [items]: the buttons for
 * what's selected now, [standard]: where all of them are to begin with.
 */
@Composable
internal fun CustomBar(items: List<BarItem>, standard: BarLayout, saved: BarSaved) {
    val layout = remember(saved.layout, standard) { saved.layout?.completed(standard) ?: standard }
    val byId = items.associateBy { it.id }
    fun shown(place: BarPlace) = layout.of(place).mapNotNull { byId[it] }
    val onBar = shown(BarPlace.BAR)
    val inMenu = shown(BarPlace.MENU)
    val hidden = shown(BarPlace.HIDDEN)

    var menu by remember { mutableStateOf(false) }
    // Which button's popup is open.
    var opened by remember { mutableStateOf<String?>(null) }
    var dragging by remember { mutableStateOf<Dragging?>(null) }
    // Where things are on the screen.
    val spots = remember { mutableStateMapOf<String, Rect>() }
    var whole by remember { mutableStateOf(Rect.Zero) }
    var strip by remember { mutableStateOf(Rect.Zero) }
    var more by remember { mutableStateOf(Rect.Zero) }
    var hide by remember { mutableStateOf(Rect.Zero) }
    val density = LocalDensity.current
    val near = with(density) { 22.dp.toPx() }
    val current by rememberUpdatedState(layout)
    val row by rememberUpdatedState(onBar)

    fun dropAt(at: Offset, item: BarItem, from: BarPlace): Drop? = when {
        hide.contains(at) -> Drop.Hide
        more.inflate(with(density) { 6.dp.toPx() }).contains(at) -> if (from == BarPlace.MENU) null else Drop.Menu
        whole.inflate(near).contains(at) -> Drop.Bar(dropBefore(at.x.coerceIn(strip.left, maxOf(strip.left, strip.right)), row.filter { it.id != item.id }.mapNotNull { i -> spots[i.id]?.let { i.id to it.center.x } }))
        else -> null
    }
    fun drop(d: Dragging) {
        val new = when (val to = d.drop) {
            null -> return
            is Drop.Bar -> { menu = false; current.moved(d.item.id, BarPlace.BAR, to.before) }
            Drop.Menu -> current.moved(d.item.id, BarPlace.MENU)
            Drop.Hide -> current.moved(d.item.id, BarPlace.HIDDEN)
        }
        if (new != current) saved.onLayout(new.takeIf { it != standard })
    }
    @Composable
    fun Modifier.draggedFrom(place: BarPlace, item: BarItem) = dragAway(
        item.id, onStart = { opened = null; hide = Rect.Zero; dragging = Dragging(item, place, Offset.Unspecified, null) },
        onMove = { at -> dragging = Dragging(item, place, at, dropAt(at, item, place)) },
        onEnd = { dropped -> val d = dragging; dragging = null; if (dropped && d != null) drop(d) },
    ).alpha(if (dragging?.item?.id == item.id) 0.35f else 1f)

    val c = Oi.colors
    Box(Modifier.onGloballyPositioned { whole = it.onScreen() }) {
        ContextBar {
            Row(
                Modifier.weight(1f, fill = false).onGloballyPositioned { strip = it.onScreen() }.horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val before = (dragging?.drop as? Drop.Bar)?.let { it.before ?: "" }
                // The last one that stays: what's dropped at the end goes after it.
                val last = onBar.lastOrNull { it.id != dragging?.item?.id }?.id
                for (item in onBar) androidx.compose.runtime.key(item.id) {
                    Box(
                        Modifier.onGloballyPositioned { spots[item.id] = it.onScreen() }
                            .marked(start = before == item.id, end = before == "" && item.id == last, c.primary)
                            .draggedFrom(BarPlace.BAR, item),
                    ) {
                        fun open(on: Boolean) { opened = if (on) item.id else null }
                        val opens = item.popup != null || item.choices != null
                        val open = opened == item.id
                        ContextButton(item.label, selected = item.selected || open, enabled = item.enabled, onClick = { if (opens) open(!open) else item.onClick() }) { tint ->
                            item.icon(if (item.danger && item.enabled) c.danger else tint)
                        }
                        item.popup?.invoke(open) { open(false) }
                        item.choices?.let { list -> OiMenu(open, { open(false) }, width = (list.size * 42).coerceAtLeast(92).dp) { Choices(list) { open(false) } } }
                    }
                }
            }
            ContextDivider()
            Box(Modifier.onGloballyPositioned { more = it.onScreen() }) {
                val target = dragging?.drop == Drop.Menu
                ContextButton("More", selected = menu || target, onClick = { menu = true }) { SymIcon(Sym.MoreHoriz, size = 20.dp, tint = it) }
                OiMenu(menu, { menu = false }, width = 236.dp) {
                    // Out of the way, to see the bar behind it.
                    Column(Modifier.alpha(if (dragging?.from?.let { it != BarPlace.BAR } == true) 0.5f else 1f)) {
                        MoreMenu(
                            inMenu, hidden, arranged = layout != standard,
                            onOpen = { menu = false; opened = it.id }, onClose = { menu = false },
                            onShow = { saved.onLayout(current.moved(it.id, BarPlace.MENU).takeIf { l -> l != standard }) }, onReset = { saved.onLayout(null) },
                        ) { place, item -> Modifier.draggedFrom(place, item) }
                    }
                }
                for (item in inMenu) androidx.compose.runtime.key(item.id) { item.popup?.invoke(opened == item.id) { opened = null } }
            }
        }
        dragging?.takeIf { it.at != Offset.Unspecified }?.let { d ->
            Popup(popupPositionProvider = remember(density) { AboveStart(with(density) { 10.dp.roundToPx() }) }) {
                if (d.from != BarPlace.HIDDEN) DragPill(Sym.VisibilityOff, "Hide", d.drop == Drop.Hide, Modifier.onGloballyPositioned { hide = it.onScreen() })
            }
            Dragged(d.at, whole.topLeft) { DragPill(null, d.item.label, d.drop != null, Modifier) { d.item.icon(it) } }
        }
    }
}

/** What's behind ⋯: icons in a row, the rest below them, and what the user hid. */
@Composable
private fun MoreMenu(
    items: List<BarItem>, hidden: List<BarItem>, arranged: Boolean,
    onOpen: (BarItem) -> Unit, onClose: () -> Unit, onShow: (BarItem) -> Unit, onReset: () -> Unit,
    drag: @Composable (BarPlace, BarItem) -> Modifier,
) {
    var choosing by remember { mutableStateOf<String?>(null) }
    var showHidden by remember { mutableStateOf(false) }
    fun tap(item: BarItem) = when {
        item.choices != null -> choosing = if (choosing == item.id) null else item.id
        item.popup != null -> onOpen(item)
        else -> { if (!item.stays) onClose(); item.onClick() }
    }
    val (small, rows) = items.partition { it.small }
    for (line in small.chunked(ICONS)) {
        IconLine(line, drag = { drag(BarPlace.MENU, it) }, selected = { it.selected || it.id == choosing }, ::tap)
        line.firstOrNull { it.id == choosing }?.choices?.let { list ->
            Box(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(12.dp)).background(Oi.colors.field)) { Choices(list, onClose) }
        }
    }
    if (small.isNotEmpty() && rows.isNotEmpty()) OiMenuDivider()
    for (item in rows) androidx.compose.runtime.key(item.id) {
        Box(drag(BarPlace.MENU, item)) { OiMenuRow(item.label, item.selected, onClick = { tap(item) }, enabled = item.enabled, danger = item.danger, leading = item.icon) }
    }
    if (small.isNotEmpty() || rows.isNotEmpty()) OiMenuDivider()
    val c = Oi.colors
    if (hidden.isNotEmpty()) {
        OiMenuRow("Hidden (${hidden.size})", selected = false, onClick = { showHidden = !showHidden }) { SymIcon(if (showHidden) Sym.Visibility else Sym.VisibilityOff, size = 20.dp, tint = it) }
        // A tap puts one back in the menu.
        if (showHidden) for (line in hidden.chunked(ICONS)) IconLine(line, drag = { drag(BarPlace.HIDDEN, it) }, selected = { false }, onShow, prefix = "Show ")
    }
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Hold and drag to rearrange", style = OiType.Meta, color = c.textFaint, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
        if (arranged) Text(
            "Reset", style = OiType.Meta, color = c.primary,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { showHidden = false; onReset() }.padding(horizontal = 8.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun IconLine(line: List<BarItem>, drag: @Composable (BarItem) -> Modifier, selected: (BarItem) -> Boolean, onClick: (BarItem) -> Unit, prefix: String = "") {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        for (item in line) androidx.compose.runtime.key(item.id) {
            Box(drag(item)) { MoreIcon(prefix + item.label, selected(item), item.enabled || prefix.isNotEmpty(), { onClick(item) }) { item.icon(if (item.danger) Oi.colors.danger else it) } }
        }
        // They keep their places when there are fewer.
        repeat(ICONS - line.size) { Spacer(Modifier.size(42.dp)) }
    }
}

@Composable
private fun Choices(list: List<BarChoiceItem>, close: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        for (o in list) MoreIcon(o.label, onClick = { close(); o.onClick() }, size = 36) { o.icon(it) }
    }
}

@Composable
private fun MoreIcon(label: String, selected: Boolean = false, enabled: Boolean = true, onClick: () -> Unit, size: Int = 42, icon: @Composable (Color) -> Unit) {
    val c = Oi.colors
    Box(
        Modifier.hoverName(label).size(size.dp).clip(RoundedCornerShape(12.dp)).background(if (selected) c.primarySoft else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { icon(if (!enabled) c.textFaint else if (selected) c.onPrimarySoft else c.textMuted) }
}

/** What's being dragged, or a place to drop it; highlighted while letting go would do something. */
@Composable
private fun DragPill(sym: String?, text: String, on: Boolean, modifier: Modifier, icon: @Composable (Color) -> Unit = {}) {
    val c = Oi.colors
    val shape = RoundedCornerShape(20.dp)
    val ink = if (on) c.onPrimarySoft else c.text
    Row(
        modifier.shadow(8.dp, shape).clip(shape).background(if (on) c.primarySoft else c.card).border(1.dp, if (on) c.primary else c.outline, shape)
            .height(40.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (sym != null) SymIcon(sym, size = 18.dp, tint = ink) else icon(ink)
        Text(text, style = SmallStrong, color = ink, maxLines = 1)
    }
}

/** A line beside a button: what's dragged would go there. */
private fun Modifier.marked(start: Boolean, end: Boolean, color: Color) = if (!start && !end) this else drawWithContent {
    drawContent()
    val w = 3.dp.toPx()
    drawRoundRect(color, Offset(if (start) 0f else size.width - w, 4.dp.toPx()), Size(w, size.height - 8.dp.toPx()), CornerRadius(w / 2))
}

/** Above the bar's start, or below it when there's no room. */
private class AboveStart(private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val above = anchorBounds.top - gap - popupContentSize.height
        return IntOffset(anchorBounds.left, if (above >= 0) above else anchorBounds.bottom + gap)
    }
}

/** So many icons are in a row of the menu. */
private const val ICONS = 5

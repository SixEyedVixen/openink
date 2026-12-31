package io.github.parthkinkar.openink.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import io.github.parthkinkar.openink.canvas.AlignTo
import io.github.parthkinkar.openink.canvas.InkSurfaceView

/** What More does outside the canvas, and whether resizing keeps the proportions. The same for the lasso and for a shape being changed. */
internal class MoreActions(
    val aspect: Boolean, val onAspect: (Boolean) -> Unit,
    /** Null hides it. */
    val onLink: (() -> Unit)?, val linked: Boolean,
    val onKeep: (() -> Unit)?, val onScreenshot: () -> Unit, val onCopy: () -> Unit,
    /** Move the selection to another editable layer; null when unavailable. */
    val onMoveToLayer: (() -> Unit)? = null,
)

/** Where these are to begin with. */
internal val MoreIds = listOf("align", "layers", "flip", "aspect", "cut", "lock", "link", "keep", "shot", "tolayer")

/**
 * What the lasso's bar and a shape's bar have in common, for [CustomBar]. What these do is done to
 * the selection; [act] makes that whatever the bar belongs to. [locked]: it's locked now.
 */
internal fun moreItems(
    surface: InkSurfaceView, actions: MoreActions, aligns: Boolean, reorders: Boolean, locked: Boolean,
    before: () -> Unit = {}, act: (() -> Unit) -> Unit = { it() },
): List<BarItem> = buildList {
    fun run(action: () -> Unit) { before(); act(action) }
    fun choice(label: String, action: () -> Unit, icon: @Composable (Color) -> Unit) = BarChoiceItem(label, { run(action) }, icon)
    add(BarItem("align", "Align", enabled = aligns, small = true, choices = AlignTo.entries.map { to -> choice(to.label, { surface.alignSelection(to) }) { AlignIcon(to, it) } }) { AlignIcon(AlignTo.LEFT, it) })
    add(BarItem("layers", "Order", enabled = reorders, small = true, choices = listOf(
        choice("Bring to front", { surface.reorderSelection(front = true) }) { OrderIcon(true, it) },
        choice("Send to back", { surface.reorderSelection(front = false) }) { OrderIcon(false, it) },
    )) { OrderIcon(true, it) })
    add(BarItem("flip", "Flip", small = true, choices = listOf(
        choice("Flip horizontally", { surface.flipSelection(horizontal = true) }) { FlipIcon(true, it) },
        choice("Flip vertically", { surface.flipSelection(horizontal = false) }) { FlipIcon(false, it) },
    )) { FlipIcon(true, it) })
    add(symItem("copy", Sym.ContentCopy, "Copy") { run(actions.onCopy) })
    add(symItem("duplicate", Sym.ControlPointDuplicate, "Duplicate") { run { surface.duplicateSelection() } })
    add(BarItem("aspect", "Keep aspect ratio", selected = actions.aspect, stays = true, onClick = { actions.onAspect(!actions.aspect) }) { AspectIcon(it) })
    add(symItem("cut", Sym.ContentCut, "Cut") { run { surface.cutSelection() } })
    add(symItem("lock", if (locked) Sym.LockOpen else Sym.Lock, if (locked) "Unlock" else "Lock") { run { surface.lockSelection(!locked) } })
    actions.onLink?.let { link -> add(symItem("link", Sym.AddLink, if (actions.linked) "Edit link" else "Create a link") { run(link) }) }
    actions.onKeep?.let { keep -> add(symItem("keep", Sym.Widgets, "Add to library") { run(keep) }) }
    add(symItem("shot", Sym.Screenshot, "Screenshot") { run(actions.onScreenshot) })
    actions.onMoveToLayer?.let { move -> add(symItem("tolayer", Sym.Layers, "Move to layer") { before(); move() }) }
}

/** All there is for something locked. */
@Composable
internal fun LockedBar(onUnlock: () -> Unit, onCopy: (() -> Unit)? = null, onScreenshot: (() -> Unit)? = null, onLasso: (() -> Unit)? = null) {
    ContextBar {
        BarPill("Unlock", Sym.LockOpen, "Unlock", onClick = onUnlock)
        if (onLasso != null) ContextSymButton(Sym.LassoSelect, "Lasso it", onClick = onLasso)
        if (onCopy != null) ContextSymButton(Sym.ContentCopy, "Copy", onClick = onCopy)
        if (onScreenshot != null) ContextSymButton(Sym.Screenshot, "Screenshot", onClick = onScreenshot)
    }
}

package io.github.parthkinkar.openink.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import io.github.parthkinkar.openink.canvas.ElementPainter
import io.github.parthkinkar.openink.canvas.ShapeHandles
import io.github.parthkinkar.openink.canvas.ShapeOutlines
import io.github.parthkinkar.openink.canvas.ShapeMemory
import io.github.parthkinkar.openink.canvas.ShapeStyle
import io.github.parthkinkar.openink.canvas.ShapeStyles
import io.github.parthkinkar.openink.canvas.WidthKind
import io.github.parthkinkar.openink.canvas.WidthPresets
import io.github.parthkinkar.openink.model.ShapeKind
import kotlin.math.roundToInt

/** Everything the shape tool's bar and cards show and change. */
internal class ShapeToolState(
    val kind: ShapeKind, val onKind: (ShapeKind) -> Unit,
    /** The look of the shape being changed, or else of the next [kind], in the colours of this paper. */
    val style: ShapeStyle, val onStyle: (ShapeStyle) -> Unit,
    /** The kinds on the bar, in the user's order. */
    val pins: List<ShapeKind>, val onPins: (List<ShapeKind>) -> Unit,
    /** Which kinds are drawn like the last one, with its colours, fill and opacity. */
    val memory: ShapeMemory, val onMemory: (ShapeMemory) -> Unit,
    /** The line colours on the bar, ARGB. */
    val colours: List<Int>, val onColours: (List<Int>) -> Unit,
    /** A new shape shows its dots and its bar at once. */
    val editNew: Boolean, val onEditNew: (Boolean) -> Unit,
)

/** So many kinds fit on the bar. */
internal const val MAX_PINS = 10

/** [pins] with [kind] on the bar, or off it if it was there. The last one stays, and a full bar takes no more. */
internal fun pinned(pins: List<ShapeKind>, kind: ShapeKind): List<ShapeKind> = when {
    kind in pins -> if (pins.size > 1) pins - kind else pins
    pins.size >= MAX_PINS -> pins
    else -> pins + kind
}

/** The kinds of shapes, a page at a time. */
internal val ShapePages: List<Pair<String, List<ShapeKind>>> = listOf(
    "Flat" to listOf(
        ShapeKind.RECTANGLE, ShapeKind.ELLIPSE, ShapeKind.TRIANGLE, ShapeKind.DIAMOND, ShapeKind.PARALLELOGRAM, ShapeKind.TRAPEZOID,
        ShapeKind.HEXAGON, ShapeKind.POLYGON, ShapeKind.PIE, ShapeKind.STAR, ShapeKind.HEART, ShapeKind.BLOCK_ARROW, ShapeKind.SEMICIRCLE,
    ),
    "Lines" to listOf(ShapeKind.LINE, ShapeKind.ARROW, ShapeKind.DOUBLE_ARROW, ShapeKind.CURVE, ShapeKind.POLYLINE, ShapeKind.ARC, ShapeKind.BRACE),
    "Graphs" to listOf(ShapeKind.AXES_2D, ShapeKind.AXES, ShapeKind.SINE, ShapeKind.COSINE, ShapeKind.PARABOLA, ShapeKind.CUBIC),
    "Solids" to listOf(
        ShapeKind.SPHERE, ShapeKind.HEMISPHERES, ShapeKind.CONE, ShapeKind.CYLINDER, ShapeKind.CUBOID, ShapeKind.PYRAMID, ShapeKind.PRISM,
    ),
    "Bubbles" to listOf(ShapeKind.SPEECH_BOX, ShapeKind.SPEECH_BUBBLE, ShapeKind.THOUGHT),
)

/** All shapes: a tap takes one, its pin keeps it on the bar. */
@Composable
internal fun ShapeCatalogContent(state: ShapeToolState) = with(state) {
    var page by remember { mutableIntStateOf(ShapePages.indexOfFirst { kind in it.second }.coerceAtLeast(0)) }
    val c = Oi.colors
    val full = pins.size >= MAX_PINS
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TextSegmented(ShapePages.map { it.first }, page) { page = it } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ShapePages[page].second.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { k ->
                    val on = k == kind
                    val kept = k in pins
                    Box(Modifier.weight(1f)) {
                        CardTile(on, Modifier.fillMaxWidth().hoverName(k.label).semantics { contentDescription = k.label }, height = 66.dp, onClick = { onKind(k) }) {
                            ShapeKindIcon(k, if (on) c.onPrimarySoft else c.text, 30.dp)
                        }
                        Box(
                            Modifier.align(Alignment.TopEnd).size(28.dp).clip(CircleShape).clickable(enabled = kept || !full) { onPins(pinned(pins, k)) }
                                .alpha(if (kept || !full) 1f else 0.35f)
                                .semantics { contentDescription = if (kept) "Take ${k.label} off the bar" else "Keep ${k.label} on the bar" },
                            contentAlignment = Alignment.Center,
                        ) { PinIcon(if (kept) c.primary else c.textFaint, filled = kept) }
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    CardHint(if (full) "The bar is full. Take a shape off it to add another." else "Tap a shape to draw it. Tap its pin to keep it on the bar.")
}

/** The settings of the shape in use: a live preview and what this kind has. */
@Composable
internal fun ShapeInspectorContent(state: ShapeToolState, night: Boolean, inkPalette: PaletteId, onAllShapes: () -> Unit) = with(state) {
    val fills = ShapeOutlines.fillable(kind)
    ShapePreview(kind, style, night)
    WidthBlock("Border width", WidthKind.SHAPE, WidthPresets(listOf(style.strokeWidth), 0), showPresets = false) { onStyle(style.copy(strokeWidth = it.current)) }
    if (kind == ShapeKind.AXES || kind == ShapeKind.AXES_2D) {
        val percent = (style.origin * 100).roundToInt()
        val moves = style.originMoves(kind)
        fun origin(p: Int) = onStyle(style.copy(origin = p.coerceIn(0, 100) / 100f))
        SettingRow("Axis") {
            TextSegmented(if (kind == ShapeKind.AXES_2D) listOf("1 quadrant", "4 quadrants") else listOf("3 rays", "6 rays"), if (style.allRays(kind)) 1 else 0) {
                onStyle(style.copy(allRays = it == 1))
            }
        }
        Column(Modifier.alpha(if (moves) 1f else 0.4f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LabelValueRow("Origin", if (moves) "$percent%" else "Corner")
            StepSlider(
                if (moves) percent / 100f else 0f, { if (moves) origin((it * 100).roundToInt()) }, onMinus = { origin(percent - 5) }, onPlus = { origin(percent + 5) },
                minusEnabled = moves && percent > 0, plusEnabled = moves && percent < 100, minusLabel = "Down and left", plusLabel = "Up and right",
            )
        }
    } else LineStyleTiles("Line type", style.lineStyle) { onStyle(style.copy(lineStyle = it)) }
    if (kind == ShapeKind.RECTANGLE) {
        val r = style.cornerRadius.roundToInt()
        fun radius(to: Int) = onStyle(style.copy(cornerRadius = to.toFloat().coerceIn(0f, ShapeStyle.MAX_RADIUS)))
        LabelValueRow("Corner radius", "$r pt")
        StepSlider(
            style.cornerRadius / ShapeStyle.MAX_RADIUS, { radius((it * ShapeStyle.MAX_RADIUS).roundToInt()) }, onMinus = { radius(r - 1) }, onPlus = { radius(r + 1) },
            minusEnabled = r > 0, plusEnabled = r < ShapeStyle.MAX_RADIUS, minusLabel = "Sharper", plusLabel = "Rounder",
        )
    }
    CardDivider()
    CardColourBlock("Border colour", Color(style.strokeArgb).takeIf { it.alpha > 0f }, inkPalette, night, none = fills) { onStyle(style.coloured { withStroke(it?.toArgb()) }) }
    if (fills) CardColourBlock("Fill colour", style.fillArgb?.let { Color(it) }, PaletteId.TABLE_FILL, none = true) { onStyle(style.coloured { withFill(it?.toArgb()) }) }
    CardDivider()
    SettingRow("Remember the look") { TextSegmented(ShapeMemory.entries.map { it.label }, memory.ordinal) { onMemory(ShapeMemory.entries[it]) } }
    CardHint(when (memory) {
        ShapeMemory.OFF -> "A fill and an opacity are for one shape: the one you're changing, or the next."
        ShapeMemory.PINNED -> "Shapes on the bar keep their own colours, fill and opacity. The others start without."
        ShapeMemory.ALL -> "Every shape keeps its own colours, fill and opacity for the next one of its kind."
    })
    SwitchRow("Edit right after drawing", "A new shape shows its dots at once. Draw beside it for the next one.", on = editNew, onChange = onEditNew)
    if (kind in ShapeOutlines.POINT_KINDS) CardHint("Drag to draw the first line, then tap where each next point goes. Tap the last point again to finish.")
    CardButton("All shapes", Sym.Category, CardButtonKind.Link, onClick = onAllShapes)
}

/** The next shape as it will be on the page, drawn by the same code. */
@Composable
private fun ShapePreview(kind: ShapeKind, style: ShapeStyle, night: Boolean) {
    val c = Oi.colors
    val line = Color(style.strokeArgb).let { it.inkAt(night).copy(alpha = 1f).visibleOn(c.bg, c.text).copy(alpha = it.alpha) }.toArgb()
    val fill = style.fillArgb?.let { Color(it).fillAt(night).toArgb() }
    PreviewWell(120.dp) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Preview: ${kind.label}" }) {
            // A little larger than on the page at 100 %, so thin lines show too.
            val s = 1.25.dp.toPx()
            val h = (size.height / s - 28f)
            val w = when (kind) {
                in ShapeHandles.SQUARABLE -> if (kind == ShapeKind.RECTANGLE || kind == ShapeKind.PARALLELOGRAM || kind == ShapeKind.TRAPEZOID) h * 1.8f else h
                ShapeKind.BRACE -> h * 0.4f
                else -> h * 1.8f
            }
            val e = style.copy(strokeArgb = line, fillArgb = fill).shape(kind, "preview", 0f, 0f, w, if (kind in ShapeHandles.STRAIGHT) 12f else h, if (kind in ShapeHandles.STRAIGHT) -18f else 0f)
            drawIntoCanvas { canvas ->
                val n = canvas.nativeCanvas
                n.save()
                n.translate(size.width / 2, size.height / 2)
                n.scale(s, s)
                ElementPainter.draw(n, e.copy(cx = 0f, cy = 0f), null)
                n.restore()
            }
        }
    }
}

/** The shape tool's bar: the user's shapes, line widths, line colours, the fill. */
@Composable
internal fun ShapeOptions(
    state: ShapeToolState, vertical: Boolean, night: Boolean,
    widths: WidthPresets, onWidths: (WidthPresets) -> Unit,
    catalog: Boolean, onCatalog: (Boolean) -> Unit,
) = with(state) {
    // Kept where the popup opened from, so unpinning or picking another shape inside it doesn't move or close it.
    var catalogAt by remember { mutableStateOf<IntRect?>(null) }
    val spots = remember { HashMap<ShapeKind, LayoutCoordinates>() }
    var plusSpot by remember { mutableStateOf<LayoutCoordinates?>(null) }
    LaunchedEffect(catalog) { if (!catalog) catalogAt = null }
    fun toggleCatalog(at: LayoutCoordinates?) {
        if (catalog) onCatalog(false)
        else { catalogAt = at?.takeIf { it.isAttached }?.boundsInWindow()?.roundToIntRect(); onCatalog(true) }
    }
    ReorderItems(pins, vertical, onPins) { _, k ->
        Box(Modifier.onGloballyPositioned { spots[k] = it }) {
            BarChoice(k.label, selected = k == kind, onClick = { if (k == kind) toggleCatalog(spots[k]) else onKind(k) }) { tint -> ShapeKindIcon(k, tint) }
        }
    }
    // Taken from the card with all shapes, without a place of its own.
    if (kind !in pins) Box(Modifier.onGloballyPositioned { spots[kind] = it }) {
        BarChoice(kind.label, selected = true, onClick = { toggleCatalog(spots[kind]) }) { tint -> ShapeKindIcon(kind, tint) }
    }
    Box(Modifier.onGloballyPositioned { plusSpot = it }) {
        BarChoice("All shapes", selected = catalog, onClick = { toggleCatalog(plusSpot) }) { tint -> SymIcon(Sym.Add, size = 20.dp, tint = tint) }
        if (catalog) ToolSettingsPopup("Shapes", Sym.Category, vertical, onDismiss = { onCatalog(false) }, near = catalogAt) { ShapeCatalogContent(state) }
    }
    BarDivider(vertical)
    WidthDots(WidthKind.SHAPE, widths.use(style.strokeWidth), vertical) { onWidths(it); onStyle(style.copy(strokeWidth = it.current)) }
    BarDivider(vertical)
    // The slot whose colour is being picked; -1 = a colour without a slot.
    var picking by remember { mutableStateOf<Int?>(null) }
    val at = colours.indexOf(style.strokeArgb)
    ReorderItems(colours, vertical, onColours) { i, argb ->
        Box(Modifier.hoverName(if (i == at) "Change this colour" else "Line colour").semantics { contentDescription = "Line colour ${i + 1}" }) {
            ColorDot(Color(argb).inkAt(night), selected = i == at) { if (i == at) picking = i else onStyle(style.copy(strokeArgb = argb)) }
        }
    }
    val noBorder = style.strokeArgb ushr 24 == 0
    if (at < 0) Box(Modifier.hoverName("Change this colour").semantics { contentDescription = "Line colour in use" }) {
        if (noBorder) NoColourDot(selected = true, label = "No border") { picking = -1 }
        else ColorDot(Color(style.strokeArgb).inkAt(night), selected = true) { picking = -1 }
    }
    FillSwatch(state, night)
    picking?.let { slot ->
        ColorPickerDialog(
            Color(if (noBorder) ShapeStyles.opaque(style.strokeArgb) else style.strokeArgb).inkAt(night), title = "Border colour", opacity = true, onDismiss = { picking = null },
            onPick = { picked ->
                val argb = picked.pickedAt(night).toArgb()
                val keeps = memory == ShapeMemory.ALL || memory == ShapeMemory.PINNED && kind in pins
                if (slot in colours.indices) onColours(colours.mapIndexed { i, old -> if (i == slot) (if (keeps) argb else ShapeStyles.opaque(argb)) else old })
                onStyle(style.copy(strokeArgb = argb))
            },
        )
    }
}

/** The fill of the next shape; faint for shapes without an inside. */
@Composable
private fun FillSwatch(state: ShapeToolState, night: Boolean) = with(state) {
    val c = Oi.colors
    val fills = ShapeOutlines.fillable(kind)
    val fill = style.fillArgb.takeIf { fills }
    var open by remember(kind) { mutableStateOf(false) }
    Box(Modifier.alpha(if (fills) 1f else 0.35f)) {
        Box(
            Modifier.hoverName(if (fills) "Fill colour" else "${kind.label} has no inside to fill").size(32.dp).clip(CircleShape)
                .then(if (open) Modifier.background(c.primarySoft) else Modifier)
                .clickable(enabled = fills) { open = true }.semantics { contentDescription = "Fill colour" },
            contentAlignment = Alignment.Center,
        ) {
            if (fill == null) SymIcon(Sym.FormatColorFill, size = 18.dp, tint = c.textMuted)
            else Canvas(Modifier.size(20.dp).clip(CircleShape).border(1.dp, c.textFaint, CircleShape)) {
                if (fill ushr 24 < 255) drawCheckers(size.width / 4, dark = false)
                drawRect(Color(fill).fillAt(night))
            }
        }
        ColourRowPopover(
            open, { open = false }, TableFills, fill, none = true, edit = PaletteId.TABLE_FILL,
            onOpacity = { argb, _ -> onStyle(style.coloured { withFill(argb) }) }, onPick = { onStyle(style.coloured { withFill(it) }) },
        )
    }
}

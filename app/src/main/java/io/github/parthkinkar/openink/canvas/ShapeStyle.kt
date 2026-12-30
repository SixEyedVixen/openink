package io.github.parthkinkar.openink.canvas

import io.github.parthkinkar.openink.model.ShapeElement
import io.github.parthkinkar.openink.model.ShapeKind
import org.json.JSONObject

/**
 * How new shapes of one kind look. Colours are ARGB: how see-through they are is in them.
 * [cornerRadius] (points) is for rectangles; [origin] (0–1, along the frame from its bottom left to its
 * top right) and [allRays] (all quadrants of a 2D cross, both ends of every 3D axis; null = the usual
 * for the kind) are for axes.
 */
data class ShapeStyle(
    val strokeArgb: Int = 0xFF1B1B1F.toInt(),
    val strokeWidth: Float = 2f,
    val lineStyle: LineStyle = LineStyle.SOLID,
    val fillArgb: Int? = null,
    val cornerRadius: Float = 0f,
    val origin: Float = MIDDLE,
    val allRays: Boolean? = null,
) {
    fun allRays(kind: ShapeKind) = allRays ?: (kind == ShapeKind.AXES_2D)

    /** The origin can be moved: a single quadrant always starts in its corner. */
    fun originMoves(kind: ShapeKind) = kind in AXES && (kind == ShapeKind.AXES || allRays(kind))

    /** This style with whatever differs between [from] and [to]. */
    fun changed(from: ShapeStyle, to: ShapeStyle) = ShapeStyle(
        if (from.strokeArgb != to.strokeArgb) to.strokeArgb else strokeArgb,
        if (from.strokeWidth != to.strokeWidth) to.strokeWidth else strokeWidth,
        if (from.lineStyle != to.lineStyle) to.lineStyle else lineStyle,
        if (from.fillArgb != to.fillArgb) to.fillArgb else fillArgb,
        if (from.cornerRadius != to.cornerRadius) to.cornerRadius else cornerRadius,
        if (from.origin != to.origin) to.origin else origin,
        if (from.allRays != to.allRays) to.allRays else allRays,
    )

    /** A new [kind] with this style, its box centred at ([cx], [cy]). */
    fun shape(kind: ShapeKind, id: String, cx: Float, cy: Float, width: Float, height: Float, rotation: Float = 0f): ShapeElement {
        val e = ShapeElement(
            id, cx, cy, width, height, rotation, kind, strokeArgb, strokeWidth,
            fillArgb.takeIf { ShapeOutlines.fillable(kind) }, lineStyle.name,
            cornerRadius = if (kind == ShapeKind.RECTANGLE) cornerRadius else 0f,
        )
        return if (kind in AXES && (origin != MIDDLE || allRays(kind) != ShapeStyle().allRays(kind))) crossed(e) else e
    }

    /** The placed shape [e] after its kind's style went from [from] to this one: only what changed. */
    fun restyled(e: ShapeElement, from: ShapeStyle): ShapeElement {
        val s = of(e).changed(from, this)
        val new = e.copy(
            strokeArgb = s.strokeArgb, strokeWidth = s.strokeWidth, lineStyle = s.lineStyle.name,
            fillArgb = s.fillArgb.takeIf { ShapeOutlines.fillable(e.shape) },
            cornerRadius = if (e.shape == ShapeKind.RECTANGLE) s.cornerRadius else e.cornerRadius,
        )
        return if (e.shape in AXES && (from.origin != origin || from.allRays(e.shape) != allRays(e.shape))) crossed(new) else new
    }

    /** [e] with its rays where this style wants them, in the box it has. */
    private fun crossed(e: ShapeElement): ShapeElement {
        val hw = e.width / 2
        val hh = e.height / 2
        val fitted = ShapeOutlines.fit(e.shape, rays(e.shape).map { ShapePoint(it.x * hw, it.y * hh) })
        val at = ShapeHandles.placed(e, fitted.cx, fitted.cy)
        return e.copy(cx = at.x, cy = at.y, width = fitted.width, height = fitted.height, points = fitted.points)
    }

    /** The origin and the tips of an axes [kind] in the unit box (-1…1), in the order of [ShapeOutlines]; a tip at the origin is no ray. */
    internal fun rays(kind: ShapeKind): List<ShapePoint> {
        val all = allRays(kind)
        val at = origin.coerceIn(0f, 1f)
        if (kind == ShapeKind.AXES_2D) {
            val o = if (all) ShapePoint(2 * at - 1, 1 - 2 * at) else ShapePoint(-1f, 1f)
            return listOf(o, ShapePoint(o.x, -1f), ShapePoint(1f, o.y), ShapePoint(-1f, o.y), ShapePoint(o.x, 1f))
        }
        // Through where it usually is, to three quarters of the way to the corners.
        val o = if (at <= MIDDLE) ShapePoint(-0.75f + 0.45f * at / MIDDLE, 0.75f - 0.35f * at / MIDDLE)
            else ShapePoint(-0.3f + 1.05f * (at - MIDDLE) / MIDDLE, 0.4f - 1.15f * (at - MIDDLE) / MIDDLE)
        // The third axis comes forward to the edge of the frame, and goes as far back at most.
        val reach = minOf((o.x + 1) / 0.7f, (1 - o.y) / 0.6f)
        val back = minOf(reach, (1 - o.x) / 0.7f, (o.y + 1) / 0.6f)
        return listOf(
            o, ShapePoint(o.x, -1f), ShapePoint(1f, o.y), ShapePoint(o.x - 0.7f * reach, o.y + 0.6f * reach),
            if (all) ShapePoint(-1f, o.y) else o, if (all) ShapePoint(o.x, 1f) else o,
            if (all) ShapePoint(o.x + 0.7f * back, o.y - 0.6f * back) else o,
        )
    }

    fun toJson(): JSONObject = JSONObject()
        .put("color", strokeArgb).put("width", strokeWidth.toDouble()).put("line", lineStyle.name)
        .put("radius", cornerRadius.toDouble()).put("origin", origin.toDouble())
        .apply { fillArgb?.let { put("fill", it) }; allRays?.let { put("allRays", it) } }

    companion object {
        const val MIDDLE = 0.5f
        /** The roundest corners the settings offer, in points. */
        const val MAX_RADIUS = 60f
        private val AXES = setOf(ShapeKind.AXES, ShapeKind.AXES_2D)

        fun read(o: JSONObject, usual: ShapeStyle = ShapeStyle()) = ShapeStyle(
            o.optInt("color", usual.strokeArgb),
            o.optDouble("width", usual.strokeWidth.toDouble()).toFloat().coerceIn(WidthKind.SHAPE.min, WidthKind.SHAPE.max),
            LineStyle.entries.firstOrNull { it.name == o.optString("line") } ?: usual.lineStyle,
            if (o.has("fill")) o.optInt("fill") else null,
            o.optDouble("radius", 0.0).toFloat().coerceAtLeast(0f),
            o.optDouble("origin", MIDDLE.toDouble()).toFloat().coerceIn(0f, 1f),
            if (o.has("allRays")) o.optBoolean("allRays") else null,
        )

        /** The look of a placed shape. */
        fun of(e: ShapeElement) = ShapeStyle(
            e.strokeArgb, e.strokeWidth, LineStyle.entries.firstOrNull { it.name == e.lineStyle } ?: LineStyle.SOLID, e.fillArgb, e.cornerRadius,
        )
    }
}

/** The style of every kind of shape: its own once it was changed, [usual] until then. */
data class ShapeStyles(val usual: ShapeStyle = ShapeStyle(), private val own: Map<ShapeKind, ShapeStyle> = emptyMap()) {
    fun of(kind: ShapeKind): ShapeStyle = own[kind] ?: usual

    /** The [kind]'s style went from [from] to [to]: only what differs is taken over, only by that kind. */
    fun changed(kind: ShapeKind, from: ShapeStyle, to: ShapeStyle): ShapeStyles {
        val new = of(kind).changed(from, to)
        return if (new == of(kind)) this else copy(own = own + (kind to new))
    }

    /** A placed shape was given another look: the next ones of its kind get that too. Not from a shape drawn with the pen. */
    fun learned(old: ShapeElement, new: ShapeElement): ShapeStyles =
        if (new.byPen || new.shape != old.shape) this else changed(new.shape, ShapeStyle.of(old), ShapeStyle.of(new))

    fun toJson(): JSONObject = JSONObject().put("usual", usual.toJson())
        .put("kinds", JSONObject().apply { own.forEach { (kind, s) -> put(kind.name, s.toJson()) } })

    companion object {
        /** What was saved; [usual] = the look all shapes shared before each kind had its own. */
        fun read(o: JSONObject?, usual: ShapeStyle): ShapeStyles {
            if (o == null) return ShapeStyles(usual)
            val base = o.optJSONObject("usual")?.let { ShapeStyle.read(it, usual) } ?: usual
            val kinds = o.optJSONObject("kinds") ?: return ShapeStyles(base)
            return ShapeStyles(base, ShapeKind.entries.mapNotNull { k -> kinds.optJSONObject(k.name)?.let { k to ShapeStyle.read(it, base) } }.toMap())
        }
    }
}

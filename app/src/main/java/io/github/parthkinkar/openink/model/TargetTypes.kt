package io.github.parthkinkar.openink.model

/**
 * The kinds of things the eraser and the lasso can be limited to. Saved by name: never rename one;
 * a new one goes at the end. Both tools use the same kinds, each with its own [TargetFilter].
 */
enum class TargetType(val label: String) {
    /** Pen strokes, whatever the pen, also on sticky notes and in table cells. */
    HANDWRITING("Handwriting"),
    HIGHLIGHTER("Highlighter"),
    SHAPES("Shapes"),
    TEXT("Typed text"),
    /** Pictures and stickers; for the lasso also the pages of an imported PDF. */
    PICTURES("Pictures"),
    TAPE("Tape"),
    /** Link badges; for the lasso also to-do ticks. */
    LINKS("Link badges"),
    TABLES("Tables"),
    STICKY_NOTES("Sticky notes");

    val bit get() = 1 shl ordinal

    companion object {
        fun of(e: Element): TargetType = when (e) {
            is ImageElement, is PdfPageElement -> PICTURES
            is TextElement -> TEXT
            is ShapeElement -> SHAPES
            is TapeElement -> TAPE
            is LinkMarkElement, is TaskMarkElement -> LINKS
            is TableElement -> TABLES
            is StickyElement -> STICKY_NOTES
        }

        fun ofInk(highlighter: Boolean): TargetType = if (highlighter) HIGHLIGHTER else HANDWRITING

        /**
         * Whether the eraser can take [e] at all. A to-do tick belongs to its task and a PDF page is
         * paper: both only go with the lasso.
         */
        fun erasable(e: Element) = e !is PdfPageElement && e !is TaskMarkElement
    }
}

/** Which [TargetType]s a tool works on, one bit each. */
@JvmInline
value class TargetFilter(val mask: Int) {
    operator fun contains(type: TargetType) = mask and type.bit != 0
    fun allows(e: Element) = TargetType.of(e) in this
    fun allowsInk(highlighter: Boolean) = TargetType.ofInk(highlighter) in this
    fun erases(e: Element) = TargetType.erasable(e) && allows(e)

    /** Pen and highlighter both: ink needn't be looked at one by one. */
    val allInk get() = TargetType.HANDWRITING in this && TargetType.HIGHLIGHTER in this
    val isAll get() = this == ALL
    val isEmpty get() = mask and ALL.mask == 0

    fun with(type: TargetType, on: Boolean) = TargetFilter(if (on) mask or type.bit else mask and type.bit.inv())
    fun toggled(type: TargetType) = with(type, type !in this)

    /** The names of what's on and off, for the saved settings. */
    fun toMap(): Map<String, Boolean> = TargetType.entries.associate { it.name to (it in this) }

    companion object {
        val ALL = only(*TargetType.entries.toTypedArray())
        /** What the eraser needs a deliberate "yes" for. */
        val PROTECTED = only(TargetType.TABLES, TargetType.PICTURES, TargetType.STICKY_NOTES)
        val ERASER_DEFAULT = TargetFilter(ALL.mask and PROTECTED.mask.inv())
        val LASSO_DEFAULT = ALL

        fun only(vararg types: TargetType) = TargetFilter(types.fold(0) { m, t -> m or t.bit })

        /** Reads [toMap]; a kind that isn't in it (saved by an older version) is as in [default]. */
        fun read(default: TargetFilter, saved: (String) -> Boolean?): TargetFilter =
            TargetType.entries.fold(default) { f, t -> f.with(t, saved(t.name) ?: (t in default)) }

        val ERASER_PRESETS = listOf(
            "Highlighter only" to only(TargetType.HIGHLIGHTER),
            "Ink only" to only(TargetType.HANDWRITING, TargetType.HIGHLIGHTER),
        )
        val LASSO_PRESETS = listOf(
            "Handwriting" to only(TargetType.HANDWRITING),
            "Highlighter" to only(TargetType.HIGHLIGHTER),
            "Text" to only(TargetType.TEXT),
            "Pictures" to only(TargetType.PICTURES),
        )
    }
}

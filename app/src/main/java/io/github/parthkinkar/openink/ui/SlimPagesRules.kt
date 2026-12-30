package io.github.parthkinkar.openink.ui

/** How wide the Pages bar is, in dp. */
internal object PagesBarSize {
    const val WIDE = 164f
    const val MEDIUM = 132f
    const val SLIM = 84f
    const val NARROW = 64f

    /**
     * For a [pane] (a whole notebook, or its side of two) with [available] dp left for the bar and
     * the paper: page pictures you can read on a tablet lying down, a little smaller when it stands,
     * and the slim bar in half a screen. 0: no room for the bar.
     */
    fun of(pane: Float, available: Float): Float = when {
        pane >= 1000f && available >= WIDE + 400f -> WIDE
        pane >= 760f && available >= MEDIUM + 400f -> MEDIUM
        available >= SLIM + 112f -> SLIM
        available >= NARROW + 112f -> NARROW
        else -> 0f
    }

    /** The page picture in a bar of [width]. */
    fun picture(width: Float): Float = if (isWide(width)) width - 24f else minOf(56f, width - 22f)

    /** Room for the page count, page pictures of their own height and "Add page" in words. */
    fun isWide(width: Float) = width >= MEDIUM

    /** Room for ⋮ next to the page number. */
    fun hasMenu(width: Float) = width >= SLIM
}

/**
 * Page IDs, not thumbnail list positions, identify navigation and rendering work.
 * Create a new index only when the page list changes; a viewport update doesn't rebuild it.
 * Ambiguous IDs are not navigable (and must not be requested for a thumbnail).
 */
internal class SlimPagesIndex(pageIds: List<String>) {
    private val positions = mutableMapOf<String, Int>()
    private val duplicates = mutableSetOf<String>()

    init {
        pageIds.forEachIndexed { index, id ->
            if (id.isNotEmpty() && id !in duplicates) {
                if (positions.put(id, index) != null) {
                    positions.remove(id)
                    duplicates += id
                }
            }
        }
    }

    fun indexOf(pageId: String?): Int? = pageId?.let(positions::get)

    fun contains(pageId: String): Boolean = pageId in positions

    fun ids(): Set<String> = positions.keys.toSet()
}

/**
 * One instance for an open rail. Observe the actual document page, never a rail card
 * under the finger. Moving the rail's viewport alone must not make it chase the document.
 */
internal class SlimPagesFollow {
    private var lastDocumentPageId: String? = null
    private var pendingPageId: String? = null

    /**
     * Returns a one-shot list index to bring into view, or null to leave the rail alone.
     * The current page has to change first; an already-visible page needs no scrolling.
     * If initial layout or structure hasn't caught up, keep just the most recent target
     * until the list has current data and a measured viewport. A user's own rail scroll
     * consumes that pending target so there is no deferred snap-back on release.
     *
     * Use this on document-page, actual visible-item or user-browsing changes.
     * Cancel any returned scroll command if the user starts browsing before it executes.
     */
    fun observe(
        documentPageId: String?,
        pages: SlimPagesIndex,
        visiblePageIds: Set<String>,
        userBrowsing: Boolean,
    ): Int? {
        if (documentPageId != lastDocumentPageId) {
            lastDocumentPageId = documentPageId
            pendingPageId = documentPageId
        }
        if (userBrowsing) {
            pendingPageId = null
            return null
        }
        val target = pendingPageId ?: return null
        val index = pages.indexOf(target) ?: return null
        if (target in visiblePageIds) {
            pendingPageId = null
            return null
        }
        // Before the first lazy-list layout (or during structure replacement), no
        // visible IDs are useful. Don't consume a target on stale/empty layout data.
        if (visiblePageIds.none(pages::contains)) return null
        pendingPageId = null
        return index
    }
}

/**
 * Identity/revision gate for visible thumbnail jobs. Own one instance per canvas/rail;
 * store no bitmaps or document content here. This is main-thread state; render the
 * supplied page snapshot on the existing serial thumbnail thread.
 */
internal class SlimPagesThumbnails {
    companion object {
        /** The full manager uses 300px thumbnails. The slim rail never needs larger
         * pictures; constrain both edges for unusually long PDF pages too. */
        const val MAX_EDGE_PX = 480

        fun boundedWidth(requestedWidthPx: Int, pageWidth: Float, pageHeight: Float): Int? {
            if (requestedWidthPx <= 0 || !pageWidth.isFinite() || !pageHeight.isFinite()
                || pageWidth <= 0f || pageHeight <= 0f) return null
            val forHeight = kotlin.math.floor(MAX_EDGE_PX.toDouble() * pageWidth / pageHeight)
            if (forHeight < 1.0) return null
            val width = minOf(requestedWidthPx, MAX_EDGE_PX, forHeight.toInt())
            // Check the same Float math native PagePainter uses before allocating
            // its bitmap; corrupt page sizes may otherwise overflow the scale.
            val scale = width / pageWidth
            val height = pageHeight * scale
            if (!scale.isFinite() || scale <= 0f || !height.isFinite()
                || height.toInt() > MAX_EDGE_PX) return null
            return width
        }
    }

    data class Key(val pageId: String, val revision: Long, val widthPx: Int)

    private val revisions = mutableMapOf<String, Long>()
    private var nextRevision = 0L

    /**
     * Keep revisions for surviving unchanged pages, regardless of order. Allocate a new
     * revision for an added page or affected page style/background/content, so an old
     * job cannot win after a page is removed then reappears. A bookmark-only change
     * should pass no changed IDs (its ribbon belongs to the card, not the bitmap).
     */
    fun sync(pages: SlimPagesIndex, changedPageIds: Set<String> = emptySet()) {
        val ids = pages.ids()
        revisions.keys.retainAll(ids)
        ids.forEach { id ->
            if (id !in revisions || id in changedPageIds) bump(id)
        }
    }

    /** A committed ink/object modification invalidates only the affected known page. */
    fun invalidate(pageId: String) {
        if (pageId in revisions) bump(pageId)
    }

    /**
     * Lazy-list composition alone is not enough: prefetched/out-of-view cards must not
     * start render jobs. Width is part of the key so resizing cannot display a stale
     * result. Use bounded widths computed from the actual rail size.
     */
    fun request(pageId: String, visiblePageIds: Set<String>, widthPx: Int): Key? {
        if (widthPx !in 1..MAX_EDGE_PX || pageId !in visiblePageIds) return null
        val revision = revisions[pageId] ?: return null
        return Key(pageId, revision, widthPx)
    }

    /** Check again before publishing a result; ignore canceled/stale jobs. */
    fun accepts(key: Key, visiblePageIds: Set<String>, widthPx: Int): Boolean =
        request(key.pageId, visiblePageIds, widthPx) == key

    private fun bump(id: String) {
        revisions[id] = ++nextRevision
    }
}

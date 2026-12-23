// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
// pairPages and its helpers are Komelia's, moved here from PagedReaderState.kt.
package snd.komelia.ui.reader.image.paged

import snd.komelia.settings.model.PageDisplayLayout
import snd.komelia.settings.model.PageDisplayLayout.DOUBLE_PAGES
import snd.komelia.settings.model.PageDisplayLayout.DOUBLE_PAGES_NO_COVER
import snd.komelia.settings.model.PageDisplayLayout.SINGLE_PAGE
import snd.komelia.ui.reader.image.PageMetadata

/** A book's pages as they are shown: one by one, or two side by side. */
internal fun pairPages(
    pages: List<PageMetadata>,
    layout: PageDisplayLayout,
    offset: Boolean,
): List<List<PageMetadata>> {
    return when (layout) {
        SINGLE_PAGE -> pages.map { listOf(it) }
        DOUBLE_PAGES -> buildSpreadMapForDoublePages(
            pages = pages,
            withCover = true,
            offset = offset
        )

        DOUBLE_PAGES_NO_COVER -> buildSpreadMapForDoublePages(
            pages = pages,
            withCover = false,
            offset = offset
        )
    }
}

private data class DoublePageSegment(
    val singlePages: List<PageMetadata>,
    val landscapePage: PageMetadata?
)

private fun buildSpreadMapForDoublePages(
    pages: List<PageMetadata>,
    withCover: Boolean,
    offset: Boolean
): List<List<PageMetadata>> {
    val segments = constructDoublePageSegments(pages, withCover)

    val processedSpreads = mutableListOf<List<PageMetadata>>()
    for (segment in segments) {
        val segmentPages = segment.singlePages

        if (offset) {
            segmentPages.firstOrNull()?.let { processedSpreads.add(listOf(it)) }
            processedSpreads.addAll(segmentPages.drop(1).chunked(2))
        } else processedSpreads.addAll(segmentPages.chunked(2))

        segment.landscapePage?.let { processedSpreads.add(listOf(it)) }

    }

    return processedSpreads
}

private fun constructDoublePageSegments(
    pages: List<PageMetadata>,
    withCover: Boolean,
): List<DoublePageSegment> {
    val independentSegments = mutableListOf<DoublePageSegment>()

    val pagesToProcess = if (withCover) {
        independentSegments.add(DoublePageSegment(listOf(pages.first()), null))
        pages.drop(1)
    } else pages

    var segmentPages: MutableList<PageMetadata> = mutableListOf()
    for (page in pagesToProcess) {
        if (page.isLandscape()) {
            independentSegments.add(DoublePageSegment(segmentPages, page))
            segmentPages = mutableListOf()
        } else {
            segmentPages.add(page)
        }
    }
    if (segmentPages.isNotEmpty()) independentSegments.add(DoublePageSegment(segmentPages, null))

    return independentSegments
}

/** A book's pages, paired as they are shown side by side, and which of these is in view. */
internal class PagedOn(val spreads: List<List<PageMetadata>>, val index: Int)

/**
 * One page on (or back) from the pages in view, which may be two: pages 2 and 3, then 3 and 4. The rest of the book is
 * paired anew from there. A page as wide as two is always alone, and so is the cover, [withCover]. Null: there is no
 * page that way.
 */
internal fun onByOne(spreads: List<List<PageMetadata>>, index: Int, forward: Boolean, withCover: Boolean): PagedOn? {
    val pages = spreads.flatten()
    val inView = spreads.getOrNull(index) ?: return null
    val pairs = Pairs(pages, withCover)

    val new = if (forward) pages.indexOf(inView.last()) + 1 else pages.indexOf(inView.first()) - 1
    if (new !in pages.indices) return null
    // the page in view next to it stays, unless one of the two is always alone
    val shown = if (forward) {
        if (pairs.isPair(new - 1)) new - 1..new else pairs.from(new)
    } else {
        if (pairs.isPair(new)) new..new + 1 else pairs.upTo(new)
    }
    val before = generateSequence(shown) { if (it.first > 0) pairs.upTo(it.first - 1) else null }.drop(1).toList()
    val after = generateSequence(shown) { if (it.last < pages.lastIndex) pairs.from(it.last + 1) else null }.drop(1)
    return PagedOn((before.reversed() + listOf(shown) + after).map { pages.slice(it) }, index = before.size)
}

private class Pairs(private val pages: List<PageMetadata>, private val withCover: Boolean) {
    /** Whether that page and the one after it can be shown side by side. */
    fun isPair(first: Int): Boolean {
        if (first < 0 || first >= pages.lastIndex) return false
        if (withCover && first == 0) return false
        return !pages[first].isLandscape() && !pages[first + 1].isLandscape()
    }

    fun from(first: Int) = if (isPair(first)) first..first + 1 else first..first
    fun upTo(last: Int) = if (isPair(last - 1)) last - 1..last else last..last
}

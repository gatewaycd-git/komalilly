// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.continuous

import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Keeps the reader at the same spot of the page when the window, and with it each page, takes another size: the
 * device is turned, or a desktop window made wider. The list itself only knows how many pixels of the first page are
 * scrolled off, and that is another spot on a page that is now smaller or larger.
 */
internal class PlaceOnPage(private val list: LazyListState) {
    /** The first item on screen, and how much of it is scrolled off, as a part of its size. */
    private data class Place(val index: Int, val scrolledOff: Float)

    private data class Request(val index: Int, val offset: Int)

    private var place: Place? = null
    private var viewport: IntSize? = null
    private var asked: Request? = null

    /** The pages are taking another size, and the reader hasn't moved since. */
    var isHeld = false
        private set

    /** The reader moved, or the pages are others now: where the list is from here on is the place. */
    fun release() {
        isHeld = false
        asked = null
    }

    /** To be told of each layout of the list. */
    fun onLayout(layout: LazyListLayoutInfo) {
        val first = layout.visibleItemsInfo.firstOrNull() ?: return
        val before = viewport
        viewport = layout.viewportSize
        if (list.isScrollInProgress) release()
        else if (before != null && before != layout.viewportSize && place != null) isHeld = true

        val kept = place
        if (isHeld && kept != null) goBackTo(kept, layout)
        else place = Place(first.index, if (first.size > 0) -first.offset.toFloat() / first.size else 0f)
    }

    private fun goBackTo(kept: Place, layout: LazyListLayoutInfo) {
        val item = layout.visibleItemsInfo.firstOrNull { it.index == kept.index }
        val offset = if (item == null) 0 else (kept.scrolledOff * item.size).roundToInt()
        if (item != null && abs(-item.offset - offset) <= 1) return
        val request = Request(kept.index, offset)
        // asked for already: the list can't go there, as at its very end
        if (request == asked) return
        asked = request
        list.requestScrollToItem(kept.index, offset)
    }
}

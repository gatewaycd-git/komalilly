// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.issues

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyDown
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import snd.komga.client.book.KomgaBookId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * What stays where it is while the covers change their size: the point [part] of the way across cover [index] (0 to 1),
 * at [at] pixels from the strip's beginning. (Its beginning is on the right when it runs right to left.)
 */
internal data class HeldCover(val index: Int, val part: Float, val at: Float)

/**
 * fork (25 Dec, 1.1): the strip of covers in the reader. Small at first; the first touch only makes it grow, so nobody
 * jumps by accident, and the cover touched stays under the finger. Then a tap picks a cover, which gets an Open button.
 */
@Stable
class IssueStripState(internal val list: LazyListState, private val scope: CoroutineScope) {
    var isGrown by mutableStateOf(false)
        private set

    /** The cover with the Open button. */
    var picked by mutableStateOf<KomgaBookId?>(null)
        private set

    internal var held by mutableStateOf<HeldCover?>(null)

    /** A finger, or the button of a mouse, is on it. */
    internal var isTouched by mutableStateOf(false)

    /** This touch made it grow: letting go is no tap on a cover. */
    internal var grewByThisTouch = false

    /** Counts what is no touch of the covers themselves: the wheel, the slider, the keys. */
    internal var touches by mutableIntStateOf(0)
        private set

    /** Set while the strip is on screen. */
    internal var issues: List<KomgaBookId> = emptyList()
    internal var current: KomgaBookId? = null
    internal var onOpen: (KomgaBookId) -> Unit = {}

    /** [at]: where it was touched, in pixels from its beginning; null: by no touch at all, so its middle. */
    internal fun grow(at: Float? = null) {
        if (isGrown || issues.isEmpty()) return
        val x = at ?: (width / 2f)
        held = coverAt(x)?.copy(at = x) ?: return
        isGrown = true
    }

    /** Small again, with the issue that is read in the middle. */
    fun shrink() {
        picked = null
        if (!isGrown) return
        isGrown = false
        held = currentInTheMiddle()
    }

    /** As it comes on screen: small, and nothing picked. */
    internal fun reset() {
        picked = null
        isGrown = false
        held = null
        isTouched = false
        grewByThisTouch = false
    }

    internal fun currentInTheMiddle() = HeldCover(issues.indexOf(current).coerceAtLeast(0), 0.5f, width / 2f)

    internal fun onCoverClick(id: KomgaBookId) {
        when {
            grewByThisTouch -> Unit
            !isGrown -> grow(middleOf(issues.indexOf(id)))
            id == current -> shrink()
            id == picked -> open(id)
            else -> pick(id)
        }
    }

    internal fun open(id: KomgaBookId) {
        shrink()
        onOpen(id)
    }

    private fun pick(id: KomgaBookId) {
        picked = id
        val index = issues.indexOf(id)
        // it stays under the finger, unless a part of it is beyond the edge
        val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return
        val start = item.offset + padding
        val margin = min(item.size / 8f, max(0f, (width - item.size) / 2f))
        val beyond = when {
            start < margin -> start - margin
            start + item.size > width - margin -> start + item.size - (width - margin)
            else -> return
        }
        scope.launch { list.animateScrollBy(beyond) }
    }

    /** The arrow keys move the grown strip by a cover, Enter picks the one in the middle and then opens it. */
    fun onKey(event: KeyEvent, isRightToLeft: Boolean): Boolean {
        if (!isGrown) return false
        val step = when (event.key) {
            Key.DirectionRight -> if (isRightToLeft) -1 else 1
            Key.DirectionLeft -> if (isRightToLeft) 1 else -1
            Key.Enter, Key.NumPadEnter -> 0
            else -> return false
        }
        if (event.type != KeyDown) return true
        touches++
        val middle = coverAt(width / 2f)?.index ?: return true
        if (step == 0) issues.getOrNull(middle)?.let { onCoverClick(it) }
        else {
            picked = null
            val next = (middle + step).coerceIn(issues.indices)
            scope.launch { list.animateScrollToItem(next) }
        }
        return true
    }

    /** A notch of the wheel is a cover. */
    internal fun wheel(notches: Float) {
        touches++
        val cover = list.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: return
        if (held == null) list.dispatchRawDelta(notches * (cover + list.layoutInfo.mainAxisItemSpacing))
    }

    /** With the slider. */
    internal fun slideTo(index: Int) {
        touches++
        picked = null
        list.requestScrollToItem(index.coerceIn(issues.indices))
    }

    private val width get() = list.layoutInfo.viewportSize.width.toFloat()
    private val padding get() = list.layoutInfo.beforeContentPadding

    private fun middleOf(index: Int): Float? =
        list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.let { it.offset + padding + it.size / 2f }

    /** The cover at [x], or the one next to it when that is between two. */
    internal fun coverAt(x: Float): HeldCover? = list.layoutInfo.visibleItemsInfo
        .minByOrNull {
            val start = it.offset + padding
            max(start - x, x - (start + it.size)).coerceAtLeast(0f) + abs(start + it.size / 2f - x) / 10_000f
        }
        ?.let { HeldCover(it.index, ((x - it.offset - padding) / it.size).coerceIn(0f, 1f), x) }

    /** The issue in the middle of the strip. */
    internal val middle: Int get() = coverAt(width / 2f)?.index ?: 0
}

@Composable
fun rememberIssueStripState(): IssueStripState {
    val scope = rememberCoroutineScope()
    return remember { IssueStripState(LazyListState(), scope) }
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.itemlist

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_a_to_z
import org.jetbrains.compose.resources.stringResource
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import snd.komelia.settings.model.AlphabetStripStyle
import snd.komelia.ui.LocalAlphabetStripStyle
import snd.komelia.ui.theme.cornerShape
import snd.komelia.ui.theme.pillShape
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * What the A-Z strip shows and does: [letters] in list order with the index of each one's first item in the whole
 * list (null: nothing starts with it), and [loadUpTo], which brings an index into the loaded items and returns
 * where it is among them. [listOffset]: the whole-list index of the first loaded item (with page numbers, the page's
 * start), so the strip knows which letter is on screen.
 */
class AlphabetJump(
    val letters: List<Pair<Char, Int?>>,
    val loadUpTo: suspend (Int) -> Int,
    val listOffset: Int = 0,
)

/**
 * The strip's letters while they are still being counted: all there, none to jump to yet. So the strip comes with the
 * list and only its letters light up later.
 */
fun uncountedLetters(descending: Boolean): List<Pair<Char, Int?>> {
    val letters = listOf('#') + ('A'..'Z')
    return (if (descending) letters.reversed() else letters).map { it to null }
}

/** Width the strip takes at the list's right edge; the list leaves room for most of it. */
val AlphabetStripWidth = 26.dp

/** The strip's letter for a title: its first letter, or '#' for digits, signs and other alphabets. */
fun letterOf(title: String): Char = title.firstOrNull()?.uppercaseChar()?.takeIf { it in 'A'..'Z' } ?: '#'

/** "Split by letter": the loaded positions that get a letter heading (the first item and each change of letter). */
fun letterHeadings(count: Int, letterAt: (Int) -> Char): List<Int> =
    (0 until count).filter { it == 0 || letterAt(it) != letterAt(it - 1) }

/** A letter heading of "Split by letter": pinned at the top while its letter's items scroll under it. */
@Composable
fun LetterHeading(letter: Char) {
    Text(
        letter.toString(),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(vertical = 6.dp),
    )
}

/** Grid index of loaded position [pos], with [itemsBefore] items ahead of the list and [headings] in it. */
private fun gridIndexOf(pos: Int, headings: List<Int>, itemsBefore: Int): Int =
    itemsBefore + pos + headings.count { it < pos }

/** The loaded position at grid index [index]; a heading counts as the first item under it. */
private fun positionAt(index: Int, headings: List<Int>, itemsBefore: Int): Int {
    // heading i sits at grid index itemsBefore + headings[i] + i
    headings.forEachIndexed { i, h -> if (itemsBefore + h + i == index) return h }
    val headingsAbove = headings.withIndex().count { (i, h) -> itemsBefore + h + i < index }
    return (index - itemsBefore - headingsAbove).coerceAtLeast(0)
}

/**
 * The A-Z strip at the right edge of a grid, in the style set in Library & browsing: [AlphabetStripStyle.PILL] (the
 * letters on a rounded track in the middle, always shown) or [AlphabetStripStyle.THUMB] (one tab showing the letter
 * on screen; the letters appear while it's dragged). Tap or drag to jump to the first item of a letter; a big letter
 * bubble follows the finger. [itemsBefore] = grid items ahead of the list's items (a header row); [headings] = the
 * loaded positions with a letter heading ("Split by letter"), so jumps land on the heading; [loadedCount] = how many
 * items those headings were worked out from, so a jump waits for the newly loaded ones before it scrolls.
 */
@Composable
fun BoxScope.AlphabetStrip(
    jump: AlphabetJump,
    gridState: LazyGridState,
    itemsBefore: Int,
    headings: List<Int> = emptyList(),
    loadedCount: Int = Int.MAX_VALUE,
) {
    val latestHeadings by rememberUpdatedState(headings)
    val latestCount by rememberUpdatedState(loadedCount)
    val style = LocalAlphabetStripStyle.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val letters = jump.letters
    var touching by remember { mutableStateOf<Char?>(null) }
    var jumped by remember { mutableStateOf<Char?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var bubbleY by remember { mutableFloatStateOf(0f) }

    // the letter on screen: the last one starting at or before the first visible item
    val onScreen by remember(letters, headings, itemsBefore, jump.listOffset) {
        derivedStateOf {
            val index = jump.listOffset + positionAt(gridState.firstVisibleItemIndex, headings, itemsBefore)
            letters.lastOrNull { (_, start) -> start != null && start <= index }?.first ?: letters.firstOrNull()?.first
        }
    }

    fun go(slot: Int, slotCenterY: Float) {
        val (letter, index) = letters.getOrNull(slot.coerceIn(0, letters.lastIndex)) ?: return
        touching = letter
        bubbleY = slotCenterY
        if (index == null || letter == jumped) return
        jumped = letter
        job?.cancel()
        job = scope.launch {
            val pos = jump.loadUpTo(index)
            // newly loaded items (and their headings) reach the grid on its next layout: wait for them, or the
            // scroll stops short
            val target = withTimeoutOrNull(3000) {
                snapshotFlow {
                    val t = gridIndexOf(pos, latestHeadings, itemsBefore)
                    t.takeIf { latestCount > pos && gridState.layoutInfo.totalItemsCount > it }
                }.first { it != null }
            } ?: gridIndexOf(pos, latestHeadings, itemsBefore)
            // the first item: back to the very top, so the header row (count, sort chip) shows too
            gridState.scrollToItem(if (pos == 0) 0 else target)
        }
    }

    fun release() {
        touching = null
        jumped = null
    }

    val description = stringResource(Res.string.browse_a_to_z)
    Box(
        Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(AlphabetStripWidth)
            .semantics { contentDescription = description }
    ) {
        when (style) {
            AlphabetStripStyle.PILL -> PillStrip(letters, touching, ::go, ::release)
            // the tab shows where the list is, which isn't known before the letters are counted
            AlphabetStripStyle.THUMB -> if (letters.any { (_, start) -> start != null })
                ThumbStrip(letters, touching ?: onScreen, touching != null, ::go, ::release)
        }
    }

    // the big letter beside the finger
    val letter = touching
    if (letter != null) {
        val size = 56.dp
        val sizePx = with(density) { size.toPx() }
        val stripPx = with(density) { (AlphabetStripWidth + 12.dp).roundToPx() }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.align(Alignment.TopEnd)
                .offset { IntOffset(-stripPx, (bubbleY - sizePx / 2).roundToInt().coerceAtLeast(0)) }
                .size(size)
                .shadow(4.dp, CircleShape)
                .background(MaterialTheme.colorScheme.primary, CircleShape),
        ) {
            Text(
                letter.toString(),
                fontSize = 28.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}

/** A column of [count] slots of [slotPx] each, starting [topPx] down; [offsetPx]: from there to the strip's top. */
private class Slots(
    val count: Int,
    val topPx: Float,
    val slotPx: Float,
    val offsetPx: () -> Float,
    val onSlot: (Int, Float) -> Unit,
    val onEnd: () -> Unit,
) {
    fun touchedAt(y: Float) {
        val slot = ((y - topPx) / slotPx).toInt().coerceIn(0, (count - 1).coerceAtLeast(0))
        onSlot(slot, offsetPx() + topPx + (slot + 0.5f) * slotPx)
    }
}

/**
 * Taps and drags along [slots], always as they are now: the strip gets another height when the device is turned or the
 * bar over the list goes, also in the middle of a drag. Measured by the old height, a tap went to another letter.
 */
private fun Modifier.slotGestures(slots: () -> Slots): Modifier = this
    .pointerInput(Unit) {
        detectTapGestures(onPress = { slots().touchedAt(it.y); tryAwaitRelease(); slots().onEnd() })
    }
    .pointerInput(Unit) {
        detectVerticalDragGestures(
            onDragStart = { slots().touchedAt(it.y) },
            onDragEnd = { slots().onEnd() },
            onDragCancel = { slots().onEnd() },
            onVerticalDrag = { change, _ -> slots().touchedAt(change.position.y) },
        )
    }

/** Pill: the letters bunched in the middle on a rounded track; the touched letter in an accent circle. */
@Composable
private fun PillStrip(
    letters: List<Pair<Char, Int?>>,
    touching: Char?,
    onSlot: (Int, Float) -> Unit,
    onEnd: () -> Unit,
) {
    val density = LocalDensity.current
    var trackTop by remember { mutableFloatStateOf(0f) }
    var boxTop by remember { mutableFloatStateOf(0f) }
    BoxWithConstraints(
        Modifier.fillMaxSize().padding(vertical = 8.dp).onGloballyPositioned { boxTop = it.positionInRoot().y },
        contentAlignment = Alignment.Center,
    ) {
        val pad = 6.dp
        // whole pixels, as they are drawn: rounded only there, the letters further down were beside their slots
        val slotPx = with(density) {
            floor(((maxHeight - pad * 2) / letters.size.coerceAtLeast(1)).coerceAtMost(17.dp).toPx()).coerceAtLeast(1f)
        }
        val slot = with(density) { slotPx.toDp() }
        // too short for every letter: every other one is a dot, still a target
        val compact = slot < 12.dp
        val padPx = with(density) { pad.toPx() }
        val slots by rememberUpdatedState(
            Slots(
                count = letters.size,
                // the touches are told from the first letter on, inside the track's padding: with that taken off once
                // more, a tap went to the letter above where they are small (phone sideways)
                topPx = 0f,
                slotPx = slotPx,
                // from the first letter to the strip's top (+8dp padding), so the bubble lines up with the finger
                offsetPx = { trackTop - boxTop + padPx + with(density) { 8.dp.toPx() } },
                onSlot = onSlot,
                onEnd = onEnd,
            )
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .onGloballyPositioned { trackTop = it.positionInRoot().y }
                .clip(pillShape())
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(vertical = pad, horizontal = 2.dp)
                .slotGestures { slots },
        ) {
            letters.forEachIndexed { i, (letter, index) ->
                val active = letter == touching
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(width = 20.dp, height = slot)
                        .then(
                            if (active) Modifier.background(MaterialTheme.colorScheme.primary, CircleShape)
                            else Modifier
                        ),
                ) {
                    Text(
                        if (compact && i % 2 == 1 && !active) "•" else letter.toString(),
                        fontSize = if (compact) 9.sp else 10.5.sp,
                        lineHeight = if (compact) 9.sp else 11.sp,
                        // fork: its full height, centred on a slot that can be shorter (the next one is a dot):
                        // squeezed into it, B read as R and J, L as I (phone sideways)
                        modifier = Modifier.wrapContentHeight(unbounded = true),
                        softWrap = false,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = when {
                            active -> MaterialTheme.colorScheme.onPrimary
                            index == null -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }
}

/**
 * Letter thumb: one tab on the edge showing [current] (the letter on screen, or the touched one). Touching the edge
 * shows the letters over its whole height; dragging moves the tab and jumps.
 */
@Composable
private fun ThumbStrip(
    letters: List<Pair<Char, Int?>>,
    current: Char?,
    dragging: Boolean,
    onSlot: (Int, Float) -> Unit,
    onEnd: () -> Unit,
) {
    val density = LocalDensity.current
    val shown by animateFloatAsState(if (dragging) 1f else 0f)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val pad = 8.dp
        val padPx = with(density) { pad.toPx() }
        val slotPx = (constraints.maxHeight - padPx * 2) / letters.size.coerceAtLeast(1)
        val slotDp = with(density) { slotPx.toDp() }
        val compact = slotDp < 12.dp
        // the letters, only while touched
        Column(
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize()
                .alpha(shown)
                .padding(vertical = pad)
                .clip(pillShape())
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)),
        ) {
            letters.forEachIndexed { i, (letter, index) ->
                Text(
                    if (compact && i % 2 == 1) "•" else letter.toString(),
                    fontSize = if (compact) 9.sp else 10.5.sp,
                    lineHeight = if (compact) 9.sp else 11.sp,
                    // fork: one slot each, the letter at its full height over it (see the strip above)
                    modifier = Modifier.height(with(density) { floor(slotPx).toDp() })
                        .wrapContentHeight(unbounded = true),
                    softWrap = false,
                    fontWeight = if (letter == current) FontWeight.Bold else FontWeight.Medium,
                    color = when {
                        letter == current -> MaterialTheme.colorScheme.primary
                        index == null -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
        // the tab, at its letter's height
        val slot = letters.indexOfFirst { it.first == current }.coerceAtLeast(0)
        val thumbHeight = 36.dp
        val thumbPx = with(density) { thumbHeight.toPx() }
        val y = (padPx + (slot + 0.5f) * slotPx - thumbPx / 2)
            .coerceIn(0f, (constraints.maxHeight - thumbPx).coerceAtLeast(0f))
        if (current != null) Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.align(Alignment.TopEnd)
                .offset { IntOffset(0, y.roundToInt()) }
                .size(width = AlphabetStripWidth, height = thumbHeight)
                .shadow(3.dp, cornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primary, cornerShape(12.dp)),
        ) {
            Text(
                current.toString(),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }
        // the whole edge is the target, as on the Pill
        val slots by rememberUpdatedState(
            Slots(letters.size, topPx = padPx, slotPx = slotPx, offsetPx = { 0f }, onSlot = onSlot, onEnd = onEnd)
        )
        Box(Modifier.fillMaxSize().slotGestures { slots })
    }
}

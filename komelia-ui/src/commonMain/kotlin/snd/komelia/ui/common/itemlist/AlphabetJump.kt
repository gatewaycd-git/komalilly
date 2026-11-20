// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.itemlist

import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * What the A-Z strip shows and does: [letters] in list order with the index of each one's first item in the whole
 * list (null: nothing starts with it), and [loadUpTo], which brings an index into the loaded items and returns
 * where it is among them.
 */
class AlphabetJump(
    val letters: List<Pair<Char, Int?>>,
    val loadUpTo: suspend (Int) -> Int,
)

/** Width the strip takes at the list's right edge; the list leaves this much room. */
val AlphabetStripWidth = 22.dp

/**
 * Letters down the right edge of a grid: tap one, or drag along the strip, to jump to the first item starting with
 * it. [itemsBefore] = grid items ahead of the list's items (a header row). Letters with nothing are dimmed.
 */
@Composable
fun BoxScope.AlphabetStrip(jump: AlphabetJump, gridState: LazyGridState, itemsBefore: Int) {
    val scope = rememberCoroutineScope()
    var active by remember { mutableStateOf<Char?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    val letters = jump.letters

    fun go(slot: Int) {
        val (letter, index) = letters.getOrNull(slot.coerceIn(0, letters.lastIndex)) ?: return
        if (index == null || letter == active) return
        active = letter
        job?.cancel()
        job = scope.launch {
            // the first item: back to the very top, so the header row (count, sort chip) shows too
            val target = jump.loadUpTo(index).let { if (it == 0) 0 else it + itemsBefore }
            // newly loaded items reach the grid on its next layout: wait for them, or the scroll stops short
            withTimeoutOrNull(3000) {
                snapshotFlow { gridState.layoutInfo.totalItemsCount }.first { it > target }
            }
            gridState.scrollToItem(target)
        }
    }

    BoxWithConstraints(
        Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(AlphabetStripWidth).padding(vertical = 8.dp)
    ) {
        val slotHeight = maxHeight / letters.size.coerceAtLeast(1)
        // too short for every letter: every other one is a dot, still a target
        val compact = slotHeight < 13.dp
        val slotPx = constraints.maxHeight.toFloat() / letters.size.coerceAtLeast(1)
        fun slotAt(y: Float) = (y / slotPx).toInt()
        Column(
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize()
                .semantics { contentDescription = "A to Z" }
                .pointerInput(letters) {
                    detectTapGestures(onPress = { go(slotAt(it.y)); tryAwaitRelease(); active = null })
                }
                .pointerInput(letters) {
                    detectVerticalDragGestures(
                        onDragStart = { go(slotAt(it.y)) },
                        onDragEnd = { active = null },
                        onDragCancel = { active = null },
                        onVerticalDrag = { change, _ -> go(slotAt(change.position.y)) },
                    )
                },
        ) {
            letters.forEachIndexed { i, (letter, index) ->
                val shown = if (compact && i % 2 == 1) "•" else letter.toString()
                Text(
                    shown,
                    fontSize = if (compact) 9.sp else 11.sp,
                    lineHeight = if (compact) 9.sp else 11.sp,
                    fontWeight = if (letter == active) FontWeight.Bold else FontWeight.Medium,
                    color = when {
                        letter == active -> MaterialTheme.colorScheme.tertiary
                        index == null -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        else -> MaterialTheme.colorScheme.primary
                    },
                )
            }
        }
    }
}

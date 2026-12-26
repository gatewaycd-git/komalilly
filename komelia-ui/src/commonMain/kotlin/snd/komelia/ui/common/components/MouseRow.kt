// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_scroll_back
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_scroll_on
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.platform.cursorForHand
import kotlin.math.abs

/**
 * fork (the user, 26 Dec): a row that scrolls sideways could only be moved by a finger, or by Shift and the wheel,
 * which nothing said. With the mouse over it an arrow at each side with more to see goes on by about a rowful, and the
 * row can be dragged. A finger finds it as before. [content] is the row itself, with the same [state].
 */
@Composable
fun MouseRow(state: LazyListState, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    MouseRow(state, { state.rowfulOn() }, { state.rowfulBack() }, modifier, content)

@Composable
fun MouseRow(state: ScrollState, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    MouseRow(state, { state.viewportSize * PART_OF_ROW }, { state.viewportSize * PART_OF_ROW }, modifier, content)

@Composable
private fun MouseRow(
    state: ScrollableState,
    on: () -> Float,
    back: () -> Float,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var isMouseOver by remember { mutableStateOf(false) }
    Box(modifier.tellsOfMouse { isMouseOver = it }) {
        Box(Modifier.draggedByMouse(state)) { content() }
        RowArrow(
            isWanted = isMouseOver,
            hasMore = state.canScrollBackward,
            icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            description = stringResource(Res.string.button_scroll_back),
            alignment = Alignment.CenterStart,
            onClick = { scope.launch { state.animateScrollBy(-back()) } },
        )
        RowArrow(
            isWanted = isMouseOver,
            hasMore = state.canScrollForward,
            icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            description = stringResource(Res.string.button_scroll_on),
            alignment = Alignment.CenterEnd,
            onClick = { scope.launch { state.animateScrollBy(on()) } },
        )
    }
}

@Composable
private fun BoxScope.RowArrow(
    isWanted: Boolean,
    hasMore: Boolean,
    icon: ImageVector,
    description: String,
    alignment: Alignment,
    onClick: () -> Unit,
) {
    // at the row's end it stays, dimmed, until the mouse leaves: one click too many would open the book under it
    var isShown by remember { mutableStateOf(false) }
    LaunchedEffect(isWanted, hasMore) { isShown = isWanted && (isShown || hasMore) }
    AnimatedVisibility(
        visible = isShown,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.align(alignment).padding(horizontal = 6.dp),
    ) {
        val colors = MaterialTheme.colorScheme
        Surface(
            onClick = { if (hasMore) onClick() },
            shape = CircleShape,
            color = if (hasMore) colors.primary else colors.surfaceContainerHighest,
            contentColor = if (hasMore) colors.onPrimary else colors.onSurfaceVariant.copy(alpha = .5f),
            shadowElevation = 4.dp,
            modifier = Modifier.size(44.dp).cursorForHand(),
        ) {
            Icon(icon, description, Modifier.padding(8.dp))
        }
    }
}

/** Only a mouse is told of: a finger has no use for the arrows, and they would be in its way. */
private fun Modifier.tellsOfMouse(onChange: (isOver: Boolean) -> Unit) = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val isMouse = event.changes.any { it.type == PointerType.Mouse }
            onChange(isMouse && event.type != PointerEventType.Exit)
        }
    }
}

/** What scrolls sideways goes along with a mouse that is held down on it, and on a little when it is let go. */
fun Modifier.draggedByMouse(state: ScrollableState): Modifier = composed {
    val scope = rememberCoroutineScope()
    val fling = ScrollableDefaults.flingBehavior()
    // content that is read from the right begins there
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
    pointerInput(state, forward) { awaitEachGesture { dragRow(state, forward, scope, fling) } }
}

/** Looked at before the cards see it, so that letting go after a drag is no click on one. */
private suspend fun AwaitPointerEventScope.dragRow(
    state: ScrollableState,
    forward: Float,
    scope: CoroutineScope,
    fling: FlingBehavior,
) {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    if (down.type != PointerType.Mouse) return
    val speed = VelocityTracker().apply { addPointerInputChange(down) }
    var last = down.position.x
    var isDragged = false
    do {
        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return
        speed.addPointerInputChange(change)
        if (!isDragged && abs(change.position.x - down.position.x) > viewConfiguration.touchSlop) {
            isDragged = true
            scope.launch { state.stopScroll() }
        }
        if (isDragged) {
            state.dispatchRawDelta((change.position.x - last) * forward)
            last = change.position.x
            change.consume()
        }
    } while (change.pressed)
    val velocity = speed.calculateVelocity().x * forward
    if (isDragged) scope.launch { state.scroll { with(fling) { performFling(velocity) } } }
}

/** How far to go on so that the first card that is cut off at the end is the first one shown. */
internal fun LazyListState.rowfulOn(): Float {
    val end = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
    val cutOff = layoutInfo.visibleItemsInfo.firstOrNull { it.offset + it.size > end }
    return cutOff?.offset?.takeIf { it > 0 }?.toFloat() ?: rowWidth()
}

/** How far to go back so that the last card that is cut off at the beginning is the last one shown. */
internal fun LazyListState.rowfulBack(): Float {
    val cutOff = layoutInfo.visibleItemsInfo.lastOrNull { it.offset < 0 } ?: return rowWidth()
    return (rowWidth() - cutOff.offset - cutOff.size).takeIf { it > 0 } ?: rowWidth()
}

private fun LazyListState.rowWidth(): Float =
    (layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding).coerceAtLeast(1).toFloat()

private const val PART_OF_ROW = .8f

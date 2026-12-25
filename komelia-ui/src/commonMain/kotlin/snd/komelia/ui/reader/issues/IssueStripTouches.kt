// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.issues

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs

/** Looked at before the list and the covers see them: a finger scrolls the list as any other; a mouse drags it here. */
internal fun Modifier.stripTouches(state: IssueStripState, isRightToLeft: Boolean) = this
    .pointerInput(state, isRightToLeft) { awaitEachGesture { watchTouch(state, isRightToLeft) } }
    .pointerInput(state, isRightToLeft) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Scroll) continue
                event.changes.forEach { onWheel(state, it, isRightToLeft) }
            }
        }
    }

private suspend fun AwaitPointerEventScope.watchTouch(state: IssueStripState, isRightToLeft: Boolean) {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    val touch = StripTouch(state, along(down, isRightToLeft), viewConfiguration.touchSlop)
    try {
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            touch.moveTo(along(change, isRightToLeft), change)
        } while (change.pressed)
        // the cover under it has had its click by then
        awaitPointerEvent(PointerEventPass.Final)
    } finally {
        touch.end()
    }
}

/** In pixels from the strip's beginning, which is on the right when it runs right to left. */
private fun AwaitPointerEventScope.along(change: PointerInputChange, isRightToLeft: Boolean) =
    if (isRightToLeft) size.width - change.position.x else change.position.x

/** One touch, from [start] on until it is let go. */
private class StripTouch(private val state: IssueStripState, private val start: Float, private val slop: Float) {
    private var last = start
    private var isDragged = false

    init {
        state.isTouched = true
        state.grewByThisTouch = !state.isGrown
        state.grow(start)
    }

    fun moveTo(at: Float, change: PointerInputChange) {
        // while they grow, the cover goes along with the finger
        state.held = state.held?.copy(at = at)
        if (change.type == PointerType.Mouse) drag(at, change)
        last = at
    }

    private fun drag(at: Float, change: PointerInputChange) {
        if (abs(at - start) > slop) isDragged = true
        if (!isDragged) return
        if (state.held == null) state.list.dispatchRawDelta(last - at)
        change.consume() // and so letting go of it is no click
    }

    fun end() {
        state.isTouched = false
        state.grewByThisTouch = false
    }
}

private fun AwaitPointerEventScope.onWheel(
    state: IssueStripState,
    change: PointerInputChange,
    isRightToLeft: Boolean,
) {
    val turned = change.scrollDelta.x + change.scrollDelta.y
    change.consume()
    if (turned == 0f) return
    if (!state.isGrown) state.grow(if (isRightToLeft) size.width - change.position.x else change.position.x)
    else state.wheel(turned)
}

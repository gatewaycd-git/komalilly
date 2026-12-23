// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import snd.komelia.ui.reader.image.ScreenScaleState
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// let go this far from where the finger went down, the page turns, however slowly it went: about 6 mm on any screen
private val TURN_DISTANCE = 40.dp

// a flick needs less: this far, at this speed (dp in a second)
private val FLICK_DISTANCE = 16.dp
private val FLICK_SPEED = 300.dp

// between a page and the one that comes in beside it
private val PAGE_GAP = 16.dp

private const val SETTLE_STIFFNESS = 800f

// a page there is nothing behind gives way this much of the finger's way
private const val NOTHING_THERE = 0.3f

// until the reader shows what was turned to; it says so within milliseconds, also while that is still being loaded
private const val TURN_SHOWN_MS = 2000L

/** What swipes do in the reader as it is now. */
internal class ReaderSwipes(
    /** Null: sideways swipes do nothing (switched off, the controls are open, continuous mode). */
    val turns: SwipeTurns?,
    val direction: LayoutDirection,
    val onTurn: (forward: Boolean) -> Unit,
    /** Null: a long swipe up does nothing ("Reader controls by double tap or swipe up" is off, or they are open). */
    val onSwipeUp: (() -> Unit)?,
    /** Whether a finger that goes up moves the page, or scrolls: that comes first. */
    val movesUpwards: () -> Boolean,
) {
    fun isForward(fingerMovesLeft: Boolean) = (direction == LayoutDirection.Ltr) == fingerMovesLeft
}

/** What a sideways swipe finds and leads to. */
class SwipeTurns(
    /** What is in view: another one when the page has turned, the same while it is moved, zoomed or loaded. */
    val inView: Any,
    val scale: ScreenScaleState,
    val canTurn: (forward: Boolean) -> Boolean,
    /** Null: what is turned to isn't another page beside this one (the panels of a page). */
    val pages: SwipedPages? = null,
    /** Null: the same as a tap on that side. */
    val onTurn: ((forward: Boolean) -> Unit)? = null,
)

/** The pages a swipe moves, drawn beside the one the reader shows itself. */
class SwipedPages(
    /** The page in view as it is now, to be drawn still when the reader has gone on. */
    val here: () -> SwipedView,
    /** What going on or back leads to; null: not known yet (another book). */
    val beside: suspend (forward: Boolean) -> SwipedView?,
)

/**
 * What fills the reader's window, with the page (or both) [width] pixels wide in the middle of it. [staying]: how wide
 * the one of two pages is that is in view now and stays; 0 if none does.
 */
class SwipedView(val width: Float, val staying: Float = 0f, val content: @Composable () -> Unit)

/** Whether a page let go [moved] from its place, at [speed] (a second), turns; both to the same side alike signed. */
internal fun Density.isPageTurn(moved: Float, speed: Float): Boolean {
    val isFlick = abs(speed) >= FLICK_SPEED.toPx()
    return when {
        isFlick && sign(speed) != sign(moved) -> false
        isFlick -> abs(moved) >= FLICK_DISTANCE.toPx()
        else -> abs(moved) >= TURN_DISTANCE.toPx()
    }
}

/**
 * fork (23 Dec): the page that goes with the finger. It used to stay put until the finger was lifted, and a swipe that
 * was too slow, too short or too much askew did nothing and gave no sign.
 *
 * The reader turns at once when the page is let go; what is left is only the picture of it: the old page goes on its
 * way out beside the new one. So a swipe that begins before that is over finds the reader where it should be.
 *
 * Two pages side by side go on by one, so that a picture over two pages is seen whole whichever way they are paired:
 * the page that stays goes from one side to the other, and the next one follows it. What shows is only as wide as the
 * two pages, or that one would be seen waiting beside them.
 */
@Stable
internal class PageSwipe(private val scope: CoroutineScope) {
    /** How far the page the swipe began on is from its place. */
    private var moved by mutableFloatStateOf(0f)
    private var start by mutableStateOf<Start?>(null)
    private var turned by mutableStateOf<Turned?>(null)
    private var beside by mutableStateOf<Beside?>(null)

    /** How far a page goes until the next one is in its place. */
    private var step by mutableFloatStateOf(0f)

    /** How much of the window's width shows, in the middle; null: all of it. */
    var seen by mutableStateOf<Float?>(null)
        private set
    private var settling: Job? = null
    private var finding: Job? = null

    /** What the reader shows, as of the last time it was drawn. */
    var inView by mutableStateOf<Any?>(null)

    /** The window a swipe goes over. [isWhole]: the page isn't wider, so there is nothing to move it for. */
    class Window(val width: Float, val gap: Float, val isWhole: Boolean)

    private class Start(val inView: Any, val here: SwipedView?, val window: Window) {
        val width = here?.width ?: window.width
    }

    private class Turned(val isLeftward: Boolean)
    private class Beside(val isLeftward: Boolean, val view: SwipedView?)

    val isOn get() = start != null

    /** A swipe begins, on the page as it is, also if it is still on its way to its place. */
    fun begin(turns: SwipeTurns, window: Window): Float {
        settling?.cancel()
        moved = pageX(turns.inView)
        startOn(turns, window)
        return moved
    }

    private fun startOn(turns: SwipeTurns, window: Window) {
        turned = null
        beside = null
        start = Start(turns.inView, turns.pages?.here?.invoke(), window).also { stepBeside(it, null) }
    }

    /** Sets how [view] comes in beside the page that [began] is about. */
    private fun stepBeside(began: Start, view: SwipedView?) {
        val window = began.window
        if (view != null && view.staying > 0f && window.isWhole) {
            step = (began.width + view.width) / 2 - view.staying
            seen = max(began.width, view.width)
        } else {
            // just outside the window, so on a wide one it comes in at once, not after a dark stretch
            step = (window.width + max(began.width, view?.width ?: 0f)) / 2 + window.gap
            seen = null
        }
    }

    /** The finger has taken the page to [x]. */
    fun dragTo(x: Float, swipes: ReaderSwipes) {
        val turns = swipes.turns ?: return
        val began = start ?: return
        // the page changed under the finger: a key, or the swipe before this one
        if (began.inView != turns.inView) startOn(turns, began.window)
        val isLeftward = x < 0
        val forward = swipes.isForward(isLeftward)
        moved = if (turns.canTurn(forward)) x.coerceIn(-step, step) else x * NOTHING_THERE
        if (beside?.isLeftward != isLeftward) find(isLeftward, forward, turns)
    }

    private fun find(isLeftward: Boolean, forward: Boolean, turns: SwipeTurns) {
        finding?.cancel()
        beside = Beside(isLeftward, null)
        val began = start ?: return
        stepBeside(began, null)
        val pages = turns.pages ?: return
        if (!turns.canTurn(forward)) return
        finding = scope.launch {
            val view = pages.beside(forward)
            stepBeside(began, view)
            beside = Beside(isLeftward, view)
        }
    }

    /** The finger is off, or it was no swipe after all: the page goes back to its place. */
    fun back(speed: Float = 0f) = settle({ 0f }, speed) { end() }

    /** Let go for a turn, which the reader does now: the page goes on out; back, where none comes in beside it. */
    fun turn(isLeftward: Boolean, speed: Float) {
        val began = start ?: return
        if (began.here == null) return back()
        turned = Turned(isLeftward)
        settle({ if (isLeftward) -step else step }, speed) {
            val shown = withTimeoutOrNull(TURN_SHOWN_MS) { snapshotFlow { inView }.first { it != began.inView } }
            // nothing came of it (the next book couldn't be opened): the page is still the same, and comes back
            if (shown == null) {
                turned = null
                back()
            } else end()
        }
    }

    private fun settle(to: () -> Float, speed: Float, then: suspend () -> Unit) {
        settling?.cancel()
        settling = scope.launch {
            // how far it goes is only known with what comes in; that is no wait, a page not loaded yet says so
            finding?.join()
            val from = moved
            val target = to()
            val towards = if (sign(speed) == sign(target - from)) speed else 0f
            animate(from, target, towards, spring(stiffness = SETTLE_STIFFNESS, visibilityThreshold = 1f)) { x, _ ->
                moved = x.coerceIn(min(from, target), max(from, target))
            }
            then()
        }
    }

    private fun end() {
        finding?.cancel()
        moved = 0f
        start = null
        beside = null
        turned = null
        seen = null
    }

    /** The turn made, once the reader shows what it led to. */
    private fun turnShown(inView: Any): Turned? = turned.takeIf { start.let { it != null && it.inView != inView } }

    /** Where the page is that the reader shows, [inView]: beside the old one once it has turned. */
    fun pageX(inView: Any): Float {
        if (!isOn) return 0f
        val turn = turnShown(inView) ?: return moved
        return if (turn.isLeftward) moved + step else moved - step
    }

    /** Where the other one is that shows, [other]: the old one, or the one coming in. */
    fun otherX(inView: Any): Float =
        if (turnShown(inView) != null) moved else if (moved < 0) moved + step else moved - step

    fun other(inView: Any): (@Composable () -> Unit)? =
        (if (turnShown(inView) != null) start?.here else beside?.view)?.content

}

/** Where the swipe has the page the reader shows, or the other one. */
private fun Modifier.swiped(swipe: PageSwipe, inView: Any, isOther: Boolean): Modifier =
    drawWithContent {
        val seen = swipe.seen ?: size.width
        if (!swipe.isOn) drawContent()
        else clipRect(left = (size.width - seen) / 2, right = (size.width + seen) / 2) {
            this@drawWithContent.drawContent()
        }
    }.graphicsLayer { translationX = if (isOther) swipe.otherX(inView) else swipe.pageX(inView) }

/** [content], the page the reader shows, where the swipe has it, and beside it what comes in or goes out. */
@Composable
internal fun SwipedPage(swipe: PageSwipe, inView: Any, content: @Composable () -> Unit) {
    SideEffect { swipe.inView = inView }
    Box(
        modifier = Modifier.fillMaxSize().swiped(swipe, inView, isOther = false),
        contentAlignment = Alignment.Center,
    ) { content() }
    swipe.other(inView)?.let { other ->
        Box(
            // only a picture of it: a screen reader hears of the page that is there
            modifier = Modifier.fillMaxSize().clearAndSetSemantics { }.swiped(swipe, inView, isOther = true),
            contentAlignment = Alignment.Center,
        ) { other() }
    }
}

/**
 * Watches swipes without taking the touches from the page's own pan and zoom. A finger that goes sideways, up to 45
 * degrees askew, turns the page, where a page zoomed in on can't be moved any further that way (seen when the finger
 * goes down, so such a page is moved first). A long swipe up (a quarter of the height) calls onSwipeUp, where there is
 * one: a thumb that begins sideways and then goes up means that too. One finger only: a pinch is never a swipe.
 */
internal fun Modifier.readerSwipes(swipe: PageSwipe, swipes: State<ReaderSwipes>): Modifier = pointerInput(swipe) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        SwipeGesture(swipe, swipes, down).run { follow() }
    }
}

private class SwipeGesture(
    private val swipe: PageSwipe,
    private val swipes: State<ReaderSwipes>,
    private val down: PointerInputChange,
) {
    private enum class Way { NOT_YET, SIDEWAYS, OTHER }

    private val scale = swipes.value.turns?.scale
    private val leftTurns = scale != null && !scale.canPanHorizontally(fingerMovesLeft = true)
    private val rightTurns = scale != null && !scale.canPanHorizontally(fingerMovesLeft = false)
    private val onSwipeUp = swipes.value.run { onSwipeUp.takeIf { !movesUpwards() } }
    private val speed = VelocityTracker().also { it.addPosition(down.uptimeMillis, down.position) }
    private var way = Way.NOT_YET

    /** Where the page is when the finger is where it went down. */
    private var pageStart = 0f

    suspend fun AwaitPointerEventScope.follow() {
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                if (event.changes.size > 1 || change == null) return
                val isLifted = !change.pressed
                // a device that stutters can leave out the way there: only where the finger was lifted is told then
                if (!isLifted || !change.isConsumed && change.positionChangedIgnoreConsumed()) moved(change)
                if (isLifted) return lifted(change)
            }
        } finally {
            // a second finger, or the reader is gone or laid out anew
            if (way == Way.SIDEWAYS) notSideways()
        }
    }

    private fun notSideways() {
        swipe.back()
        scale?.onPageSwipeOver()
    }

    /** More up than sideways, and at least [distance]. */
    private fun Offset.isUpwards(distance: Float) = -y > distance && abs(y) > abs(x) * 1.5f

    private fun AwaitPointerEventScope.moved(change: PointerInputChange) {
        speed.addPosition(change.uptimeMillis, change.position)
        val gone = change.position - down.position
        if (way == Way.NOT_YET) decide(gone)
        if (way != Way.SIDEWAYS) return
        if (onSwipeUp != null && gone.isUpwards(viewConfiguration.touchSlop * 3)) {
            way = Way.OTHER
            return notSideways()
        }
        val x = (pageStart + gone.x).coerceIn(
            if (leftTurns) Float.NEGATIVE_INFINITY else 0f,
            if (rightTurns) Float.POSITIVE_INFINITY else 0f,
        )
        swipe.dragTo(x, swipes.value)
    }

    private fun AwaitPointerEventScope.decide(gone: Offset) {
        val slop = viewConfiguration.touchSlop
        val turns = swipes.value.turns
        when {
            abs(gone.x) >= slop && abs(gone.x) >= abs(gone.y) -> {
                val isTurn = turns != null && (if (gone.x < 0) leftTurns else rightTurns)
                way = if (isTurn) Way.SIDEWAYS else Way.OTHER
                if (turns == null || !isTurn) return
                turns.scale.onPageSwipe()
                // from here on, so the page doesn't jump
                val window = PageSwipe.Window(size.width.toFloat(), PAGE_GAP.toPx(), isWhole = leftTurns && rightTurns)
                pageStart = swipe.begin(turns, window) - sign(gone.x) * slop
            }

            abs(gone.y) >= slop * 3 -> way = Way.OTHER
        }
    }

    private suspend fun AwaitPointerEventScope.lifted(change: PointerInputChange) {
        val gone = change.position - down.position
        val isSideways = way == Way.SIDEWAYS
        way = Way.OTHER
        // the touch was taken from the app (Android's Back, a call): that comes as a finger lifted and used already
        val isTaken = change.isConsumed
        if (!isSideways) {
            if (gone.isUpwards(size.height / 4f) && !isTaken) onSwipeUp?.invoke()
            // a finger that moved is no tap, also where no page is under it to say so; the page's own pan goes first
            if (gone.getDistance() > viewConfiguration.touchSlop) {
                awaitPointerEvent(PointerEventPass.Main).changes.forEach { it.consume() }
            }
            return
        }
        // no tap as well, where the page has left the finger's place
        change.consume()
        val now = swipes.value
        val forward = now.isForward(fingerMovesLeft = gone.x < 0)
        val velocity = speed.calculateVelocity().x
        val canTurn = now.turns?.canTurn?.invoke(forward) == true && (if (gone.x < 0) leftTurns else rightTurns)
        if (!isTaken && canTurn && isPageTurn(gone.x, velocity)) {
            swipe.turn(isLeftward = gone.x < 0, velocity)
            now.onTurn(forward)
        } else swipe.back(velocity)
    }
}

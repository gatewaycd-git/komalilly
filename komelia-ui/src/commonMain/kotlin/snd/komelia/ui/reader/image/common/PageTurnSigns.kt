// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import snd.komelia.ui.theme.cornerShape

/** How long the signs stay after the mouse came to rest. */
internal const val SIGNS_STAY_MILLIS = 2500L

internal val signBackground = Color(0xDB101813)

/** The three parts of the page a click or a tap tells apart. */
internal enum class PagePart {
    LEFT, MIDDLE, RIGHT;

    companion object {
        fun at(x: Float, width: Int): PagePart = when {
            x < width / 3f -> LEFT
            x <= width / 3f * 2 -> MIDDLE
            else -> RIGHT
        }
    }
}

/**
 * fork (the user, 23 Dec): what the sides of the page do now, in words, for the arrows a computer's reader shows
 * ([back], [on]; null: nothing to go to there), and where in the book this is ([place], "5 / 37").
 */
data class PageTurnSteps(val back: String?, val on: String?, val place: String?)

/** Where the mouse is over the page, and whether it moved just now. */
@Stable
internal class PageMouse(private val scope: CoroutineScope) {
    var part by mutableStateOf<PagePart?>(null)
        private set
    var isActive by mutableStateOf(false)
        private set

    private var position: Offset? = null
    private var resting: Job? = null

    fun onEvent(event: PointerEvent, width: Int) {
        val change = event.changes.firstOrNull() ?: return
        when {
            change.type != PointerType.Mouse || event.type == PointerEventType.Exit -> leave()
            event.type == PointerEventType.Press || event.type == PointerEventType.Release -> stayActive()
            // the same place again: the page under the mouse changed, not the mouse
            change.position == position -> {}
            // the page is dragged
            change.pressed -> leave()
            else -> {
                position = change.position
                part = PagePart.at(change.position.x, width)
                stayActive()
            }
        }
    }

    private fun stayActive() {
        if (part == null) return
        isActive = true
        resting?.cancel()
        resting = scope.launch {
            delay(SIGNS_STAY_MILLIS)
            isActive = false
        }
    }

    private fun leave() {
        resting?.cancel()
        position = null
        part = null
        isActive = false
    }
}

/** Whether a click on this [part] of the page goes somewhere: the mouse is a hand there. */
internal fun turnsPage(steps: PageTurnSteps?, part: PagePart?, readingDirection: LayoutDirection): Boolean {
    if (steps == null) return false
    val isLeftToRight = readingDirection == LayoutDirection.Ltr
    return when (part) {
        PagePart.LEFT -> if (isLeftToRight) steps.back != null else steps.on != null
        PagePart.RIGHT -> if (isLeftToRight) steps.on != null else steps.back != null
        PagePart.MIDDLE, null -> false
    }
}

/** Tells [mouse] what the mouse does here, and takes nothing away from what is under it. */
internal fun Modifier.watchedBy(mouse: PageMouse): Modifier = pointerInput(mouse) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            mouse.onEvent(event, size.width)
        }
    }
}

/**
 * fork (the user, 23 Dec): on a computer nothing said that a click on the side of the page turns it. While the mouse
 * moves, an arrow at each side says so; the one on the mouse's side is lit and says what it does and which key does
 * the same. They can't be clicked themselves: the click goes to the page below.
 */
@Composable
internal fun PageTurnSigns(steps: PageTurnSteps, mouse: PageMouse, readingDirection: LayoutDirection) {
    val keys = LocalReaderKeys.current
    val (left, right) = when (readingDirection) {
        LayoutDirection.Ltr -> steps.back to steps.on
        LayoutDirection.Rtl -> steps.on to steps.back
    }
    // left is left, whatever way the app's language is read
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        AnimatedVisibility(mouse.isActive, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp)) {
                if (left != null) Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.align(Alignment.CenterStart),
                ) {
                    val isLit = mouse.part == PagePart.LEFT
                    SideArrow(Icons.Rounded.ChevronLeft, isLit)
                    if (isLit) SideWords(left, keys.left)
                }
                if (right != null) Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.align(Alignment.CenterEnd),
                ) {
                    val isLit = mouse.part == PagePart.RIGHT
                    if (isLit) SideWords(right, keys.right)
                    SideArrow(Icons.Rounded.ChevronRight, isLit)
                }
                if (steps.place != null) Text(
                    steps.place,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .background(signBackground, CircleShape)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }
    }
}

@Composable
private fun SideArrow(icon: ImageVector, isLit: Boolean) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(64.dp)
            .background(if (isLit) accent else signBackground, CircleShape)
            .border(2.dp, if (isLit) accent else Color.White.copy(alpha = .6f), CircleShape),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (isLit) MaterialTheme.colorScheme.onPrimary else Color.White,
            modifier = Modifier.size(36.dp),
        )
    }
}

@Composable
private fun SideWords(words: String, key: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .background(signBackground, cornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text(words, color = Color.White, style = MaterialTheme.typography.bodyMedium)
        KeyCap(key)
    }
}

/** A key, drawn as one. */
@Composable
internal fun KeyCap(label: String, color: Color = Color.White) {
    Text(
        keyName(label),
        color = color,
        fontWeight = FontWeight.SemiBold,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier
            .border(1.dp, Color(0xFF8B9A90), cornerShape(5.dp))
            .defaultMinSize(minWidth = 22.dp)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

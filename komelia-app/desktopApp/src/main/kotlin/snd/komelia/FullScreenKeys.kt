// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyDown
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyUp
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * fork (the user, 24 Dec): F11 and Alt+Enter make a window full screen and back, wherever in it the focus is. In Gamer
 * Mode F does so too in the comic reader (`ReaderKeys`). A web page has the keyboard for itself: the EPUB readers know
 * these keys themselves.
 */
internal class FullScreenKeys(private val time: TimeSource = TimeSource.Monotonic, private val toggle: () -> Unit) {
    private var held: Key? = null
    private var lastSeen = time.markNow()

    /** Whether the key was meant for this. Then nothing else gets it, nor when it is let go. */
    fun on(event: KeyEvent): Boolean {
        // held down it comes again and again. After a pause it is a new one: letting go went to another window
        if (lastSeen.elapsedNow() > LONGEST_PAUSE) held = null
        lastSeen = time.markNow()
        val isMeant = event.key == Key.F11 || event.isAltPressed && !event.isCtrlPressed && event.key in enter
        return when {
            event.key == held && event.type == KeyUp -> {
                held = null
                true
            }

            // also when Alt was let go first
            event.key == held -> true
            event.type == KeyDown && isMeant -> {
                held = event.key
                toggle()
                true
            }

            else -> false
        }
    }

    private companion object {
        val enter = setOf(Key.Enter, Key.NumPadEnter)

        /** Windows and Linux wait at most a second before a key that is held down comes again. */
        val LONGEST_PAUSE = 1500.milliseconds
    }
}

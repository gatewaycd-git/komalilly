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
 * fork (the user, 24 Dec): F11 and Alt+Enter make a window full screen and back, wherever in it the focus is, and
 * Escape leaves it. In Gamer Mode F does so too in the comic reader (`ReaderKeys`). A web page has the keyboard for
 * itself: the EPUB readers know these keys themselves. All keys not meant for this go to [others], for the whole
 * window.
 */
internal class FullScreenKeys(
    private val isFullScreen: () -> Boolean,
    private val toggle: () -> Unit,
    private val others: (KeyEvent) -> Unit,
    private val time: TimeSource = TimeSource.Monotonic,
) {
    private var held: Key? = null
    private var isEscapeDown = false
    private var lastSeen = time.markNow()

    /** Before anything in the window gets the key. True: it was meant for this, and nothing else gets it. */
    fun before(event: KeyEvent): Boolean {
        val isTheirs = isToSwitch(event)
        if (event.key == Key.Escape) return isTheirs || isEscapeHeld(event)
        if (!isTheirs) others(event)
        return isTheirs
    }

    /** One press does one thing, however long it is held: a menu, full screen and the book would all be gone. */
    private fun isEscapeHeld(event: KeyEvent): Boolean {
        val wasDown = isEscapeDown
        isEscapeDown = event.type == KeyDown
        return wasDown && isEscapeDown
    }

    /**
     * After it, when nothing in the window used the key. Escape first closes what is open (a menu, a dialog, the
     * reader's controls), then leaves full screen, and only then leaves the reader or the settings.
     */
    fun after(event: KeyEvent): Boolean = when {
        event.key != Key.Escape -> false
        event.type == KeyDown && isFullScreen() -> {
            held = Key.Escape
            toggle()
            true
        }

        else -> {
            others(event)
            false
        }
    }

    private fun isToSwitch(event: KeyEvent): Boolean {
        // held down it comes again and again. After a pause it is a new one: letting go went to another window
        if (lastSeen.elapsedNow() > LONGEST_PAUSE) {
            held = null
            isEscapeDown = false
        }
        lastSeen = time.markNow()
        val isMeant = event.key == Key.F11 || event.isAltPressed && !event.isCtrlPressed && event.key in enter
        return when {
            event.key == held && event.type == KeyUp -> {
                held = null
                isEscapeDown = false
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

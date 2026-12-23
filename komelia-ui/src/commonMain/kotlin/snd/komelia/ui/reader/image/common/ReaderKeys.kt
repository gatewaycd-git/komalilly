// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key

/**
 * fork (the user, 23 Dec): the comic reader's keys, and what they are called on screen. With "Gamer Mode"
 * (Experimental, desktop only) A and D do what the left and right arrows do and the spacebar what M does; those still
 * work. D was "Cycle page layout", which P does then.
 */
data class ReaderKeys(val gamerMode: Boolean = false) {
    val left = if (gamerMode) "A" else "←"
    val right = if (gamerMode) "D" else "→"
    val controls = if (gamerMode) "Space" else "M"
    val pageLayout = if (gamerMode) "P" else "D"

    /** The key [event] stands for: the reader only knows the usual ones. */
    fun keyOf(event: KeyEvent): Key {
        val withAnother = event.isAltPressed || event.isCtrlPressed || event.isMetaPressed
        return if (!gamerMode || withAnother) event.key else usualKeys[event.key] ?: event.key
    }

    private companion object {
        val usualKeys = mapOf(
            Key.A to Key.DirectionLeft,
            Key.D to Key.DirectionRight,
            Key.Spacebar to Key.M,
            Key.P to Key.D,
        )
    }
}

val LocalReaderKeys = compositionLocalOf { ReaderKeys() }

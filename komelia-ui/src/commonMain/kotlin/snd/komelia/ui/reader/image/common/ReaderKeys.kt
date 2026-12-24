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
 * work. D was "Cycle page layout", which P does then. F makes the window full screen and back (24 Dec), beside F11 and
 * Alt+Enter, which every window knows.
 */
data class ReaderKeys(val gamerMode: Boolean = false) {
    val left = if (gamerMode) "A" else "←"
    val right = if (gamerMode) "D" else "→"
    val controls = if (gamerMode) "Space" else "M"
    val pageLayout = if (gamerMode) "P" else "D"

    /** The ways to full screen that are shown: any of them, each one or more keys together. */
    val fullScreen = if (gamerMode) listOf(listOf("F")) else listOf(listOf("F11"), listOf("Alt", "Enter"))

    /** The key [event] stands for: the reader only knows the usual ones. */
    fun keyOf(event: KeyEvent): Key =
        if (!gamerMode || event.isWithAnother) event.key else usualKeys[event.key] ?: event.key

    fun isFullScreen(event: KeyEvent): Boolean = gamerMode && event.key == Key.F && !event.isWithAnother

    private val KeyEvent.isWithAnother get() = isAltPressed || isCtrlPressed || isMetaPressed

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

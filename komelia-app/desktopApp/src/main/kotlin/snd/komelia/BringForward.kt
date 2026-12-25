// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import java.awt.Window

/**
 * fork (24 Dec): the window comes to the front, with the keyboard where it was in it last. Asked for by the window
 * itself it went to the window's frame, where nothing listens: Escape, F11 and the arrow keys did nothing until the
 * window was clicked.
 */
internal fun Window.bringForward() {
    toFront()
    val content = mostRecentFocusOwner?.takeIf { it !== this } ?: focusTraversalPolicy?.getDefaultComponent(this)
    content?.requestFocus()
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import java.awt.AWTEvent
import java.awt.EventQueue
import java.awt.Toolkit
import java.awt.event.AWTEventListener
import java.awt.event.InputEvent
import java.awt.event.MouseEvent

/**
 * fork: the mouse's Back and Forward buttons on Linux. Java counts the wheel's directions as buttons there, so Back is
 * its button 6 and Forward 7 (tried on X11), where Compose knows 4 and 5. It takes a press of another button for one
 * with nothing held down, and hands on the first at most. So each such press is sent once more, as 4 or 5.
 */
internal object LinuxSideButtons : AWTEventListener {
    /** The app goes on without these two buttons should it fail. */
    fun installOnLinux(onFailure: (Throwable) -> Unit) {
        if (DesktopPlatform.Current == DesktopPlatform.Linux) runCatching { install() }.onFailure(onFailure)
    }

    fun install() = Toolkit.getDefaultToolkit().addAWTEventListener(this, AWTEvent.MOUSE_EVENT_MASK)

    override fun eventDispatched(event: AWTEvent) {
        val again = (event as? MouseEvent)?.let(::again) ?: return
        // after this one is through; what was under the pointer may be gone by then
        EventQueue.invokeLater { if (again.component.isShowing) again.component.dispatchEvent(again) }
    }

    /** The button as Compose knows it; null for all but Linux's Back and Forward. */
    fun known(button: Int): Int? = when (button) {
        LINUX_BACK -> BACK
        LINUX_FORWARD -> FORWARD
        else -> null
    }

    private fun again(event: MouseEvent): MouseEvent? {
        val button = known(event.button) ?: return null
        val held = when (event.id) {
            MouseEvent.MOUSE_PRESSED -> InputEvent.getMaskForButton(button)
            MouseEvent.MOUSE_RELEASED -> 0
            else -> return null
        }
        return MouseEvent(
            event.component, event.id, event.`when`, held, event.x, event.y, event.clickCount, false, button,
        )
    }

    private const val BACK = 4
    private const val FORWARD = 5
    private const val LINUX_BACK = 6
    private const val LINUX_FORWARD = 7
}

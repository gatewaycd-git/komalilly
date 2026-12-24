// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.platform.win32.WinDef.LPARAM
import com.sun.jna.platform.win32.WinDef.RECT
import com.sun.jna.platform.win32.WinDef.WPARAM
import com.sun.jna.platform.win32.WinUser
import io.github.oshai.kotlinlogging.KotlinLogging

private val logger = KotlinLogging.logger("snd.komelia.WindowsFullScreen")

/**
 * fork (24 Dec): a window over its whole screen on Windows, as browsers do it: its frame is taken off and it is made
 * as big as the screen it is on; then both are put back. Java's own way (one window owns the screen) doesn't go
 * together with how the pages are drawn: the window flickered and didn't fill the screen.
 */
internal class WindowsFullScreen(private val window: HWND) {
    private class Before(val style: Int, val edges: Int, val place: RECT, val wasMaximized: Boolean)

    private var before: Before? = null
    private val user32 = User32.INSTANCE

    /** Whether the window fills its screen now. If Windows refuses, all is as it was. */
    @Synchronized
    fun enter(): Boolean {
        if (before != null) return true
        val wasMaximized = isMaximized()
        // a maximized window would be moved back by Windows: it is made one again afterwards
        if (wasMaximized) command(SC_RESTORE)

        val place = RECT()
        val screen = WinUser.MONITORINFO()
        val monitor = user32.MonitorFromWindow(window, WinUser.MONITOR_DEFAULTTONEAREST)
        if (!user32.GetWindowRect(window, place) || !user32.GetMonitorInfo(monitor, screen).booleanValue()) {
            logger.warn { "The window can't fill the screen: Windows didn't tell where it is" }
            if (wasMaximized) command(WinUser.SC_MAXIMIZE)
            return false
        }
        val style = user32.GetWindowLong(window, WinUser.GWL_STYLE)
        val edges = user32.GetWindowLong(window, WinUser.GWL_EXSTYLE)
        before = Before(style, edges, place, wasMaximized)

        user32.SetWindowLong(window, WinUser.GWL_STYLE, style and FRAME.inv())
        user32.SetWindowLong(window, WinUser.GWL_EXSTYLE, edges and EDGES.inv())
        if (moveTo(screen.rcMonitor)) return true
        logger.warn { "The window can't fill the screen: Windows refused to move it" }
        leave()
        return false
    }

    @Synchronized
    fun leave() {
        val was = before ?: return
        before = null
        user32.SetWindowLong(window, WinUser.GWL_STYLE, was.style)
        user32.SetWindowLong(window, WinUser.GWL_EXSTYLE, was.edges)
        if (!moveTo(was.place)) logger.warn { "Windows didn't put the window back where it was" }
        if (was.wasMaximized) command(WinUser.SC_MAXIMIZE)
    }

    private fun isMaximized(): Boolean {
        val shown = WinUser.WINDOWPLACEMENT()
        return user32.GetWindowPlacement(window, shown).booleanValue() && shown.showCmd == WinUser.SW_SHOWMAXIMIZED
    }

    private fun command(which: Int) {
        user32.SendMessage(window, WinUser.WM_SYSCOMMAND, WPARAM(which.toLong()), LPARAM(0))
    }

    private fun moveTo(place: RECT): Boolean = user32.SetWindowPos(
        window, null, place.left, place.top, place.right - place.left, place.bottom - place.top,
        WinUser.SWP_NOZORDER or WinUser.SWP_NOACTIVATE or WinUser.SWP_FRAMECHANGED,
    )

    private companion object {
        const val FRAME = WinUser.WS_CAPTION or WinUser.WS_THICKFRAME

        /** WS_EX_DLGMODALFRAME, WS_EX_WINDOWEDGE, WS_EX_CLIENTEDGE and WS_EX_STATICEDGE. */
        const val EDGES = 0x00000001 or 0x00000100 or 0x00000200 or 0x00020000

        /** Not named in JNA. */
        const val SC_RESTORE = 0xF120
    }
}

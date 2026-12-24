// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPlacement.Floating
import androidx.compose.ui.window.WindowPlacement.Fullscreen
import androidx.compose.ui.window.WindowPlacement.Maximized
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.WinDef
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import snd.komelia.DesktopPlatform.Windows

class AwtWindowState(composeWindow: Flow<ComposeWindow>) : AppWindowState, WindowState {
    private val coroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    override var placement by mutableStateOf(Floating)
    override var isMinimized by mutableStateOf(false)
    override var position: WindowPosition by mutableStateOf(WindowPosition.PlatformDefault)
    override var size by mutableStateOf(DpSize(1280.dp, 720.dp))

    /** fork (24 Dec): on Windows the window fills the screen without [placement] knowing (see [WindowsFullScreen]). */
    private var fillsScreen by mutableStateOf(false)
    val isFullscreenNow: Boolean get() = fillsScreen || placement == Fullscreen
    override val isFullscreen get() = snapshotFlow { isFullscreenNow }

    @Volatile
    private var onWindows: WindowsFullScreen? = null

    /** Elsewhere: how the window was, as what it is in full screen is noted over it; and its way back. */
    private class Before(val placement: WindowPlacement, val position: WindowPosition, val size: DpSize)

    @Volatile
    private var before: Before? = null

    @Volatile
    private var awtWindow: ComposeWindow? = null
    private var wayBack: Job? = null

    init {
        // each window anew: the main one can be closed and opened again while a book's window stays
        composeWindow.onEach { window ->
            awtWindow = window
            if (DesktopPlatform.Current != Windows) return@onEach
            fillsScreen = false
            onWindows = WindowsFullScreen(WinDef.HWND(Pointer(window.windowHandle)))
        }.launchIn(coroutineScope)
    }

    override fun setFullscreen(enabled: Boolean) {
        if (enabled == isFullscreenNow) return
        val windows = onWindows
        when {
            windows != null && enabled -> fillsScreen = windows.enter()
            windows != null -> {
                windows.leave()
                fillsScreen = false
            }

            enabled -> {
                // still on its way back it isn't as it was
                if (wayBack?.isActive != true) before = Before(placement, position, size)
                wayBack?.cancel()
                placement = Fullscreen
            }

            else -> {
                placement = Floating
                wayBack = coroutineScope.launch { before?.let { putBack(it) } }
            }
        }
    }

    /** Only once it has left full screen: a window that hasn't yet can't be maximized, and tells its place there. */
    private suspend fun putBack(was: Before) {
        withTimeoutOrNull(2.seconds) { while (awtWindow?.placement == Fullscreen) delay(20.milliseconds) }
        delay(200.milliseconds)
        if (was.placement == Maximized) {
            placement = Maximized
        } else if (was.position.isSpecified) {
            position = was.position
            size = was.size
        }
    }

    fun toggleFullscreen() = setFullscreen(!isFullscreenNow)
}

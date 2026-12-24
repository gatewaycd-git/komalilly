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
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.WinDef
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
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

    @Volatile
    private var placementBefore = Floating

    init {
        // each window anew: the main one can be closed and opened again while a book's window stays
        composeWindow.onEach { window ->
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
                placementBefore = placement
                placement = Fullscreen
            }

            // a maximized window is one again afterwards
            else -> placement = placementBefore
        }
    }

    fun toggleFullscreen() = setFullscreen(!isFullscreenNow)
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyUp
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.res.useResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement.Fullscreen
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import snd.komelia.offline.opened.DesktopIncomingFiles
import snd.komelia.offline.opened.FileToOpen
import snd.komelia.ui.DependencyContainer
import snd.komelia.ui.LocalAwtWindowState
import snd.komelia.ui.LocalWindow
import snd.komelia.ui.MainView
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.WindowSizeClass
import java.awt.Dimension
import java.io.File

/**
 * fork (20 Dec): a book opened from the file manager, in a window of its own: only that book, as on Android, and the
 * app's main window (if it is open) stays as it was. The window has its own size, full screen and keys.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ApplicationScope.BookWindowContent(path: String, dependencies: DependencyContainer?, onClose: () -> Unit) {
    val composeWindow = remember { MutableStateFlow<ComposeWindow?>(null) }
    val state = remember { AwtWindowState(composeWindow.filterNotNull()).apply { size = DpSize(1100.dp, 850.dp) } }
    val keys = remember { MutableSharedFlow<KeyEvent>(extraBufferCapacity = Int.MAX_VALUE) }
    val file = remember(path) {
        object : FileToOpen {
            override suspend fun read() = DesktopIncomingFiles.read(path)
            override fun close() = onClose()
        }
    }
    // the readers make this window full screen, not the main one
    val ownDependencies = remember(dependencies) { dependencies?.copy(windowState = state) }

    Window(
        title = "${File(path).name} - Komalilly",
        onCloseRequest = onClose,
        state = state,
        icon = BitmapPainter(useResource("ic_launcher.png", ::loadImageBitmap)),
        onPreviewKeyEvent = {
            keys.tryEmit(it)
            false
        },
    ) {
        LaunchedEffect(Unit) {
            window.minimumSize = Dimension(MINIMUM_SIDE, MINIMUM_SIDE)
            composeWindow.value = window
            // a book handed over by a later start comes up in front
            window.toFront()
            window.requestFocus()
            keys.collect {
                if (it.key == Key.F11 && it.type == KeyUp) state.setFullscreen(state.placement != Fullscreen)
            }
        }
        val sides = (window.insets.left + window.insets.right).dp
        val topAndBottom = (window.insets.top + window.insets.bottom).dp
        val widthClass = WindowSizeClass.fromDp(state.size.width - sides)
        val heightClass = WindowSizeClass.fromHeightDp(state.size.height - topAndBottom)

        CompositionLocalProvider(LocalWindow provides window, LocalAwtWindowState provides state) {
            MainView(
                dependencies = ownDependencies,
                windowWidth = widthClass,
                windowHeight = heightClass,
                platformType = PlatformType.DESKTOP,
                keyEvents = keys,
                fileToOpen = file,
            )
        }
    }
}

private const val MINIMUM_SIDE = 540

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import java.awt.EventQueue
import java.awt.Rectangle
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull

/**
 * A real window, on the screen: only with KOMALILLY_WINDOW_TESTS=1, as it covers the screen for some seconds.
 * KOMALILLY_WINDOW_TESTS=1 ./gradlew :komelia-app:desktopApp:test --tests "*FullScreenWindowTest*"
 */
class FullScreenWindowTest {
    private val opened = MutableStateFlow<ComposeWindow?>(null)
    private val state = AwtWindowState(opened.filterNotNull()).apply { size = DpSize(900.dp, 600.dp) }

    @Volatile
    private var drawn = IntSize.Zero

    @Volatile
    private var isOver = MutableStateFlow(false)

    @Test
    fun `it covers the whole screen and comes back as it was, also a maximized one`() {
        if (System.getenv("KOMALILLY_WINDOW_TESTS") != "1") return
        val app = thread {
            application(exitProcessOnExit = false) {
                Window(onCloseRequest = {}, state = state, title = "Full screen test") {
                    LaunchedEffect(Unit) {
                        opened.value = window
                        isOver.collect { if (it) exitApplication() }
                    }
                    Box(Modifier.fillMaxSize().background(Color(0xFF1E3C82)).onSizeChanged { drawn = it })
                }
            }
        }
        try {
            waitFor("the window") { opened.value?.isShowing == true && drawn != IntSize.Zero }
            Thread.sleep(700)
            val window = opened.value!!
            val screen = window.graphicsConfiguration.bounds
            val before = onEventThread { window.bounds }
            assertFalse(state.isFullscreenNow)

            repeat(2) {
                state.toggleFullscreen()
                assertCovers(window, screen)
                state.toggleFullscreen()
                assertIsBack(window, before)
            }

            state.placement = WindowPlacement.Maximized
            waitFor("maximized") { onEventThread { window.placement } == WindowPlacement.Maximized }
            Thread.sleep(700)
            val maximized = onEventThread { window.bounds }
            state.toggleFullscreen()
            assertCovers(window, screen)
            state.toggleFullscreen()
            assertIsBack(window, maximized)
            assertEquals(WindowPlacement.Maximized, onEventThread { window.placement })
            assertEquals(WindowPlacement.Maximized, state.placement)
        } finally {
            isOver.value = true
            app.join(5000)
        }
    }

    private fun assertCovers(window: ComposeWindow, screen: Rectangle) {
        val scale = window.graphicsConfiguration.defaultTransform.scaleX
        waitFor("full screen", { "${window.bounds}, drawn $drawn, of $screen at $scale" }) {
            onEventThread { window.bounds } == screen &&
                abs(drawn.width - screen.width * scale) < 2 && abs(drawn.height - screen.height * scale) < 2
        }
        assertTrue(state.isFullscreenNow)
        // and it stays so
        Thread.sleep(700)
        assertEquals(screen, onEventThread { window.bounds })
    }

    private fun assertIsBack(window: ComposeWindow, before: Rectangle) {
        waitFor("as before", { "${window.bounds}, was $before" }) { onEventThread { window.bounds } == before }
        assertFalse(state.isFullscreenNow)
        Thread.sleep(700)
        assertEquals(before, onEventThread { window.bounds })
        val scale = window.graphicsConfiguration.defaultTransform.scaleY
        assertTrue(drawn.height < before.height * scale, "with its frame")
    }

    private fun waitFor(what: String, now: () -> String = { "" }, isSo: () -> Boolean) {
        val until = System.nanoTime() + 8_000_000_000
        while (!isSo()) {
            check(System.nanoTime() < until) { "Not $what: ${now()}" }
            Thread.sleep(50)
        }
    }

    private fun <T> onEventThread(block: () -> T): T {
        var result: Result<T>? = null
        EventQueue.invokeAndWait { result = runCatching(block) }
        return result!!.getOrThrow()
    }
}

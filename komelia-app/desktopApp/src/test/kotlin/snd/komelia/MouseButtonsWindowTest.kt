// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowExceptionHandlerFactory
import androidx.compose.ui.window.application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import kotlinx.coroutines.flow.MutableStateFlow
import snd.komelia.ui.platform.mouseNavigation
import java.awt.Component
import java.awt.EventQueue
import java.awt.event.InputEvent
import java.awt.event.MouseEvent
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A real window, on the screen: only with KOMALILLY_WINDOW_TESTS=1 (see [FullScreenWindowTest]). The mouse's fourth and
 * fifth buttons as Java hands them on (on Linux as the sixth and seventh), and a popup that vanishes in the middle of a
 * frame with the window going on.
 */
@OptIn(ExperimentalComposeUiApi::class)
class MouseButtonsWindowTest {
    private val opened = MutableStateFlow<ComposeWindow?>(null)
    private val isOver = MutableStateFlow(false)
    private val said = CopyOnWriteArrayList<String>()
    private val faults = CopyOnWriteArrayList<Throwable>()
    private val popupShown = mutableStateOf(true)
    private val sizeSeen = MutableStateFlow(0)
    private val popups = VanishedPopups()

    @Test
    fun `the window hears Back and Forward, and goes on after a popup that vanished`() {
        if (System.getenv("KOMALILLY_WINDOW_TESTS") != "1") return
        val app = thread {
            application(exitProcessOnExit = false) {
                CompositionLocalProvider(
                    LocalWindowExceptionHandlerFactory provides WindowExceptionHandlerFactory { window ->
                        WindowExceptionHandler {
                            faults += it
                            check(popups.isOnlyALostFrame(it))
                            EventQueue.invokeLater { (window as ComposeWindow).renderImmediately() }
                        }
                    },
                ) {
                    Window(onCloseRequest = {}, title = "Mouse buttons test") {
                        LaunchedEffect(Unit) {
                            opened.value = window
                            isOver.collect { if (it) exitApplication() }
                        }
                        Box(Modifier.fillMaxSize().mouseNavigation({ said += "back" }, { said += "forward" })) {
                            SubcomposeLayout { constraints ->
                                val shown = popupShown.value
                                val loose = constraints.copy(minWidth = 0, minHeight = 0)
                                val item = if (!shown) emptyList() else subcompose("item") {
                                    Box(Modifier.size(50.dp)) { Popup { Box(Modifier.size(20.dp)) } }
                                }.map { it.measure(loose) }
                                sizeSeen.value = if (shown) 1 else 2
                                layout(100, 100) { item.forEach { it.place(0, 0) } }
                            }
                        }
                    }
                }
            }
        }
        try {
            waitFor("the window") { opened.value?.isShowing == true && sizeSeen.value == 1 }
            Thread.sleep(500)
            press(4)
            press(5)
            waitFor("the buttons") { said.size == 2 }
            assertEquals(listOf("back", "forward"), said.toList())
            LinuxSideButtons.install()
            repeat(2) { press(6); press(7) }
            waitFor("the buttons as Linux numbers them") { said.size == 6 }
            assertEquals(listOf("back", "forward", "back", "forward"), said.drop(2))
            said.clear()
            EventQueue.invokeAndWait { popupShown.value = false }
            waitFor("the frame after") { sizeSeen.value == 2 && faults.isNotEmpty() }
            Thread.sleep(300)
            press(4)
            waitFor("the window going on") { said.size == 1 }
            assertTrue(faults.size == 1, "one frame lost, not ${faults.size}")
        } finally {
            isOver.value = true
            app.join(5000)
        }
    }

    private fun press(button: Int) = EventQueue.invokeAndWait {
        val window = checkNotNull(opened.value)
        val at = window.contentPane.getComponentAt(200, 200) ?: window.contentPane
        val target = java.awt.Container::class.java.cast(at).findComponentAt(200, 200) ?: at
        for (id in listOf(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED)) {
            val held = if (id == MouseEvent.MOUSE_PRESSED) InputEvent.getMaskForButton(button) else 0
            target.dispatchEvent(ButtonEvent(target, id, held, button))
        }
    }

    /** Java makes no event for a button this computer's mouse doesn't have. */
    private class ButtonEvent(at: Component, id: Int, held: Int, private val pressed: Int) :
        MouseEvent(at, id, System.currentTimeMillis(), held, 200, 200, 1, false, NOBUTTON) {
        override fun getButton() = pressed
    }

    private fun waitFor(what: String, isSo: () -> Boolean) {
        val end = System.currentTimeMillis() + 8000
        while (!isSo()) {
            check(System.currentTimeMillis() < end) { "$what didn't come; said $said, faults $faults" }
            Thread.sleep(20)
        }
    }
}

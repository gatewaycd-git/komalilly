// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import kotlinx.coroutines.flow.MutableStateFlow
import java.awt.Component
import java.awt.EventQueue
import java.awt.KeyboardFocusManager
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame

/**
 * A real window, on the screen: only with KOMALILLY_WINDOW_TESTS=1.
 * KOMALILLY_WINDOW_TESTS=1 ./gradlew :komelia-app:desktopApp:test --tests "*BringForwardTest*"
 */
class BringForwardTest {
    private val opened = MutableStateFlow<ComposeWindow?>(null)
    private val isOver = MutableStateFlow(false)

    /** Found 24 Dec: the frame had it now and then as a book was opened, and always once it was brought forward. */
    @Test
    fun `the keyboard goes to what is in the window, not to its frame`() {
        if (System.getenv("KOMALILLY_WINDOW_TESTS") != "1") return
        val app = thread {
            application(exitProcessOnExit = false) {
                Window(onCloseRequest = {}, title = "Keyboard test") {
                    LaunchedEffect(Unit) {
                        window.bringForward()
                        opened.value = window
                        isOver.collect { if (it) exitApplication() }
                    }
                    Box(Modifier.fillMaxSize())
                }
            }
        }
        try {
            waitFor { opened.value?.isShowing == true && focusOwner() != null }
            val window = opened.value!!
            repeat(5) {
                Thread.sleep(300)
                val owner = assertNotNull(focusOwner(), "nothing has the keyboard")
                assertNotSame<Component>(window, owner, "brought forward $it times")
                EventQueue.invokeAndWait { window.bringForward() }
            }
        } finally {
            isOver.value = true
            app.join(5000)
        }
    }

    private fun focusOwner(): Component? {
        var owner: Component? = null
        EventQueue.invokeAndWait { owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner }
        return owner
    }

    private fun waitFor(isSo: () -> Boolean) {
        val until = System.nanoTime() + 8_000_000_000
        while (!isSo()) {
            check(System.nanoTime() < until) { "The window didn't come, or not with the keyboard" }
            Thread.sleep(50)
        }
    }
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyDown
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyUp
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/** F11, Alt+Enter and Escape, in every window of the desktop app. */
@OptIn(InternalComposeUiApi::class)
class FullScreenKeysTest {
    private val time = TestTimeSource()
    private var toggled = 0
    private var isFullScreen = false
    private val others = mutableListOf<KeyEvent>()
    private val keys = FullScreenKeys(
        isFullScreen = { isFullScreen },
        toggle = {
            toggled++
            isFullScreen = !isFullScreen
        },
        others = { others += it },
        time = time,
    )

    private fun event(key: Key, type: KeyEventType, alt: Boolean = false, ctrl: Boolean = false) =
        KeyEvent(key = key, type = type, isAltPressed = alt, isCtrlPressed = ctrl)

    private fun press(key: Key, alt: Boolean = false, ctrl: Boolean = false): Boolean {
        val isTheirs = keys.before(event(key, KeyDown, alt, ctrl))
        time += 80.milliseconds
        assertEquals(isTheirs, keys.before(event(key, KeyUp, alt, ctrl)), "let go like pressed")
        time += 80.milliseconds
        return isTheirs
    }

    @Test
    fun `F11 and Alt+Enter, on both Enter keys, are for full screen`() {
        assertTrue(press(Key.F11))
        assertTrue(press(Key.Enter, alt = true))
        assertTrue(press(Key.NumPadEnter, alt = true))
        assertEquals(3, toggled)
    }

    @Test
    fun `other keys go on to the app`() {
        assertFalse(press(Key.Enter))
        assertFalse(press(Key.F, alt = true))
        assertFalse(press(Key.F12))
        assertFalse(press(Key.Enter, alt = true, ctrl = true), "AltGr is Ctrl and Alt")
        assertEquals(0, toggled)
    }

    /** As the window does it: whether anything but the window itself got the key; [isUsed] by something in it. */
    private fun send(event: KeyEvent, isUsed: Boolean = false) {
        if (!keys.before(event) && !isUsed) keys.after(event)
        time += 80.milliseconds
    }

    private fun escape(isUsed: Boolean = false) {
        send(event(Key.Escape, KeyDown), isUsed)
        send(event(Key.Escape, KeyUp), isUsed)
    }

    @Test
    fun `Escape leaves full screen, unless something open is closed by it`() {
        press(Key.F11)
        escape(isUsed = true)
        assertTrue(isFullScreen, "a menu was closed")
        escape()
        assertFalse(isFullScreen)
        assertTrue(others.isEmpty(), "the settings stay open")
        escape()
        assertFalse(isFullScreen, "it never goes in")
        assertEquals(listOf(KeyDown, KeyUp), others.map { it.type }, "now it is for the page")
    }

    @Test
    fun `held down Escape leaves full screen and does no more`() {
        press(Key.F11)
        repeat(5) { send(event(Key.Escape, KeyDown)) }
        send(event(Key.Escape, KeyUp))
        assertFalse(isFullScreen)
        assertEquals(2, toggled)
        assertTrue(others.isEmpty())
    }

    @Test
    fun `held down Escape closes what is open and does no more`() {
        press(Key.F11)
        send(event(Key.Escape, KeyDown), isUsed = true)
        repeat(5) { send(event(Key.Escape, KeyDown)) }
        send(event(Key.Escape, KeyUp))
        assertTrue(isFullScreen)
        assertTrue(others.none { it.type == KeyDown }, "the book stays open")
        escape()
        assertFalse(isFullScreen, "the next press counts")
        send(event(Key.Escape, KeyDown))
        time += 5.seconds
        send(event(Key.Escape, KeyDown))
        assertEquals(2, others.count { it.type == KeyDown }, "let go in another window")
    }

    @Test
    fun `the other keys are told to the whole window once`() {
        send(event(Key.F12, KeyDown))
        send(event(Key.F12, KeyUp))
        press(Key.F11)
        assertEquals(listOf(Key.F12, Key.F12), others.map { it.key })
    }

    @Test
    fun `held down it counts once`() {
        repeat(20) {
            assertTrue(keys.before(event(Key.F11, KeyDown)))
            time += (if (it == 0) 1000 else 33).milliseconds
        }
        assertTrue(keys.before(event(Key.F11, KeyUp)))
        assertEquals(1, toggled)
    }

    @Test
    fun `with Alt let go first the Enter doesn't click a button`() {
        assertTrue(keys.before(event(Key.Enter, KeyDown, alt = true)))
        assertTrue(keys.before(event(Key.Enter, KeyUp)))
        assertFalse(press(Key.Enter), "the next one is a normal one")
        assertEquals(1, toggled)
    }

    @Test
    fun `let go in another window, the next one counts again`() {
        keys.before(event(Key.F11, KeyDown))
        time += 5.seconds
        assertTrue(press(Key.F11))
        assertEquals(2, toggled)
        keys.before(event(Key.Enter, KeyDown, alt = true))
        time += 5.seconds
        assertFalse(press(Key.Enter), "a normal Enter isn't swallowed")
        assertEquals(3, toggled)
    }
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyDown
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyUp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/** F11 and Alt+Enter, in every window of the desktop app. */
@OptIn(InternalComposeUiApi::class)
class FullScreenKeysTest {
    private val time = TestTimeSource()
    private var toggled = 0
    private val keys = FullScreenKeys(time) { toggled++ }

    private fun event(key: Key, type: KeyEventType, alt: Boolean = false, ctrl: Boolean = false) =
        KeyEvent(key = key, type = type, isAltPressed = alt, isCtrlPressed = ctrl)

    private fun press(key: Key, alt: Boolean = false, ctrl: Boolean = false): Boolean {
        val isTheirs = keys.on(event(key, KeyDown, alt, ctrl))
        time += 80.milliseconds
        assertEquals(isTheirs, keys.on(event(key, KeyUp, alt, ctrl)), "let go like pressed")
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

    @Test
    fun `held down it counts once`() {
        repeat(20) {
            assertTrue(keys.on(event(Key.F11, KeyDown)))
            time += (if (it == 0) 1000 else 33).milliseconds
        }
        assertTrue(keys.on(event(Key.F11, KeyUp)))
        assertEquals(1, toggled)
    }

    @Test
    fun `with Alt let go first the Enter doesn't click a button`() {
        assertTrue(keys.on(event(Key.Enter, KeyDown, alt = true)))
        assertTrue(keys.on(event(Key.Enter, KeyUp)))
        assertFalse(press(Key.Enter), "the next one is a normal one")
        assertEquals(1, toggled)
    }

    @Test
    fun `let go in another window, the next one counts again`() {
        keys.on(event(Key.F11, KeyDown))
        time += 5.seconds
        assertTrue(press(Key.F11))
        assertEquals(2, toggled)
        keys.on(event(Key.Enter, KeyDown, alt = true))
        time += 5.seconds
        assertFalse(press(Key.Enter), "a normal Enter isn't swallowed")
        assertEquals(3, toggled)
    }
}

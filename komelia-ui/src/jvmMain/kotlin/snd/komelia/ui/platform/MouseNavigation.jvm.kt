// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.platform

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput

/** On Linux the desktop app first turns its buttons into these (`LinuxSideButtons`). */
@OptIn(ExperimentalComposeUiApi::class)
actual fun Modifier.mouseNavigation(onBack: () -> Unit, onForward: () -> Unit): Modifier =
    pointerInput(onBack, onForward) {
        awaitPointerEventScope {
            while (true) {
                // before what is under the pointer: a card there must not take it for a click
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Press) continue
                when (event.button) {
                    PointerButton.Back -> onBack()
                    PointerButton.Forward -> onForward()
                    else -> continue
                }
                event.changes.forEach { it.consume() }
            }
        }
    }

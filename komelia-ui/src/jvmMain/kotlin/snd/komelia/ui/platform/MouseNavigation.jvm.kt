// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.platform

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput

@OptIn(ExperimentalComposeUiApi::class)
actual fun Modifier.mouseNavigation(onBack: () -> Unit, onForward: () -> Unit): Modifier =
    pointerInput(onBack, onForward) {
        awaitPointerEventScope {
            while (true) {
                // before what is under the pointer: a card there must not take it for a click
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Press) continue
                when (event.button) {
                    PointerButton.Back, linuxBack -> onBack()
                    PointerButton.Forward, linuxForward -> onForward()
                    else -> continue
                }
                event.changes.forEach { it.consume() }
            }
        }
    }

// on Linux Java also counts the wheel's directions as buttons: Back is its button 6, Forward 7 (tried on X11)
private val linuxBack = PointerButton(5)
private val linuxForward = PointerButton(6)

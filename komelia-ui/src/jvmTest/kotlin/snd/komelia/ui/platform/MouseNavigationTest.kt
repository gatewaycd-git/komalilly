// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.platform

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalComposeUiApi::class)
class MouseNavigationTest {
    @Test
    fun `Back and Forward are told apart, and what is under the pointer isn't clicked`() {
        val said = mutableListOf<String>()
        val scene = ImageComposeScene(100, 100) {
            Box(Modifier.size(100.dp).mouseNavigation({ said += "back" }, { said += "forward" })) {
                Box(Modifier.size(100.dp).clickable { said += "card" })
            }
        }
        try {
            scene.render(0)
            fun click(button: PointerButton, held: PointerButtons) {
                val at = Offset(50f, 50f)
                scene.sendPointerEvent(PointerEventType.Press, at, buttons = held, button = button)
                scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons(), button = button)
                scene.render(16_000_000)
            }
            click(PointerButton.Back, PointerButtons(isBackPressed = true))
            click(PointerButton.Forward, PointerButtons(isForwardPressed = true))
            // as Java numbers them on Linux
            click(PointerButton(5), PointerButtons())
            click(PointerButton(6), PointerButtons())
            click(PointerButton.Primary, PointerButtons(isPrimaryPressed = true))
            assertEquals(listOf("back", "forward", "back", "forward", "card"), said)
        } finally {
            scene.close()
        }
    }
}

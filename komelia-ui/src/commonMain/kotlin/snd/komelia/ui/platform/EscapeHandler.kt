// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import snd.komelia.ui.LocalKeyEvents
import snd.komelia.ui.LocalPlatform

/**
 * fork (the user, 24 Dec): Escape leaves the readers on a computer. The window tells of it only when nothing that is
 * open used it (a menu, a dialog) and it isn't full screen, which it leaves first. Android makes Back of it by itself.
 */
@Composable
fun EscapeHandler(onEscape: () -> Unit) {
    if (LocalPlatform.current != PlatformType.DESKTOP) return
    val keyEvents = LocalKeyEvents.current
    val latest by rememberUpdatedState(onEscape)
    LaunchedEffect(keyEvents) {
        keyEvents.collect { if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) latest() }
    }
}

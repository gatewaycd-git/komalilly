// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

@Composable
expect fun BackPressHandler(onBackPressed: () -> Unit)

/**
 * fork: Back also comes as a key, before [BackPressHandler] (Android before 13). From 13 on the system calls the
 * handler itself, and a key it may send besides must not count again.
 */
expect val backIsAKey: Boolean

/** fork: the system takes this key press back (the finger slid off the button): it's no press at all. */
expect val KeyEvent.isTakenBack: Boolean

/**
 * fork: Back where it is a key, for a screen with something in it that has the focus: Compose takes that key to move
 * the focus out, and the screen couldn't be left. Besides [BackPressHandler], not instead of it.
 */
fun Modifier.backKey(onBack: () -> Unit): Modifier =
    if (!backIsAKey) this
    else onPreviewKeyEvent { event ->
        if (event.key != Key.Back) return@onPreviewKeyEvent false
        if (event.type == KeyEventType.KeyUp && !event.isTakenBack) onBack()
        true
    }


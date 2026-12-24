// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs

import androidx.compose.animation.animateContentSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties

actual val dialogAnimateContentSize: Modifier = Modifier.animateContentSize()

actual val appDialogProperties = DialogProperties(usePlatformDefaultWidth = false)

internal actual val dialogFillsWindow = false

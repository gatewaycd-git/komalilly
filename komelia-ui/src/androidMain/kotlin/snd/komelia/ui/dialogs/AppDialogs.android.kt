// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs

import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties

actual val dialogAnimateContentSize: Modifier = Modifier

actual val appDialogProperties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)

internal actual val dialogFillsWindow = true

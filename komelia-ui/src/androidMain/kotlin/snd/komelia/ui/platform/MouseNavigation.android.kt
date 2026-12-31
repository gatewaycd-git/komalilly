// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.platform

import androidx.compose.ui.Modifier

actual fun Modifier.mouseNavigation(onBack: () -> Unit, onForward: () -> Unit): Modifier = this

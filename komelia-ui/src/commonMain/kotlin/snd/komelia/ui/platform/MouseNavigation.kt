// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.platform

import androidx.compose.ui.Modifier

/** fork: the mouse's Back and Forward buttons, anywhere over this. On Android the system has Back itself. */
expect fun Modifier.mouseNavigation(onBack: () -> Unit, onForward: () -> Unit = {}): Modifier

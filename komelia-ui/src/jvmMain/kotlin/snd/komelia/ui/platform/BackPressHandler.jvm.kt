// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.platform

import androidx.compose.runtime.Composable

@Composable
actual fun BackPressHandler(onBackPressed: () -> Unit) = Unit

actual val backIsAKey: Boolean = false

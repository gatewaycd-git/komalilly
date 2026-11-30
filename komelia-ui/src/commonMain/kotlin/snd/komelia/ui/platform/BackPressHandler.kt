// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.platform

import androidx.compose.runtime.Composable

@Composable
expect fun BackPressHandler(onBackPressed: () -> Unit)

/**
 * fork: Back also comes as a key, before [BackPressHandler] (Android before 13). From 13 on the system calls the handler
 * itself, and a key it may send besides must not count again.
 */
expect val backIsAKey: Boolean


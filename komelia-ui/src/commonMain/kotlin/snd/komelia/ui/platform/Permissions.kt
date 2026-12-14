// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.platform

import androidx.compose.runtime.Composable

@Composable
expect fun hasLanPermission():Boolean

/** fork: opens the page of Android's settings where this app's permissions are. */
@Composable
expect fun rememberOpenAppSettings(): () -> Unit

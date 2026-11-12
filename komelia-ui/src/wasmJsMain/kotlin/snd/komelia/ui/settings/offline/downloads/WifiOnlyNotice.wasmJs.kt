// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline.downloads

import androidx.compose.runtime.Composable

// only Android downloads wait for Wi-Fi
@Composable
actual fun rememberMeteredNetworkCheck(): () -> Boolean = { false }

// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview.compose

import androidx.compose.runtime.Composable
import snd.webview.KomeliaWebview

@Composable
expect fun Webview(
    onCreated: (KomeliaWebview) -> Unit,
    /** fork: the page's own process ended (Android does that when memory is short); nothing is shown any more */
    onGone: () -> Unit = {},
)

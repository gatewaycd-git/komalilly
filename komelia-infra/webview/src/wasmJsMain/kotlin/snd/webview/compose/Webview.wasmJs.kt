// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import snd.webview.KomeliaWebview
import snd.webview.WebviewFailure

@Composable
actual fun Webview(
    onCreated: (KomeliaWebview) -> Unit,
    onGone: () -> Unit,
    onFailed: (WebviewFailure) -> Unit,
) {
    val webview = remember { KomeliaWebview() }
    LaunchedEffect(webview) {
        onCreated(webview)
    }
}
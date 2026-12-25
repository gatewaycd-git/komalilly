// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.epub

import androidx.compose.runtime.Composable
import snd.komelia.ui.platform.BackPressHandler
import snd.webview.KomeliaWebview
import snd.webview.WebviewFailure
import snd.webview.compose.Webview

@Composable
fun EpubContent(
    onWebviewCreated: (KomeliaWebview) -> Unit,
    onBackButtonPress: () -> Unit,
    onWebviewGone: () -> Unit = {},
    onWebviewFailed: (WebviewFailure) -> Unit = {},
) {
    Webview(onWebviewCreated, onWebviewGone, onWebviewFailed)
    BackPressHandler(onBackButtonPress)
}
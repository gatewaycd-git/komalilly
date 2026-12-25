// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview.compose

import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import snd.webview.KomeliaWebview
import snd.webview.WebviewFailure

@Composable
actual fun Webview(
    onCreated: (KomeliaWebview) -> Unit,
    onGone: () -> Unit,
    onFailed: (WebviewFailure) -> Unit,
) {
    var gone by remember { mutableStateOf(false) }
    // not used in "update" itself: that loads the page anew whenever something it uses changes
    val currentOnGone = rememberUpdatedState(onGone)
    if (gone) return
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            // fork: here rather than when the app starts, which made that slower, and crash where WebView is missing
            WebView.setWebContentsDebuggingEnabled(false)
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
        },
        update = {
            val webview = KomeliaWebview(it)
            webview.onGone = {
                gone = true
                currentOnGone.value()
            }
            onCreated(webview)
        },
        onRelease = { if (gone) it.destroy() },
    )
}

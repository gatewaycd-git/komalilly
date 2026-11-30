// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview

import android.webkit.WebView

actual fun embeddedBrowser(): EmbeddedBrowser? {
    val webview = runCatching { WebView.getCurrentWebViewPackage() }.getOrNull() ?: return null
    return EmbeddedBrowser(webview.versionName?.substringBefore('.')?.toIntOrNull())
}

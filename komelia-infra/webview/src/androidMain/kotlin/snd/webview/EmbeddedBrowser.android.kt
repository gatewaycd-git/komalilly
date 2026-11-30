// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview

import android.webkit.WebSettings

actual fun embeddedBrowser(): EmbeddedBrowser? {
    val context = EmbeddedBrowserContext.application ?: return EmbeddedBrowser(version = null)
    // asks WebView itself, which fails when there is none
    val userAgent = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrNull() ?: return null
    return EmbeddedBrowser(chromeVersion(userAgent))
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview

/**
 * The browser web pages are shown with inside the app; [version] is the main number of the Chrome in it, null when that
 * isn't known. Not WebView's own number: makers count theirs differently (Huawei's 15 is a recent Chrome).
 */
data class EmbeddedBrowser(val version: Int?)

/** Null when there is none (Android's WebView can be missing or turned off). */
expect fun embeddedBrowser(): EmbeddedBrowser?

/** From a user agent: "... Chrome/114.0.5735.196 Mobile ..." is 114. */
fun chromeVersion(userAgent: String): Int? = CHROME.find(userAgent)?.groupValues?.get(1)?.toIntOrNull()

private val CHROME = Regex("""Chrome/(\d+)""")

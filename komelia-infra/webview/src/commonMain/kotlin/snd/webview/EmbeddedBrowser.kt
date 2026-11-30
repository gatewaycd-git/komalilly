// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview

/** The browser web pages are shown with inside the app; [version] is its main number, null when that isn't known. */
data class EmbeddedBrowser(val version: Int?)

/** Null when there is none (Android's WebView can be missing or turned off). */
expect fun embeddedBrowser(): EmbeddedBrowser?

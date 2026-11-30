// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview

// comes with the app or the system, new enough for the app
actual fun embeddedBrowser(): EmbeddedBrowser? = EmbeddedBrowser(version = null)

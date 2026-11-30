// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview

import android.annotation.SuppressLint
import android.content.Context

/** Set when the app starts. */
@SuppressLint("StaticFieldLeak") // the application's, which lives as long as the app
object EmbeddedBrowserContext {
    var application: Context? = null
}

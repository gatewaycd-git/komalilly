// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".

package snd.komelia.ui.settings.offline.downloads

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** One-shot request to draw attention to a setting when its page opens (the Wi-Fi only switch, from the notice). */
object SettingsHighlight {
    var wifiOnly by mutableStateOf(false)
}

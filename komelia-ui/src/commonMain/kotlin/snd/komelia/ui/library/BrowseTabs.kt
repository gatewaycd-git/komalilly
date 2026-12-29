// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/** Between the desktop sidebar's Series and Books and the Browse page they are shortcuts to. */
class BrowseTabs {
    /** The one Browse has open, or had when it was last shown. */
    var shown by mutableStateOf(LibraryTab.SERIES)

    /** The one the sidebar wants open; Browse opens it and sets this back to null. */
    var asked by mutableStateOf<LibraryTab?>(null)
}

/** Provided by MainScreen. */
val LocalBrowseTabs = staticCompositionLocalOf { BrowseTabs() }

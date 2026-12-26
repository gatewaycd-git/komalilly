// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import kotlin.concurrent.Volatile

/**
 * fork (1.1): what Android's storage places are called before a folder's path, and what a library or a file without
 * a name is called; the app sets them in its language.
 */
data class PlaceNames(
    val internalStorage: String = "Internal storage",
    val removable: String = "SD card or USB drive",
    val appStorage: String = "App storage",
    val library: String = "Local library",
    val book: String = "Book",
) {
    companion object {
        @Volatile
        var current = PlaceNames()
    }
}

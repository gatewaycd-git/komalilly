// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.search.BookConditionBuilder
import snd.komga.client.search.SeriesConditionBuilder

/** Only series of one of [ids]' libraries; all of them when it's empty. */
fun SeriesConditionBuilder.inLibraries(ids: List<KomgaLibraryId>) {
    when (ids.size) {
        0 -> Unit
        1 -> library { isEqualTo(ids.single()) }
        else -> anyOf { ids.forEach { library { isEqualTo(it) } } }
    }
}

/** Only books of one of [ids]' libraries; all of them when it's empty. */
fun BookConditionBuilder.inLibraries(ids: List<KomgaLibraryId>) {
    when (ids.size) {
        0 -> Unit
        1 -> library { isEqualTo(ids.single()) }
        else -> anyOf { ids.forEach { library { isEqualTo(it) } } }
    }
}

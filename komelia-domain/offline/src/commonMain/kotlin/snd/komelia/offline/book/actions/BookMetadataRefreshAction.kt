// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
// Not implemented offline yet (TODO stubs); the parameters show what the action will need.
@file:Suppress("UnusedParameter")

package snd.komelia.offline.book.actions

import snd.komelia.offline.action.OfflineAction
import snd.komga.client.book.KomgaBookId

class BookMetadataRefreshAction : OfflineAction {

    suspend fun run(bookId: KomgaBookId, ) {
        TODO("Not yet implemented")
    }
}
// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
// Not implemented offline yet (TODO stubs); the parameters show what the action will need.
@file:Suppress("UnusedParameter")

package snd.komelia.offline.book.actions

import snd.komelia.offline.action.OfflineAction
import snd.komelia.offline.book.model.OfflineThumbnailBook
import snd.komga.client.book.KomgaBookId
import snd.komga.client.common.KomgaThumbnailId

class BookThumbnailDeleteAction : OfflineAction {

    suspend fun run(
        bookId: KomgaBookId,
        thumbnailId: KomgaThumbnailId
    ): OfflineThumbnailBook {
        // fork: not built offline or for local libraries; an ordinary error instead of TODO(), which crashed the app
        throw UnsupportedOperationException("Not available offline or in local libraries")
    }
}
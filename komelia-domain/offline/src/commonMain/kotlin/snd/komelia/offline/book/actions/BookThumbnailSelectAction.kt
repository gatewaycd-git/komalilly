// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.book.actions

import kotlinx.coroutines.flow.MutableSharedFlow
import snd.komelia.offline.action.OfflineAction
import snd.komelia.offline.book.model.OfflineThumbnailBook
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.book.repository.OfflineThumbnailBookRepository
import snd.komelia.offline.local.repository.LocalLibraryRepository
import snd.komga.client.book.KomgaBookId
import snd.komga.client.common.KomgaThumbnailId
import snd.komga.client.sse.KomgaEvent

/** fork: chooses which of a local library book's covers is shown (Find details' undo); refused for Komga books. */
class BookThumbnailSelectAction(
    private val books: OfflineBookRepository,
    private val thumbnails: OfflineThumbnailBookRepository,
    private val localLibraries: LocalLibraryRepository,
    private val komgaEvents: MutableSharedFlow<KomgaEvent>,
) : OfflineAction {

    suspend fun run(
        bookId: KomgaBookId,
        thumbnailId: KomgaThumbnailId
    ): OfflineThumbnailBook {
        val book = books.get(bookId)
        if (localLibraries.find(book.libraryId) == null) {
            throw UnsupportedOperationException("Not available offline: Komga books' covers are on the server")
        }
        val thumbnail = thumbnails.find(thumbnailId)?.takeIf { it.bookId == bookId }
            ?: throw IllegalArgumentException("No such cover for this book")
        thumbnails.markSelected(thumbnail)
        komgaEvents.emit(KomgaEvent.ThumbnailBookAdded(book.id, book.seriesId, true))
        komgaEvents.emit(KomgaEvent.BookChanged(book.id, book.seriesId, book.libraryId))
        return thumbnail.copy(selected = true)
    }
}

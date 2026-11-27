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

/**
 * fork: removes a cover from a local library's book (Find details' undo); when it was the one shown, the cover made
 * from the book's first page is shown again. Refused for Komga books.
 */
class BookThumbnailDeleteAction(
    private val books: OfflineBookRepository,
    private val thumbnails: OfflineThumbnailBookRepository,
    private val localLibraries: LocalLibraryRepository,
    private val komgaEvents: MutableSharedFlow<KomgaEvent>,
) : OfflineAction {
    suspend fun run(
        bookId: KomgaBookId,
        thumbnailId: KomgaThumbnailId
    ) {
        val book = books.get(bookId)
        if (localLibraries.find(book.libraryId) == null) {
            throw UnsupportedOperationException("Not available offline: Komga books' covers are on the server")
        }
        val thumbnail = thumbnails.find(thumbnailId)?.takeIf { it.bookId == bookId } ?: return
        thumbnails.delete(thumbnailId)
        if (thumbnail.selected) {
            val rest = thumbnails.findAllByBookId(bookId)
            val next = rest.firstOrNull { it.type == OfflineThumbnailBook.Type.GENERATED } ?: rest.firstOrNull()
            next?.let { thumbnails.markSelected(it) }
        }
        komgaEvents.emit(KomgaEvent.ThumbnailBookDeleted(book.id, book.seriesId, thumbnail.selected))
        komgaEvents.emit(KomgaEvent.BookChanged(book.id, book.seriesId, book.libraryId))
    }
}

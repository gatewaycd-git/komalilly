// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.book.actions

import kotlinx.coroutines.flow.MutableSharedFlow
import snd.komelia.offline.action.OfflineAction
import snd.komelia.offline.book.model.OfflineThumbnailBook
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.book.repository.OfflineThumbnailBookRepository
import snd.komelia.offline.local.LocalSeriesDetails
import snd.komelia.offline.local.repository.LocalLibraryRepository
import snd.komga.client.book.KomgaBookId
import snd.komga.client.common.KomgaThumbnailId
import snd.komga.client.sse.KomgaEvent
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * fork: adds an uploaded cover to a local library's book (Find details), as Komga does on the server; the cover is
 * then also written next to the book by the metadata file writer, which follows the BookChanged event. A downloaded
 * Komga book is refused: its covers belong to the server.
 */
class BookThumbnailUploadAction(
    private val books: OfflineBookRepository,
    private val thumbnails: OfflineThumbnailBookRepository,
    private val localLibraries: LocalLibraryRepository,
    private val komgaEvents: MutableSharedFlow<KomgaEvent>,
) : OfflineAction {
    @OptIn(ExperimentalUuidApi::class)
    suspend fun run(
        bookId: KomgaBookId,
        file: ByteArray,
        selected: Boolean
    ): OfflineThumbnailBook {
        val book = books.get(bookId)
        if (localLibraries.find(book.libraryId) == null) {
            throw UnsupportedOperationException("Not available offline: Komga books' covers are on the server")
        }
        val thumbnail = OfflineThumbnailBook(
            id = KomgaThumbnailId(Uuid.random().toString()),
            bookId = bookId,
            type = OfflineThumbnailBook.Type.USER_UPLOADED,
            selected = selected,
            mediaType = "image/" + LocalSeriesDetails.imageExtension(file).replace("jpg", "jpeg"),
            fileSize = file.size.toLong(),
            width = 0,
            height = 0,
            url = null,
            thumbnail = file,
        )
        thumbnails.save(thumbnail)
        if (selected) thumbnails.markSelected(thumbnail)
        komgaEvents.emit(KomgaEvent.ThumbnailBookAdded(book.id, book.seriesId, selected))
        komgaEvents.emit(KomgaEvent.BookChanged(book.id, book.seriesId, book.libraryId))
        return thumbnail
    }
}

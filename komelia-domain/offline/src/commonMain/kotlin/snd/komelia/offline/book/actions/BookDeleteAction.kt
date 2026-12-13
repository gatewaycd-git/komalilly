// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.book.actions

import snd.komelia.offline.series.actions.SeriesDeleteAction
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import snd.komelia.db.TransactionTemplate
import snd.komelia.offline.action.OfflineAction
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.book.repository.OfflineBookMetadataRepository
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.book.repository.OfflineThumbnailBookRepository
import snd.komelia.offline.media.repository.OfflineMediaRepository
import snd.komelia.offline.readprogress.OfflineReadProgressRepository
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komga.client.book.KomgaBookId
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.sse.KomgaEvent.BookChanged
import snd.komga.client.sse.KomgaEvent.BookDeleted

private val logger = KotlinLogging.logger("snd.komelia.offline.book.actions.BookDeleteAction")

class BookDeleteAction(
    private val bookRepository: OfflineBookRepository,
    private val bookMetadataRepository: OfflineBookMetadataRepository,
    private val thumbnailBookRepository: OfflineThumbnailBookRepository,
    private val mediaRepository: OfflineMediaRepository,
    private val readProgressRepository: OfflineReadProgressRepository,
    private val transactionTemplate: TransactionTemplate,
    private val komgaEvents: MutableSharedFlow<KomgaEvent>,
    private val taskEmitter: OfflineTaskEmitter,
    private val isOffline: StateFlow<Boolean>,
    /** Removes a series left without books, so it isn't listed offline as an empty series. */
    private val seriesDeleteAction: SeriesDeleteAction,
) : OfflineAction {

    /**
     * [deleteFile]: false when the file is gone already: then no file is touched (fork, 12 Dec).
     * [unlessDownloaded]: a downloaded book is left as it is, also one that just finished (see [SeriesDeleteAction]).
     */
    suspend fun execute(bookId: KomgaBookId, deleteFile: Boolean = true, unlessDownloaded: Boolean = false) {
        val existing = bookRepository.get(bookId)
        if (unlessDownloaded && existing.fileDownloaded) return
        if (existing.fileDownloaded) {
            val seriesBooks = bookRepository.findAll(existing.seriesId)
            val otherDownloaded = seriesBooks.any { it.id != bookId && it.fileDownloaded }
            if (otherDownloaded) {
                // the series is still partly downloaded: keep listing this book offline, as unavailable
                bookRepository.save(existing.toMetadataOnly())
                komgaEvents.emit(BookChanged(existing.id, existing.seriesId, existing.libraryId))
                if (deleteFile) taskEmitter.deleteBookFiles(existing.fileDownloadPath, libraryId = existing.libraryId)
                return
            }
            // last downloaded book of the series: its metadata-only siblings go with it
            seriesBooks.filter { it.id != bookId && !it.fileDownloaded }
                .forEach { execute(it.id, unlessDownloaded = true) }
        }

        val book = deleteDetails(bookId, unlessDownloaded) ?: return

        if (isOffline.value) {
            komgaEvents.emit(BookDeleted(book.id, book.seriesId, book.libraryId))
        } else {
            komgaEvents.emit(BookChanged(book.id, book.seriesId, book.libraryId))
        }
        if (book.fileDownloaded && deleteFile)
            taskEmitter.deleteBookFiles(book.fileDownloadPath, libraryId = book.libraryId)

        // that was the series' last book (download and listed siblings are gone): drop the empty series too
        if (bookRepository.findAll(book.seriesId).isEmpty()) {
            seriesDeleteAction.execute(book.seriesId, unlessDownloaded = true)
        }
    }

    /** Deletes what the device knows of the book, and returns the book as it was; null when it was left as it is. */
    private suspend fun deleteDetails(bookId: KomgaBookId, unlessDownloaded: Boolean): OfflineBook? =
        transactionTemplate.execute {
            val book = bookRepository.get(bookId)
            if (unlessDownloaded && book.fileDownloaded) return@execute null
            readProgressRepository.deleteAllBy(bookId)

            mediaRepository.delete(bookId)
            thumbnailBookRepository.deleteAllBy(bookId)
            bookMetadataRepository.delete(bookId)

            bookRepository.delete(bookId)

            book
        }
}

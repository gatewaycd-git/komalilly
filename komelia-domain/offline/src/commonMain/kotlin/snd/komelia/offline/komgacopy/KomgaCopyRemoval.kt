// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.komgacopy

import snd.komelia.offline.book.actions.BookDeleteAction
import snd.komelia.offline.book.actions.BookMarkRemoteDeletedAction
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.library.actions.LibraryDeleteAction
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.series.actions.SeriesDeleteAction
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId

/**
 * Takes out of the Komga copy what Komga no longer has (a live deletion event, or the daily check). Never deletes a
 * download: a downloaded book stays, marked as gone from the server, with its series and library; only what has
 * nothing downloaded leaves the copy.
 */
class KomgaCopyRemoval(
    private val libraryRepository: OfflineLibraryRepository,
    private val seriesRepository: OfflineSeriesRepository,
    private val bookRepository: OfflineBookRepository,
    private val bookDelete: BookDeleteAction,
    private val bookMarkDeleted: BookMarkRemoteDeletedAction,
    private val seriesDelete: SeriesDeleteAction,
    private val libraryDelete: LibraryDeleteAction,
) {
    suspend fun removeBook(id: KomgaBookId) {
        val book = bookRepository.find(id) ?: return
        if (book.fileDownloaded) {
            if (!book.remoteUnavailable) bookMarkDeleted.execute(id)
        } else {
            bookDelete.execute(id)
        }
    }

    suspend fun removeSeries(id: KomgaSeriesId) {
        val books = bookRepository.findAll(id)
        if (books.none { it.fileDownloaded }) {
            if (seriesRepository.find(id) != null) seriesDelete.execute(id)
            return
        }
        books.forEach { removeBook(it.id) }
    }

    /** Only a library of [server]'s copy (never a local library or another server's). */
    suspend fun removeLibrary(id: KomgaLibraryId, server: OfflineMediaServerId) {
        val library = libraryRepository.find(id) ?: return
        if (library.mediaServerId != server) return
        seriesRepository.findAllByLibraryId(id).forEach { removeSeries(it.id) }
        if (seriesRepository.findAllByLibraryId(id).isEmpty()) libraryDelete.execute(id)
    }
}

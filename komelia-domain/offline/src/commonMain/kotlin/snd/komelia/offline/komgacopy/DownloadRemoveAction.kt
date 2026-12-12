// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.komgacopy

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import snd.komelia.offline.action.OfflineAction
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.media.repository.OfflineMediaRepository
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent

/**
 * Removing downloads while the Komga copy is kept: the files go, but the books stay listed with their details and
 * reading progress (offline they show as not downloaded), because the copy lists every Komga book anyway. Without
 * the copy, removing a download deletes the book from the device as before (see BookDeleteAction).
 */
class DownloadRemoveAction(
    private val libraryRepository: OfflineLibraryRepository,
    private val seriesRepository: OfflineSeriesRepository,
    private val bookRepository: OfflineBookRepository,
    private val mediaRepository: OfflineMediaRepository,
    private val settingsRepository: OfflineSettingsRepository,
    private val komgaEvents: MutableSharedFlow<KomgaEvent>,
    private val taskEmitter: OfflineTaskEmitter,
) : OfflineAction {

    /** Whether removing a download in this library keeps its books listed: the copy is kept and it's Komga's. */
    suspend fun keepsListing(libraryId: KomgaLibraryId): Boolean {
        if (!settingsRepository.getKomgaCopyEnabled().first()) return false
        val library = libraryRepository.find(libraryId)
        return library != null && !LocalDevice.isLocal(library.mediaServerId)
    }

    suspend fun keepsListingSeries(seriesId: KomgaSeriesId): Boolean =
        seriesRepository.find(seriesId)?.let { keepsListing(it.libraryId) } == true

    /** [deleteFile]: false when the file is gone already: then no file is touched (fork, 12 Dec). */
    suspend fun removeBook(bookId: KomgaBookId, deleteFile: Boolean = true) {
        val book = bookRepository.find(bookId)
        if (book == null || !book.fileDownloaded) return
        bookRepository.save(book.toMetadataOnly())
        // the page list and reading map are only needed to read the file
        mediaRepository.find(bookId)?.let { mediaRepository.save(it.copy(pages = emptyList(), extension = null)) }
        komgaEvents.emit(KomgaEvent.BookChanged(book.id, book.seriesId, book.libraryId))
        if (deleteFile) taskEmitter.deleteBookFiles(book.fileDownloadPath, libraryId = book.libraryId)
    }

    suspend fun removeSeries(seriesId: KomgaSeriesId) {
        bookRepository.findAll(seriesId).filter { it.fileDownloaded }.forEach { removeBook(it.id) }
    }

    suspend fun removeLibrary(libraryId: KomgaLibraryId) {
        seriesRepository.findAllByLibraryId(libraryId).forEach { removeSeries(it.id) }
    }
}

// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.tasks

import snd.komga.client.series.KomgaSeriesId
import io.github.oshai.kotlinlogging.KotlinLogging
import snd.komelia.offline.action.OfflineActions
import snd.komelia.offline.book.actions.BookDeleteAction
import snd.komelia.offline.book.actions.BookDeleteFilesAction
import snd.komelia.offline.book.actions.BookMetadataRefreshAction
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.komgacopy.DownloadRemoveAction
import snd.komelia.offline.library.actions.LibraryDeleteAction
import snd.komelia.offline.local.LocalFolderGuard
import snd.komelia.offline.local.repository.LocalLibraryRepository
import snd.komga.client.library.KomgaLibraryId
import snd.komelia.offline.sync.locationKey
import snd.komelia.offline.library.actions.LibraryEmptyTrashAction
import snd.komelia.offline.series.actions.SeriesAggregateBookMetadataAction
import snd.komelia.offline.series.actions.SeriesDeleteAction
import snd.komelia.offline.series.actions.SeriesRefreshMetadataAction
import snd.komelia.offline.sync.PlatformDownloadManager
import snd.komelia.offline.tasks.model.TaskData
import snd.komelia.offline.tasks.model.TaskData.AggregateSeriesMetadata
import snd.komelia.offline.tasks.model.TaskData.DeleteBook
import snd.komelia.offline.tasks.model.TaskData.DeleteLibrary
import snd.komelia.offline.tasks.model.TaskData.DeleteSeries
import snd.komelia.offline.tasks.model.TaskData.DownloadBook
import snd.komelia.offline.tasks.model.TaskData.DownloadSeries
import snd.komelia.offline.tasks.model.TaskData.EmptyTrash
import snd.komelia.offline.tasks.model.TaskData.RefreshBookMetadata
import snd.komelia.offline.tasks.model.TaskData.RefreshSeriesMetadata
import snd.komelia.offline.tasks.model.TaskData.ScanLibrary
import snd.komelia.offline.tasks.model.TaskEntry
import snd.komga.client.book.KomgaBookClient
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.search.allOfBooks

private val logger = KotlinLogging.logger("snd.komelia.offline.tasks.TaskHandler")

class TaskHandler(
    private val actions: OfflineActions,
    private val bookRepository: OfflineBookRepository,
    private val taskEmitter: OfflineTaskEmitter,
    private val downloadManager: PlatformDownloadManager,
    /** fork (several servers): the book client of the server a series is on */
    private val bookClientOf: suspend (KomgaSeriesId) -> KomgaBookClient,
    private val localLibraryRepository: LocalLibraryRepository,
) {
    /**
     * fork (6 Dec): deleting downloads never touches a local library: its books are your files and its entries come
     * from scanning them. The buttons leave local books out; this catches any that would still ask (the file delete
     * refuses them too, but the book, its progress and its series would leave the app until the next scan).
     */
    private suspend fun refusesLocal(libraryId: KomgaLibraryId, what: String): Boolean {
        if (localLibraryRepository.find(libraryId) == null) return false
        logger.warn { "Not deleting $what: it is in a local library" }
        return true
    }

    // fork: with the Komga copy kept, deleted downloads stay listed and only their files go
    private suspend fun deleteBook(task: DeleteBook) {
        val book = bookRepository.find(task.bookId) ?: return
        if (refusesLocal(book.libraryId, "book ${book.id}")) return
        val removal = actions.get<DownloadRemoveAction>()
        when {
            removal.keepsListing(book.libraryId) -> removal.removeBook(book.id)
            book.oneshot -> actions.get<SeriesDeleteAction>().execute(book.seriesId)
            else -> actions.get<BookDeleteAction>().execute(book.id)
        }
    }

    private suspend fun deleteSeries(task: DeleteSeries) {
        // a series' library, by its books (a series without any has nothing to delete)
        val libraryId = bookRepository.findAll(task.seriesId).firstOrNull()?.libraryId
        if (libraryId != null && refusesLocal(libraryId, "series ${task.seriesId}")) return
        val removal = actions.get<DownloadRemoveAction>()
        if (removal.keepsListingSeries(task.seriesId)) removal.removeSeries(task.seriesId)
        else actions.get<SeriesDeleteAction>().execute(task.seriesId)
    }

    private suspend fun deleteLibrary(task: DeleteLibrary) {
        if (refusesLocal(task.libraryId, "library ${task.libraryId}")) return
        val removal = actions.get<DownloadRemoveAction>()
        if (removal.keepsListing(task.libraryId)) removal.removeLibrary(task.libraryId)
        else actions.get<LibraryDeleteAction>().execute(task.libraryId)
    }

    suspend fun handleTask(entry: TaskEntry) {
        logger.info { "handling task ${entry.task}" }
        when (val task = entry.task) {
            is AggregateSeriesMetadata -> actions.get<SeriesAggregateBookMetadataAction>().execute(task.seriesId)
            is DeleteBook -> deleteBook(task)
            is DeleteSeries -> deleteSeries(task)
            is DeleteLibrary -> deleteLibrary(task)

            is EmptyTrash -> actions.get<LibraryEmptyTrashAction>().execute(task.libraryId)
            is RefreshBookMetadata -> {
                bookRepository.find(task.bookId)?.let { book ->
                    actions.get<BookMetadataRefreshAction>().run(task.bookId)
                    taskEmitter.refreshSeriesMetadata(book.seriesId)
                }
            }

            is RefreshSeriesMetadata -> {
                actions.get<SeriesRefreshMetadataAction>().run(task.seriesId)
                taskEmitter.aggregateSeriesMetadata(task.seriesId)
            }

            is ScanLibrary -> {}

            is DownloadBook -> {
                downloadManager.launchBookDownload(task.bookId)
            }

            is DownloadSeries -> {
                // fork: not the books Komga marks deleted ("Unavailable"): their files are gone, so their
                // download can only fail
                val books = bookClientOf(task.seriesId).getBookList(
                    conditionBuilder = allOfBooks {
                        seriesId { isEqualTo(task.seriesId) }
                        isNotDeleted()
                    },
                    pageRequest = KomgaPageRequest(unpaged = true)
                ).content

                books.filterNot { it.deleted }.forEach { taskEmitter.downloadBook(it.id) }
            }

            is TaskData.DownloadBookCancel -> downloadManager.cancelBookDownload(task.bookId)
            is TaskData.DeleteBookFiles -> {
                // never delete anything inside a local library folder (deleting also prunes emptied parent folders)
                if (LocalFolderGuard.isProtected(task.file.locationKey(), localLibraryRepository.allLocalFolders())) {
                    logger.warn { "Refusing to delete ${task.file}: it is inside a local library folder" }
                } else {
                    actions.get<BookDeleteFilesAction>().execute(task.file)
                }
            }
        }
    }
}
// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.komgacopy

import snd.komelia.offline.action.OfflineAction
import snd.komelia.offline.book.actions.BookDeleteAction
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.library.actions.LibraryDeleteAction
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.series.actions.SeriesDeleteAction
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komelia.offline.server.model.OfflineMediaServerId

/**
 * Drops the Komga copy (the switch was turned off): series with nothing downloaded leave the device, and so do
 * libraries left without series. Downloads stay, and so do the other books of partly downloaded series, which are
 * listed offline as before the copy existed. Local libraries are not touched.
 */
class KomgaCopyDropAction(
    private val libraryRepository: OfflineLibraryRepository,
    private val seriesRepository: OfflineSeriesRepository,
    private val bookRepository: OfflineBookRepository,
    private val seriesDeleteAction: SeriesDeleteAction,
    private val libraryDeleteAction: LibraryDeleteAction,
    private val copyStateRepository: KomgaCopyStateRepository,
    private val bookDeleteAction: BookDeleteAction,
) : OfflineAction {

    suspend fun execute() {
        for (library in libraryRepository.findAll()) {
            if (LocalDevice.isLocal(library.mediaServerId)) continue
            val (kept, dropped) = seriesRepository.findAllByLibraryId(library.id)
                .partition { series -> bookRepository.findAll(series.id).any { it.fileDownloaded } }
            dropped.forEach { seriesDeleteAction.execute(it.id, unlessDownloaded = true) }
            if (kept.isEmpty()) libraryDeleteAction.execute(library.id, onlyIfEmpty = true)
        }
        copyStateRepository.deleteAll()
    }

    /**
     * fork: logged out of [server] (the user, 6 Dec): the device forgets everything of it but the downloads. Unlike
     * turning the copy off, a partly downloaded series keeps only its downloaded books, and the next sign-in makes
     * the copy afresh.
     */
    suspend fun forgetAllButDownloads(server: OfflineMediaServerId) {
        for (library in libraryRepository.findAllByMediaServer(server)) {
            for (series in seriesRepository.findAllByLibraryId(library.id)) {
                val books = bookRepository.findAll(series.id)
                if (books.none { it.fileDownloaded }) seriesDeleteAction.execute(series.id, unlessDownloaded = true)
                // a download can have finished by now: then there are other books to forget, and its own to keep
                bookRepository.findAll(series.id).filterNot { it.fileDownloaded }
                    .forEach { bookDeleteAction.execute(it.id, unlessDownloaded = true) }
            }
            libraryDeleteAction.execute(library.id, onlyIfEmpty = true)
        }
        copyStateRepository.delete(server)
    }
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.komgacopy

import snd.komelia.offline.action.OfflineAction
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.library.actions.LibraryDeleteAction
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.series.actions.SeriesDeleteAction
import snd.komelia.offline.series.repository.OfflineSeriesRepository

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
) : OfflineAction {

    suspend fun execute() {
        for (library in libraryRepository.findAll()) {
            if (LocalDevice.isLocal(library.mediaServerId)) continue
            val (kept, dropped) = seriesRepository.findAllByLibraryId(library.id)
                .partition { series -> bookRepository.findAll(series.id).any { it.fileDownloaded } }
            dropped.forEach { seriesDeleteAction.execute(it.id) }
            if (kept.isEmpty()) libraryDeleteAction.execute(library.id)
        }
        copyStateRepository.deleteAll()
    }
}

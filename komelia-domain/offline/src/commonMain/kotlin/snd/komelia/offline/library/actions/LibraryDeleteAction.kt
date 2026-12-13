// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.library.actions

import kotlinx.coroutines.flow.MutableSharedFlow
import snd.komelia.db.TransactionTemplate
import snd.komelia.offline.action.OfflineAction
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.series.actions.SeriesDeleteAction
import snd.komelia.offline.series.actions.SeriesDeleteManyAction
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.sse.KomgaEvent

class LibraryDeleteAction(
    private val libraryRepository: OfflineLibraryRepository,
    private val seriesRepository: OfflineSeriesRepository,
    private val seriesDeleteManyAction: SeriesDeleteManyAction,
    private val transactionTemplate: TransactionTemplate,
    private val komgaEvents: MutableSharedFlow<KomgaEvent>
) : OfflineAction {

    /** fork: with [onlyIfEmpty], a library with a series in it is left as it is (see [SeriesDeleteAction.execute]). */
    suspend fun execute(libraryId: KomgaLibraryId, onlyIfEmpty: Boolean = false) {
        val deleted = transactionTemplate.execute {
            val series = seriesRepository.findAllByLibraryId(libraryId)
            if (onlyIfEmpty && series.isNotEmpty()) return@execute false
            seriesDeleteManyAction.execute(series)
            libraryRepository.delete(libraryId)
            true
        }
        if (!deleted) return

        komgaEvents.emit(KomgaEvent.LibraryDeleted(libraryId))
    }
}
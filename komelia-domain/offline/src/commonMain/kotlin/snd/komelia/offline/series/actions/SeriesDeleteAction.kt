// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.series.actions

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import snd.komelia.db.TransactionTemplate
import snd.komelia.offline.action.OfflineAction
import snd.komelia.offline.book.actions.BookDeleteManyAction
import snd.komelia.offline.book.repository.OfflineBookMetadataAggregationRepository
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.series.repository.OfflineSeriesMetadataRepository
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komelia.offline.series.repository.OfflineThumbnailSeriesRepository
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent

class SeriesDeleteAction(
    private val seriesRepository: OfflineSeriesRepository,
    private val seriesMetadataRepository: OfflineSeriesMetadataRepository,
    private val seriesThumbnailSeriesRepository: OfflineThumbnailSeriesRepository,
    private val bookMetadataAggregationRepository: OfflineBookMetadataAggregationRepository,
    private val bookRepository: OfflineBookRepository,
    private val bookDeleteManyAction: BookDeleteManyAction,
    private val transactionTemplate: TransactionTemplate,
    private val komgaEvents: MutableSharedFlow<KomgaEvent>,
    private val isOffline: StateFlow<Boolean>,
) : OfflineAction {

    /**
     * fork: with [unlessDownloaded], a series with a downloaded book is left as it is. It's looked up here, together
     * with the deleting: a download that finished just after the caller looked would be deleted, file and all.
     */
    suspend fun execute(seriesId: KomgaSeriesId, unlessDownloaded: Boolean = false) {
        val series = transactionTemplate.execute {
            val series = seriesRepository.find(seriesId)
            if (series == null && unlessDownloaded) return@execute null
            checkNotNull(series) { "Series with id $seriesId does not exist" }
            val books = bookRepository.findAll(series.id)
            if (unlessDownloaded && books.any { it.fileDownloaded }) return@execute null
            bookDeleteManyAction.execute(books)

            seriesThumbnailSeriesRepository.deleteBySeriesId(series.id)
            seriesMetadataRepository.delete(series.id)
            bookMetadataAggregationRepository.delete(seriesId)

            seriesRepository.delete(series.id)

            series
        } ?: return

        if (isOffline.value) {
            komgaEvents.emit(KomgaEvent.SeriesDeleted(series.id, series.libraryId))
        } else {
            komgaEvents.emit(KomgaEvent.SeriesChanged(series.id, series.libraryId))
        }

    }
}
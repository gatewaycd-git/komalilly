// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.series.actions

import snd.komelia.offline.sync.model.LoggedEvent
import snd.komelia.db.TransactionTemplate
import snd.komelia.offline.action.OfflineAction
import snd.komelia.offline.book.repository.OfflineBookMetadataAggregationRepository
import snd.komelia.offline.chosenCover
import snd.komelia.offline.series.model.OfflineBookMetadataAggregation
import snd.komelia.offline.series.model.OfflineSeries
import snd.komelia.offline.series.model.OfflineSeriesMetadata
import snd.komelia.offline.series.model.OfflineThumbnailSeries
import snd.komelia.offline.series.model.toOfflineThumbnailSeries
import snd.komelia.offline.series.repository.OfflineSeriesMetadataRepository
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komelia.offline.series.repository.OfflineThumbnailSeriesRepository
import snd.komelia.offline.sync.model.OfflineLogEntry.Companion.logError
import snd.komelia.offline.sync.model.OfflineLogEntry.Companion.logInfo
import snd.komelia.offline.sync.repository.LogJournalRepository
import snd.komga.client.series.KomgaSeries
import snd.komga.client.series.KomgaSeriesClient
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesMetadata

class SeriesKomgaImportAction(
    private val seriesRepository: OfflineSeriesRepository,
    private val seriesMetadataRepository: OfflineSeriesMetadataRepository,
    private val thumbnailSeriesRepository: OfflineThumbnailSeriesRepository,
    private val bookMetadataAggregationRepository: OfflineBookMetadataAggregationRepository,
    private val logJournalRepository: LogJournalRepository,
    private val seriesClient: KomgaSeriesClient,
    private val transactionTemplate: TransactionTemplate,
) : OfflineAction {

    /** fork: [withThumbnail] false for the Komga copy, which keeps no covers (and makes no request per series). */
    suspend fun execute(series: KomgaSeries, withThumbnail: Boolean = true) {
        try {
            // fork: the cover is asked for before the transaction, not inside it (that held the database meanwhile)
            val thumbnail = if (withThumbnail) fetchThumbnail(series) else null
            save(series, thumbnail)
        } catch (e: Exception) {
            logJournalRepository.logError(e, LoggedEvent.SERIES_NOT_UPDATED, series.metadata.title)
            throw e
        }

    }

    /** fork: asks Komga for the cover [save] keeps with the series. */
    suspend fun fetchThumbnail(series: KomgaSeries): OfflineThumbnailSeries? = chosenCover(
        chosen = { seriesClient.getThumbnails(series.id).firstOrNull { it.selected } },
        load = { it.toOfflineThumbnailSeries(seriesClient.getThumbnail(it.seriesId, it.id)) },
    )

    /** fork: only saves, nothing is asked of Komga: it can be part of a larger transaction. */
    suspend fun save(series: KomgaSeries, thumbnail: OfflineThumbnailSeries?) = transactionTemplate.execute {
        val offlineSeries = series.toOfflineSeries()
        seriesRepository.save(offlineSeries)
        seriesMetadataRepository.save(series.metadata.toOfflineMetadata(series.id))
        bookMetadataAggregationRepository.save(OfflineBookMetadataAggregation(seriesId = offlineSeries.id))
        thumbnail?.let { thumbnailSeriesRepository.save(it) }
        logJournalRepository.logInfo(LoggedEvent.SERIES_UPDATED, series.metadata.title)
    }

    private fun KomgaSeries.toOfflineSeries() =
        OfflineSeries(
            id = this.id,
            libraryId = this.libraryId,
            name = this.name,
            url = this.url,
            oneshot = this.oneshot,

            bookCount = this.booksCount,
            deleted = this.deleted,
            created = this.created,
            lastModified = this.lastModified,
            fileLastModified = this.fileLastModified,
        )

    fun KomgaSeriesMetadata.toOfflineMetadata(seriesId: KomgaSeriesId) =
        OfflineSeriesMetadata(
            seriesId = seriesId,
            status = this.status,
            statusLock = this.statusLock,
            title = this.title,
            alternateTitles = this.alternateTitles,
            alternateTitlesLock = this.alternateTitlesLock,
            titleLock = this.titleLock,
            titleSort = this.titleSort,
            titleSortLock = this.titleSortLock,
            summary = this.summary,
            summaryLock = this.summaryLock,
            readingDirection = this.readingDirection,
            readingDirectionLock = this.readingDirectionLock,
            publisher = this.publisher,
            publisherLock = this.publisherLock,
            ageRating = this.ageRating,
            ageRatingLock = this.ageRatingLock,
            language = this.language,
            languageLock = this.languageLock,
            genres = this.genres,
            genresLock = this.genresLock,
            tags = this.tags,
            tagsLock = this.tagsLock,
            totalBookCount = this.totalBookCount,
            totalBookCountLock = this.totalBookCountLock,
            sharingLabels = this.sharingLabels,
            sharingLabelsLock = this.sharingLabelsLock,
            links = this.links,
            linksLock = this.linksLock
        )
}
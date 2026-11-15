// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.series.actions

import kotlinx.coroutines.flow.MutableSharedFlow
import snd.komelia.offline.action.OfflineAction
import snd.komelia.offline.book.actions.or
import snd.komelia.offline.book.actions.orNullable
import snd.komelia.offline.series.repository.OfflineSeriesMetadataRepository
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesMetadataUpdateRequest
import snd.komga.client.sse.KomgaEvent

/**
 * fork: edits a series' details offline, as Komga does on the server (see BookMetadataUpdateAction). Used for local
 * libraries, whose edits then go to their metadata files; upstream this was a stub.
 */
class SeriesUpdateMetadataAction(
    private val seriesRepository: OfflineSeriesRepository,
    private val seriesMetadataRepository: OfflineSeriesMetadataRepository,
    private val komgaEvents: MutableSharedFlow<KomgaEvent>,
) : OfflineAction {

    suspend fun run(seriesId: KomgaSeriesId, request: KomgaSeriesMetadataUpdateRequest) {
        val series = seriesRepository.get(seriesId)
        val m = checkNotNull(seriesMetadataRepository.find(seriesId)) { "Series $seriesId has no details" }
        val updated = m.copy(
            status = request.status.or(m.status),
            statusLock = request.statusLock.or(m.statusLock),
            title = request.title.or(m.title),
            titleLock = request.titleLock.or(m.titleLock),
            titleSort = request.titleSort.or(m.titleSort),
            titleSortLock = request.titleSortLock.or(m.titleSortLock),
            summary = request.summary.or(m.summary, cleared = ""),
            summaryLock = request.summaryLock.or(m.summaryLock),
            publisher = request.publisher.or(m.publisher, cleared = ""),
            publisherLock = request.publisherLock.or(m.publisherLock),
            readingDirection = request.readingDirection.orNullable(m.readingDirection),
            readingDirectionLock = request.readingDirectionLock.or(m.readingDirectionLock),
            ageRating = request.ageRating.orNullable(m.ageRating),
            ageRatingLock = request.ageRatingLock.or(m.ageRatingLock),
            language = request.language.or(m.language, cleared = ""),
            languageLock = request.languageLock.or(m.languageLock),
            genres = request.genres.or(m.genres, cleared = emptyList()),
            genresLock = request.genresLock.or(m.genresLock),
            tags = request.tags.or(m.tags, cleared = emptyList()),
            tagsLock = request.tagsLock.or(m.tagsLock),
            totalBookCount = request.totalBookCount.orNullable(m.totalBookCount),
            totalBookCountLock = request.totalBookCountLock.or(m.totalBookCountLock),
            sharingLabels = request.sharingLabels.or(m.sharingLabels, cleared = emptyList()),
            sharingLabelsLock = request.sharingLabelsLock.or(m.sharingLabelsLock),
            links = request.links.or(m.links, cleared = emptyList()),
            linksLock = request.linksLock.or(m.linksLock),
            alternateTitles = request.alternateTitles.or(m.alternateTitles, cleared = emptyList()),
            alternateTitlesLock = request.alternateTitlesLock.or(m.alternateTitlesLock),
        )
        seriesMetadataRepository.save(updated)
        komgaEvents.emit(KomgaEvent.SeriesChanged(series.id, series.libraryId))
    }
}

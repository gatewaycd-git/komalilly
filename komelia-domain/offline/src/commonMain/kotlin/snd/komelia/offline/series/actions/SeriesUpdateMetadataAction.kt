// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.series.actions

import kotlinx.coroutines.flow.MutableSharedFlow
import snd.komelia.offline.action.OfflineAction
import snd.komelia.offline.book.actions.lockFor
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
            statusLock = lockFor(request.status, m.status, request.statusLock, m.statusLock),
            title = request.title.or(m.title),
            titleLock = lockFor(request.title, m.title, request.titleLock, m.titleLock),
            titleSort = request.titleSort.or(m.titleSort),
            titleSortLock = lockFor(request.titleSort, m.titleSort, request.titleSortLock, m.titleSortLock),
            summary = request.summary.or(m.summary, cleared = ""),
            summaryLock = lockFor(request.summary, m.summary, request.summaryLock, m.summaryLock),
            publisher = request.publisher.or(m.publisher, cleared = ""),
            publisherLock = lockFor(request.publisher, m.publisher, request.publisherLock, m.publisherLock),
            readingDirection = request.readingDirection.orNullable(m.readingDirection),
            readingDirectionLock =
                lockFor(
                    request.readingDirection, m.readingDirection, request.readingDirectionLock, m.readingDirectionLock,
                ),
            ageRating = request.ageRating.orNullable(m.ageRating),
            ageRatingLock = lockFor(request.ageRating, m.ageRating, request.ageRatingLock, m.ageRatingLock),
            language = request.language.or(m.language, cleared = ""),
            languageLock = lockFor(request.language, m.language, request.languageLock, m.languageLock),
            genres = request.genres.or(m.genres, cleared = emptyList()),
            genresLock = lockFor(request.genres, m.genres, request.genresLock, m.genresLock),
            tags = request.tags.or(m.tags, cleared = emptyList()),
            tagsLock = lockFor(request.tags, m.tags, request.tagsLock, m.tagsLock),
            totalBookCount = request.totalBookCount.orNullable(m.totalBookCount),
            totalBookCountLock =
                lockFor(request.totalBookCount, m.totalBookCount, request.totalBookCountLock, m.totalBookCountLock),
            sharingLabels = request.sharingLabels.or(m.sharingLabels, cleared = emptyList()),
            sharingLabelsLock =
                lockFor(request.sharingLabels, m.sharingLabels, request.sharingLabelsLock, m.sharingLabelsLock),
            links = request.links.or(m.links, cleared = emptyList()),
            linksLock = lockFor(request.links, m.links, request.linksLock, m.linksLock),
            alternateTitles = request.alternateTitles.or(m.alternateTitles, cleared = emptyList()),
            alternateTitlesLock =
                lockFor(request.alternateTitles, m.alternateTitles, request.alternateTitlesLock, m.alternateTitlesLock),
        )
        seriesMetadataRepository.save(updated)
        komgaEvents.emit(KomgaEvent.SeriesChanged(series.id, series.libraryId))
    }
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import snd.komelia.finder.DetailsStatus
import snd.komelia.finder.FinderSource
import snd.komelia.finder.SeriesDetails
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komga.client.common.KomgaReadingDirection
import snd.komga.client.common.KomgaWebLink
import snd.komga.client.common.PatchValue
import snd.komga.client.series.KomgaAlternativeTitle
import snd.komga.client.series.KomgaSeriesMetadata
import snd.komga.client.series.KomgaSeriesMetadataUpdateRequest
import snd.komga.client.series.KomgaSeriesStatus

/**
 * One line of the comparison: what the series has now, what was found, and whether to take it. Ticked by default
 * only where the series has nothing yet (nothing the user wrote is replaced unless they tick it); links always
 * gain the source's page. A field locked in Komga is shown as kept and can't be ticked.
 */
data class FieldChoice(
    val field: Field,
    val current: String,
    val found: String,
    val ticked: Boolean,
    val locked: Boolean,
) {
    enum class Field {
        TITLE, ALTERNATIVE_TITLES, SUMMARY, STATUS, PUBLISHER, GENRES, TAGS, TOTAL_BOOK_COUNT, READING_DIRECTION,
        LINK, COVER,
    }

    val same: Boolean get() = current == found

    companion object {
        /**
         * The fields worth showing for [details]: those the source has a value for. With [collectedBooks] (the
         * series' books are collected editions) ComicVine's issue count isn't offered as the total: it counts single
         * issues, not these books (Blade Runner 2019's 12 issues in 3 volumes would read "3 of 12").
         */
        fun compare(series: KomeliaSeries, details: SeriesDetails, collectedBooks: Boolean = false): List<FieldChoice> {
            val m = series.metadata
            val list = mutableListOf<FieldChoice>()
            fun add(field: Field, current: String, found: String?, locked: Boolean) {
                if (found.isNullOrBlank()) return
                list += FieldChoice(field, current, found, ticked = current.isBlank() && !locked, locked = locked)
            }
            add(Field.TITLE, m.title, details.title, m.titleLock)
            val newTitles = newAlternativeTitles(series, details)
            if (newTitles.isNotEmpty()) list += FieldChoice(
                Field.ALTERNATIVE_TITLES, m.alternateTitles.joinToString(", ") { it.title },
                newTitles.joinToString(", "), ticked = false, locked = m.alternateTitlesLock,
            )
            add(Field.SUMMARY, m.summary, details.summary, m.summaryLock)
            add(Field.STATUS, statusOf(m.status), details.status?.let { statusOf(it.toKomga()) }, m.statusLock)
            add(Field.PUBLISHER, m.publisher, details.publisher, m.publisherLock)
            add(Field.GENRES, m.genres.sorted().joinToString(", "), details.genres.joinToString(", "), m.genresLock)
            add(Field.TAGS, m.tags.sorted().joinToString(", "), details.tags.joinToString(", "), m.tagsLock)
            val countsIssues = details.series.source == FinderSource.COMICVINE
            if (!(collectedBooks && countsIssues)) add(
                Field.TOTAL_BOOK_COUNT, m.totalBookCount?.toString() ?: "", details.totalCount?.toString(),
                m.totalBookCountLock,
            )
            readingDirectionChoice(series, details)?.let { list += it }
            linkChoice(series, details)?.let { list += it }
            details.coverUrl?.let { list += FieldChoice(Field.COVER, "", it, ticked = false, locked = false) }
            return list
        }

        // only offered over the default (left to right), which most series have without anyone choosing it
        private fun readingDirectionChoice(series: KomeliaSeries, details: SeriesDetails): FieldChoice? {
            val m = series.metadata
            val found = details.readingDirection ?: return null
            val current = m.readingDirection?.name ?: ""
            if (current == found) return null
            val isDefault = m.readingDirection == null || m.readingDirection == KomgaReadingDirection.LEFT_TO_RIGHT
            return FieldChoice(
                Field.READING_DIRECTION, current, found,
                ticked = !m.readingDirectionLock && isDefault, locked = m.readingDirectionLock,
            )
        }

        private fun linkChoice(series: KomeliaSeries, details: SeriesDetails): FieldChoice? {
            val m = series.metadata
            val url = details.series.url ?: return null
            if (m.links.any { it.url == url }) return null
            return FieldChoice(
                Field.LINK, m.links.joinToString(", ") { it.label }, url, ticked = !m.linksLock, locked = m.linksLock,
            )
        }

        /**
         * The series with the locks Find details set itself taken off ([fields], by their names in the copies), so a
         * later Find details save can replace those fields too (unticked to start); locks the user set stay.
         */
        fun withoutOwnLocks(series: KomeliaSeries, fields: Set<String>): KomeliaSeries {
            if (fields.isEmpty()) return series
            val m = series.metadata
            return series.copy(
                metadata = m.copy(
                    titleLock = m.titleLock && "title" !in fields,
                    summaryLock = m.summaryLock && "summary" !in fields,
                    statusLock = m.statusLock && "status" !in fields,
                    readingDirectionLock = m.readingDirectionLock && "readingDirection" !in fields,
                    publisherLock = m.publisherLock && "publisher" !in fields,
                    genresLock = m.genresLock && "genres" !in fields,
                    tagsLock = m.tagsLock && "tags" !in fields,
                    totalBookCountLock = m.totalBookCountLock && "totalBookCount" !in fields,
                    alternateTitlesLock = m.alternateTitlesLock && "alternateTitles" !in fields,
                    linksLock = m.linksLock && "links" !in fields,
                ),
            )
        }

        /** The source's other titles the series doesn't have yet. */
        fun newAlternativeTitles(series: KomeliaSeries, details: SeriesDetails): List<String> {
            val m = series.metadata
            return details.alternativeTitles.filter { t -> m.alternateTitles.none { it.title == t } && t != m.title }
        }

        /**
         * The edit for the [ticked] fields: each takes the found value; other titles and the link are added to what
         * the series has (labelled with the source's name). The cover isn't part of it (it's saved on its own).
         */
        fun request(
            series: KomeliaSeries,
            details: SeriesDetails,
            ticked: Set<Field>,
        ): KomgaSeriesMetadataUpdateRequest {
            val m = series.metadata
            val sourceName = details.series.source.displayName
            fun <T> pick(field: Field, value: T?): PatchValue<T> =
                if (field in ticked && value != null) PatchValue.Some(value) else PatchValue.Unset
            return KomgaSeriesMetadataUpdateRequest(
                title = pick(Field.TITLE, details.title),
                summary = pick(Field.SUMMARY, details.summary),
                status = pick(Field.STATUS, details.status?.toKomga()),
                publisher = pick(Field.PUBLISHER, details.publisher),
                genres = pick(Field.GENRES, details.genres),
                tags = pick(Field.TAGS, details.tags),
                totalBookCount = pick(Field.TOTAL_BOOK_COUNT, details.totalCount),
                readingDirection = pick(
                    Field.READING_DIRECTION,
                    details.readingDirection?.let { d -> KomgaReadingDirection.entries.firstOrNull { it.name == d } },
                ),
                alternateTitles = pick(
                    Field.ALTERNATIVE_TITLES,
                    m.alternateTitles +
                        newAlternativeTitles(series, details).map { KomgaAlternativeTitle(sourceName, it) },
                ),
                links = pick(Field.LINK, details.series.url?.let { m.links + KomgaWebLink(sourceName, it) }),
            )
        }

        /** The series' details as they'd be with the [ticked] fields taken: what the page shows behind the sheet. */
        fun preview(series: KomeliaSeries, details: SeriesDetails, ticked: Set<Field>): KomgaSeriesMetadata {
            val m = series.metadata
            val r = request(series, details, ticked)
            fun <T> PatchValue<T>.or(current: T): T = if (this is PatchValue.Some) value else current
            return m.copy(
                title = r.title.or(m.title),
                summary = r.summary.or(m.summary),
                status = r.status.or(m.status),
                publisher = r.publisher.or(m.publisher),
                genres = r.genres.or(m.genres),
                tags = r.tags.or(m.tags),
                totalBookCount = (r.totalBookCount as? PatchValue.Some)?.value ?: m.totalBookCount,
                readingDirection = (r.readingDirection as? PatchValue.Some)?.value ?: m.readingDirection,
                alternateTitles = r.alternateTitles.or(m.alternateTitles),
                links = r.links.or(m.links),
            )
        }

        private fun statusOf(s: KomgaSeriesStatus?) = s?.name ?: ""

        private fun DetailsStatus.toKomga() = when (this) {
            DetailsStatus.ONGOING -> KomgaSeriesStatus.ONGOING
            DetailsStatus.ENDED -> KomgaSeriesStatus.ENDED
            DetailsStatus.HIATUS -> KomgaSeriesStatus.HIATUS
            DetailsStatus.ABANDONED -> KomgaSeriesStatus.ABANDONED
        }
    }
}

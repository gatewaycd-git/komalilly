// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import snd.komelia.finder.DetailsStatus
import snd.komelia.finder.SeriesDetails
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komga.client.common.KomgaReadingDirection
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
        /** The fields worth showing for [details]: those the source has a value for. */
        fun compare(series: KomeliaSeries, details: SeriesDetails): List<FieldChoice> {
            val m = series.metadata
            val list = mutableListOf<FieldChoice>()
            fun add(field: Field, current: String, found: String?, locked: Boolean) {
                if (found.isNullOrBlank()) return
                list += FieldChoice(field, current, found, ticked = current.isBlank() && !locked, locked = locked)
            }
            add(Field.TITLE, m.title, details.title, m.titleLock)
            val newTitles = details.alternativeTitles
                .filter { t -> m.alternateTitles.none { it.title == t } && t != m.title }
            if (newTitles.isNotEmpty()) list += FieldChoice(
                Field.ALTERNATIVE_TITLES, m.alternateTitles.joinToString(", ") { it.title },
                newTitles.joinToString(", "), ticked = false, locked = m.alternateTitlesLock,
            )
            add(Field.SUMMARY, m.summary, details.summary, m.summaryLock)
            add(Field.STATUS, statusOf(m.status), details.status?.let { statusOf(it.toKomga()) }, m.statusLock)
            add(Field.PUBLISHER, m.publisher, details.publisher, m.publisherLock)
            add(Field.GENRES, m.genres.sorted().joinToString(", "), details.genres.joinToString(", "), m.genresLock)
            add(Field.TAGS, m.tags.sorted().joinToString(", "), details.tags.joinToString(", "), m.tagsLock)
            add(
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

        private fun statusOf(s: KomgaSeriesStatus?) = s?.name ?: ""

        private fun DetailsStatus.toKomga() = when (this) {
            DetailsStatus.ONGOING -> KomgaSeriesStatus.ONGOING
            DetailsStatus.ENDED -> KomgaSeriesStatus.ENDED
            DetailsStatus.HIATUS -> KomgaSeriesStatus.HIATUS
            DetailsStatus.ABANDONED -> KomgaSeriesStatus.ABANDONED
        }
    }
}

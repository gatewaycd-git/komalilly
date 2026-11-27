// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import kotlinx.coroutines.CancellationException
import snd.komelia.finder.SeriesClues
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaReadingDirection
import snd.komga.client.search.allOfBooks

/**
 * What the app knows about a series before searching: its names, links (its own and the first book's, where
 * ComicTagger puts a ComicVine address), year, book count, publisher, writers, and whether it reads like manga or
 * its books are EPUBs. Shared by the series sheet and the library run.
 */
suspend fun seriesCluesOf(series: KomeliaSeries, bookApi: KomgaBookApi): SeriesClues {
    val firstBook = try {
        bookApi.getBookList(
            allOfBooks { seriesId { isEqualTo(series.id) } },
            pageRequest = KomgaPageRequest(size = 1),
        ).content.firstOrNull()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null // the clues just have one fewer
    }
    val m = series.metadata
    return SeriesClues(
        names = (snd.komelia.finder.SeriesNames.searchNames(m.title, series.name, series.url) +
            m.alternateTitles.map { it.title }).filter { it.isNotBlank() }.distinct(),
        links = m.links.map { it.url } + firstBook?.metadata?.links.orEmpty().map { it.url },
        year = series.booksMetadata.releaseDate?.year,
        bookCount = series.booksCount,
        publisher = m.publisher.ifBlank { null },
        writers = series.booksMetadata.authors.filter { it.role.equals("writer", true) }.map { it.name },
        kind = when (m.readingDirection) {
            KomgaReadingDirection.RIGHT_TO_LEFT, KomgaReadingDirection.WEBTOON -> SeriesClues.Kind.MANGA
            else -> SeriesClues.Kind.UNKNOWN
        },
        novels = firstBook?.media?.mediaType?.contains("epub") == true,
    )
}

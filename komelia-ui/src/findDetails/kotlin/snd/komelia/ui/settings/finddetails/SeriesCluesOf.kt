// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import kotlinx.coroutines.CancellationException
import snd.komelia.finder.BookClues
import snd.komelia.finder.BookMatching
import snd.komelia.finder.SeriesClues
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaReadingDirection
import snd.komga.client.search.allOfBooks

/**
 * What the app knows about a series before searching: its names, links (its own and the first book's, where
 * ComicTagger puts a ComicVine address), year, book count, publisher, writers, and whether it reads like manga or
 * its books are EPUBs or collected editions. Shared by the series sheet and the library run.
 */
suspend fun seriesCluesOf(series: KomeliaSeries, bookApi: KomgaBookApi): SeriesClues {
    val books = try {
        bookApi.getBookList(
            allOfBooks { seriesId { isEqualTo(series.id) } },
            pageRequest = KomgaPageRequest(size = MAX_CLUE_BOOKS),
        ).content
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList() // the clues just have fewer
    }
    val firstBook = books.firstOrNull()
    val bookClues = books.map { book ->
        val m = book.metadata
        BookClues(book.id.value, m.number, m.title, m.releaseDate?.year, book.media.pagesCount)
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
        collectedBooks = BookMatching.looksCollected(bookClues),
    )
}

/** Enough books to tell whether they're collected editions, in one request. */
private const val MAX_CLUE_BOOKS = 200

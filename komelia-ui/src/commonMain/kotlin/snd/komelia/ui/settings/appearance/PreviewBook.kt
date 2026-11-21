// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.appearance

import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komga.client.book.KomgaReadStatus
import snd.komga.client.book.KomgaBookId
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.allOfSeries

/**
 * The book the settings previews show (Appearance's reading example), so they all match: the last book opened in a
 * reader ([lastOpenedBookId], user 2026-11-19: opened counts, not only a turned page), else the last book read (in
 * progress or finished, most recent first); with nothing read, the first book of the alphabetically first series.
 * Null when there's no server or library to ask.
 */
suspend fun loadPreviewBook(
    bookApi: KomgaBookApi,
    seriesApi: KomgaSeriesApi,
    lastOpenedBookId: String? = null,
): KomeliaBook? {
    val lastOpened = lastOpenedBookId?.let { id -> runCatching { bookApi.getOne(KomgaBookId(id)) }.getOrNull() }
    return lastOpened ?: loadLastReadOrFirstBook(bookApi, seriesApi)
}

private suspend fun loadLastReadOrFirstBook(bookApi: KomgaBookApi, seriesApi: KomgaSeriesApi): KomeliaBook? {
    val lastRead = runCatching {
        bookApi.getBookList(
            conditionBuilder = allOfBooks {
                anyOf {
                    readStatus { isEqualTo(KomgaReadStatus.IN_PROGRESS) }
                    readStatus { isEqualTo(KomgaReadStatus.READ) }
                }
            },
            fullTextSearch = null,
            pageRequest = KomgaPageRequest(size = 1, sort = KomgaSort.KomgaBooksSort.byReadDateDesc()),
        ).content.firstOrNull()
    }.getOrNull()
    if (lastRead != null) return lastRead

    return runCatching {
        val firstSeries = seriesApi.getSeriesList(
            conditionBuilder = allOfSeries { },
            fulltextSearch = null,
            pageRequest = KomgaPageRequest(size = 1, sort = KomgaSort.KomgaSeriesSort.byTitleAsc()),
        ).content.firstOrNull() ?: return@runCatching null
        bookApi.getBookList(
            conditionBuilder = allOfBooks { seriesId { isEqualTo(firstSeries.id) } },
            fullTextSearch = null,
            pageRequest = KomgaPageRequest(size = 1, sort = KomgaSort.KomgaBooksSort.byNumberAsc()),
        ).content.firstOrNull()
    }.getOrNull()
}

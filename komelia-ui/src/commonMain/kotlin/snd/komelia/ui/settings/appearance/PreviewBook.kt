// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.appearance

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlin.coroutines.cancellation.CancellationException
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
    val lastOpened = lastOpenedBookId?.let { id -> orNull { bookApi.getOne(KomgaBookId(id)) } }
    return lastOpened ?: loadLastReadOrFirstBook(bookApi, seriesApi)
}

private suspend fun loadLastReadOrFirstBook(bookApi: KomgaBookApi, seriesApi: KomgaSeriesApi): KomeliaBook? {
    val lastRead = orNull {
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
    }
    if (lastRead != null) return lastRead

    return orNull {
        val firstSeries = seriesApi.getSeriesList(
            conditionBuilder = allOfSeries { },
            fulltextSearch = null,
            pageRequest = KomgaPageRequest(size = 1, sort = KomgaSort.KomgaSeriesSort.byTitleAsc()),
        ).content.firstOrNull() ?: return@orNull null
        bookApi.getBookList(
            conditionBuilder = allOfBooks { seriesId { isEqualTo(firstSeries.id) } },
            fullTextSearch = null,
            pageRequest = KomgaPageRequest(size = 1, sort = KomgaSort.KomgaBooksSort.byNumberAsc()),
        ).content.firstOrNull()
    }
}

/**
 * fork: [block]'s value, or null when it fails. Not runCatching: that also swallowed the cancellation (leaving the
 * page, or the time limit), and the requests after it were still made.
 */
internal inline fun <T> orNull(block: () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    previewLogger.info { "Preview content not loaded: ${e.message}" }
    null
}

private val previewLogger = KotlinLogging.logger("snd.komelia.ui.settings.appearance.PreviewBook")

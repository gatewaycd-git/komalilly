// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import snd.komga.client.KomgaClientFactory
import snd.komga.client.book.KomgaBook
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
import snd.komga.client.common.KomgaSort.KomgaBooksSort
import snd.komga.client.common.KomgaSort.KomgaSeriesSort
import snd.komga.client.common.Page
import snd.komga.client.series.KomgaSeries
import snd.komga.client.series.KomgaSeriesSearch
import snd.komga.client.sse.KomgaEvent
import kotlin.time.Instant

/**
 * fork (12 Dec): what changed on Komga while its live events couldn't be heard: the app was in the background, or the
 * connection was lost. Komga doesn't repeat events, so the screens went on showing what they had until something else
 * made them load again.
 *
 * Asks for the newest item of three lists (books and series by when they changed, books by when they were read) and
 * looks further only when that is a newer one than the last time. The times compared are all Komga's, so a clock that
 * is off on the device doesn't matter.
 */
class MissedChanges(
    books: suspend (KomgaPageRequest) -> Page<KomgaBook>,
    series: suspend (KomgaPageRequest) -> Page<KomgaSeries>,
) {
    constructor(clients: KomgaClientFactory) : this(
        books = { clients.bookClient().getBookList(KomgaBookSearch(null, null), it) },
        series = { clients.seriesClient().getSeriesList(KomgaSeriesSearch(null, null), it) },
    )

    private val mutex = Mutex()
    private val lists = listOf(
        Newest(KomgaBooksSort.byLastModifiedDateDesc(), books, { it.lastModified }, ::changed),
        Newest(
            KomgaBooksSort(listOf(KomgaSort.Order("readProgress.lastModified", KomgaSort.Direction.DESC))),
            books, { it.readProgress?.lastModified }, ::changed,
        ),
        Newest(KomgaSeriesSort.byLastModifiedDateDesc(), series, { it.lastModified }) {
            KomgaEvent.SeriesChanged(it.id, it.libraryId)
        },
    )

    /** Notes how things are now; only what changes after it is told by [look]. */
    suspend fun remember() = mutex.withLock { lists.forEach { it.remember() } }

    /** What changed since the last look, as the events Komga would have sent; the newest [AT_MOST] of each list. */
    suspend fun look(): List<KomgaEvent> = mutex.withLock { lists.flatMap { it.look() }.distinct() }

    private fun changed(book: KomgaBook): KomgaEvent = KomgaEvent.BookChanged(book.id, book.seriesId, book.libraryId)

    private class Newest<T>(
        private val sort: KomgaSort,
        private val fetch: suspend (KomgaPageRequest) -> Page<T>,
        private val changedAt: (T) -> Instant?,
        private val event: (T) -> KomgaEvent,
    ) {
        private var known: Instant? = null

        suspend fun remember() {
            known = newest()
        }

        suspend fun look(): List<KomgaEvent> {
            val since = known
            val newest = newest()
            if (since == null) {
                // never noted (Komga couldn't be asked then): there is nothing to compare with
                known = newest
                return emptyList()
            }
            if (newest <= since) return emptyList()
            val changed = fetch(KomgaPageRequest(pageIndex = 0, size = AT_MOST, sort = sort)).content
                .takeWhile { item -> changedAt(item)?.let { it > since } == true }
            known = newest
            return changed.map(event)
        }

        /** When the newest item changed; long ago when there is none (nothing read yet). */
        private suspend fun newest(): Instant =
            fetch(KomgaPageRequest(pageIndex = 0, size = 1, sort = sort)).content.firstOrNull()?.let(changedAt)
                ?: Instant.DISTANT_PAST
    }

    private companion object {
        const val AT_MOST = 50
    }
}

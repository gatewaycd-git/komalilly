// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komga.client.common.KomgaPageRequest
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds

/**
 * The same question gets the same answer with and without the network: a real Komga and the downloaded copy of its
 * books are asked everything in [SearchQuestions]. Runs only with a throwaway server given that can read books put in a
 * folder here (see [LiveKomga]).
 */
class SameAnswersLiveTest {
    private val live = LiveKomga.given()
    private val env get() = live!!.env
    private lateinit var komga: SearchQuestions
    private lateinit var offline: SearchQuestions

    @BeforeTest
    fun downloadEverything() = runBlocking {
        if (live == null) return@runBlocking
        komga = SearchQuestions(
            live.api,
            comics = live.library("Comics") { SearchQuestions.write(it, SearchQuestions.COMICS) },
            shorts = live.library("Shorts") { SearchQuestions.write(it, SearchQuestions.SHORTS) },
        )
        live.eventually("Komga has read the books") {
            komga.books().content.count { it.media.pagesCount > 0 } == SearchQuestions.COMICS.size + 2
        }
        komga.fillInTheDetails(apart = 1.1.seconds)
        live.signIn()
        for (book in komga.books().content) {
            val end = env.offline.downloadService.downloadBook(book.id).toList().last()
            assertIs<DownloadEvent.BookDownloadCompleted>(end, "${book.name} is downloaded")
        }
        offline = SearchQuestions(env.offline.komgaApi, komga.comics, komga.shorts)
    }

    @AfterTest
    fun cleanup() {
        live?.close()
    }

    /** Asks both, and says every question they answer differently. */
    private suspend fun <A> same(questions: Iterable<String>, ask: suspend SearchQuestions.(String) -> A) {
        val wrong = questions.mapNotNull { question ->
            // an error is a wrong answer, from either side
            val online = runCatching { komga.ask(question) }.getOrElse { "an error, $it" }
            val here = runCatching { offline.ask(question) }.getOrElse { "an error too, $it" }
            if (online == here) null else "$question: Komga says $online, offline it is $here"
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test
    fun filters() = runBlocking {
        if (live == null) return@runBlocking
        same(komga.aboutSeries().map { it.first } - SearchQuestions.CANNOT_BE_SENT) { what ->
            series(aboutSeries().first { it.first == what }.second).let { page ->
                page.content.map { it.name }.sorted() to page.totalElements
            }
        }
        same(komga.aboutBooks().map { it.first } - SearchQuestions.CANNOT_BE_SENT) { what ->
            books(aboutBooks().first { it.first == what }.second).let { page ->
                page.content.map { it.name }.sorted() to page.totalElements
            }
        }
    }

    @Test
    fun ordersAndPages() = runBlocking {
        if (live == null) return@runBlocking
        same(komga.seriesOrders.keys) { order ->
            series(page = KomgaPageRequest(unpaged = true, sort = seriesOrders.getValue(order))).content.map { it.name }
        }
        same(komga.bookOrders.keys) { order ->
            books(page = KomgaPageRequest(unpaged = true, sort = bookOrders.getValue(order))).content.map { it.name }
        }
        same(listOf("0", "1", "2", "3")) { page ->
            val request = KomgaPageRequest(pageIndex = page.toInt(), size = 4, sort = bookOrders.getValue("title"))
            with(books(page = request)) {
                listOf(content.map { it.name }, totalElements, totalPages, first, last, empty)
            }
        }
    }

    @Test
    fun theFiltersListsAndWhatIsKnownOfEachBook() = runBlocking {
        if (live == null) return@runBlocking
        same(komga.lists().keys) { list -> lists().getValue(list) }
        same(komga.series().content.map { it.name }) { name ->
            val series = series(name)
            listOf(
                series.metadata.title, series.metadata.titleSort, series.metadata.status, series.metadata.summary,
                series.metadata.genres.sorted(), series.metadata.tags.sorted(), series.metadata.totalBookCount,
                series.booksCount, series.booksReadCount, series.booksUnreadCount, series.booksInProgressCount,
                series.booksMetadata.releaseDate, series.booksMetadata.tags.sorted(),
                series.booksMetadata.authors.map { it.toString() }.sorted(),
            )
        }
        same(komga.books().content.map { it.name }) { name ->
            val book = book(name)
            listOf(
                book.metadata.title, book.metadata.number, book.metadata.numberSort, book.metadata.releaseDate,
                book.metadata.authors, book.metadata.tags.sorted(), book.number, book.seriesTitle, book.sizeBytes,
                book.media.status, book.media.mediaProfile, book.media.pagesCount,
                book.readProgress?.let { it.page to it.completed },
            )
        }
    }
}

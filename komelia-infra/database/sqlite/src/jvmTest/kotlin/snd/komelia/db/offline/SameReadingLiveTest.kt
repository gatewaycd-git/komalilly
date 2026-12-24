// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.komga.api.KomgaApi
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.book.R2Device
import snd.komga.client.book.R2Progression
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.allOfSeries
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Reading and marking do the same with and without the network: every step is done on a real Komga and on the
 * downloaded copy, and what each says of its books and series is compared after it. See [SameAnswersLiveTest].
 */
class SameReadingLiveTest {
    private val live = LiveKomga.given()
    private val all = KomgaPageRequest(unpaged = true)

    @AfterTest
    fun cleanup() {
        live?.close()
    }

    private inner class Side(private val api: KomgaApi, private val library: KomgaLibraryId) {
        suspend fun books() =
            api.bookApi.getBookList(allOfBooks { library { isEqualTo(library) } }, null, all).content
                .associateBy { it.name }

        suspend fun series() =
            api.seriesApi.getSeriesList(allOfSeries { library { isEqualTo(library) } }, null, all).content
                .associateBy { it.name }

        suspend fun book(name: String) = books().getValue(name).id
        suspend fun page(book: String, page: Int) =
            api.bookApi.markReadProgress(book(book), KomgaBookReadProgressUpdateRequest(page = page))

        suspend fun finish(book: String) =
            api.bookApi.markReadProgress(book(book), KomgaBookReadProgressUpdateRequest(completed = true))

        suspend fun forget(book: String) = api.bookApi.deleteReadProgress(book(book))
        suspend fun readAll(series: String) = api.seriesApi.markAsRead(series().getValue(series).id)
        suspend fun unreadAll(series: String) = api.seriesApi.markAsUnread(series().getValue(series).id)

        suspend fun places(book: String) = api.bookApi.getReadiumPositions(book(book)).positions

        suspend fun goTo(book: String, position: Int, secondsLater: Int) = api.bookApi.updateReadiumProgression(
            book(book), R2Progression(BEGUN + secondsLater.seconds, R2Device("a", "A reader"), places(book)[position])
        )

        /** All that lists and pages show of what was read. */
        suspend fun says(): List<Any?> {
            val books = books().toSortedMap().map { (name, book) ->
                val read = book.readProgress?.let { "page ${it.page}, finished: ${it.completed}" }
                "$name (${book.media.pagesCount} pages): $read"
            }
            val series = series().toSortedMap().map { (name, series) ->
                "$name: ${series.booksReadCount} read, ${series.booksInProgressCount} begun, " +
                    "${series.booksUnreadCount} unread"
            }
            val next = api.bookApi.getBooksOnDeck(listOf(library), all).content.map { "next: ${it.name}" }
            val place = api.bookApi.getReadiumProgression(book("Alice"))?.let { "${it.device} ${it.locator}" }
            return books + series + next + place
        }
    }

    @Test
    fun everyStepLeavesTheSame() = runBlocking {
        if (live == null) return@runBlocking
        val library = live.library("Reading") { folder ->
            SearchQuestions.write(folder, listOf("Bone/Bone 01.cbz", "Bone/Bone 02.cbz", "Bone/Bone 03.cbz"))
            TestBooks.epub(folder.resolve("Alice/Alice.epub"))
        }
        val komga = Side(live.api, library)
        live.eventually("Komga has read the books") { komga.books().values.count { it.media.pagesCount > 0 } == 4 }
        live.signIn()
        for (book in komga.books().values) {
            val end = live.env.offline.downloadService.downloadBook(book.id).toList().last()
            assertIs<DownloadEvent.BookDownloadCompleted>(end, "${book.name} is downloaded")
        }
        val offline = Side(live.env.offline.komgaApi, library)
        val steps = listOf<Pair<String, suspend Side.() -> Unit>>(
            "nothing read" to {},
            "a page of the first" to { page("Bone 01", 1) },
            "its last page" to { page("Bone 01", books().getValue("Bone 01").media.pagesCount) },
            "the second finished" to { finish("Bone 02") },
            "the first not read after all" to { forget("Bone 01") },
            "the whole series read" to { readAll("Bone") },
            "and not read" to { unreadAll("Bone") },
            "a place in the text" to { goTo("Alice", 0, secondsLater = 0) },
            "its end" to { goTo("Alice", places("Alice").lastIndex, secondsLater = 60) },
            "the text finished" to { finish("Alice") },
            "the text not read" to { forget("Alice") },
            "its series read" to { readAll("Alice") },
        )

        val wrong = steps.mapNotNull { (what, step) ->
            val there = runCatching { komga.step(); komga.says() }.getOrElse { listOf("an error, $it") }
            val here = runCatching { offline.step(); offline.says() }.getOrElse { listOf("an error too, $it") }
            if (there == here) null
            else "$what: Komga says ${there - here.toSet()}, offline it is ${here - there.toSet()}"
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    private companion object {
        val BEGUN = Instant.parse("2026-12-01T10:00:00Z")
    }
}

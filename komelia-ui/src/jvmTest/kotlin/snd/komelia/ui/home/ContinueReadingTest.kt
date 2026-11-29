// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.home

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.fake
import snd.komelia.ui.suspending
import snd.komga.client.book.KomgaBook
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.Page
import snd.komga.client.common.Pageable
import snd.komga.client.common.Sort
import snd.komga.client.series.KomgaSeriesId
import kotlin.test.Test
import kotlin.test.assertEquals

/** Home's Continue reading card asks for the books it shows, not for the whole series. */
class ContinueReadingTest {
    private var asked: KomgaPageRequest? = null

    /** A server with these books that answers a page of those from [number] on, as Komga does for "greater than". */
    private fun server(number: Float, vararg numbers: Float) = fake<KomgaBookApi> { _, args ->
        val request = args.filterIsInstance<KomgaPageRequest>().single().also { asked = it }
        val found = numbers.filter { it >= number }.sorted().take(checkNotNull(request.size)).map { book(it) }
        suspending(args) { page(found) }
    }

    private fun upNext(number: Float, vararg numbers: Float) = runBlocking {
        server(number, *numbers).upNextAfter(KomgaSeriesId("s1"), number, count = 3).map { it.metadata.numberSort }
    }

    @Test
    fun `the three after it, without the book itself`() {
        assertEquals(listOf(3f, 4f, 5f), upNext(2f, 1f, 2f, 3f, 4f, 5f, 6f))
        assertEquals(4, asked?.size, "no more than needed")
    }

    @Test
    fun `fewer at the end, none after the last`() {
        assertEquals(listOf(6f), upNext(5f, 4f, 5f, 6f))
        assertEquals(emptyList(), upNext(6f, 4f, 5f, 6f))
    }

    @Test
    fun `half numbers`() = assertEquals(listOf(2.5f, 3f, 4f), upNext(2f, 2f, 2.5f, 3f, 4f, 5f))

    private fun book(number: Float) = KomeliaBook(
        Json { ignoreUnknownKeys = true }.decodeFromString<KomgaBook>(
            """
            {"id":"b$number","seriesId":"s1","seriesTitle":"Saga","libraryId":"l1","name":"$number","url":"/$number.cbz",
            "number":1,"created":"$DATE","lastModified":"$DATE","fileLastModified":"$DATE","sizeBytes":1,"size":"1 B",
            "media":{"status":"READY","mediaType":"application/zip","pagesCount":10,"comment":"",
            "epubDivinaCompatible":false,"epubIsKepub":false,"mediaProfile":"DIVINA"},
            "metadata":{"title":"$number","titleLock":false,"summary":"","summaryLock":false,"number":"$number",
            "numberLock":false,"numberSort":$number,"numberSortLock":false,"releaseDate":null,"releaseDateLock":false,
            "authors":[],"authorsLock":false,"tags":[],"tagsLock":false,"isbn":"","isbnLock":false,"links":[],
            "linksLock":false,"created":"$DATE","lastModified":"$DATE"},
            "readProgress":null,"deleted":false,"fileHash":"","oneshot":false}
            """
        ),
        localFileLastModified = null,
        remoteFileUnavailable = false,
    )

    private fun page(books: List<KomeliaBook>): Page<KomeliaBook> {
        val sort = Sort(sorted = true, unsorted = false, empty = false)
        return Page(
            content = books,
            pageable = Pageable(sort, pageNumber = 0, pageSize = 4, offset = 0, paged = true, unpaged = false),
            totalElements = books.size, totalPages = 1, last = true, number = 0, sort = sort, first = true,
            numberOfElements = books.size, size = 4, empty = books.isEmpty(),
        )
    }

    private companion object {
        const val DATE = "2026-11-27T08:00:00Z"
    }
}

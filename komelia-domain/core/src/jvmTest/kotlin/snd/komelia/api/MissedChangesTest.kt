// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import snd.komga.client.book.KomgaBook
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.Page
import snd.komga.client.common.Pageable
import snd.komga.client.common.Sort
import snd.komga.client.series.KomgaSeries
import snd.komga.client.sse.KomgaEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant

class MissedChangesTest {
    private val json = Json { ignoreUnknownKeys = true }

    /** Book id to when it changed and when it was read, as minutes of one hour. */
    private val books = mutableMapOf("b1" to (1 to null as Int?), "b2" to (2 to 5))
    private val asked = mutableListOf<Int>()
    private var fails = false

    private val missed = MissedChanges(
        books = { request ->
            if (fails) error("no connection")
            asked += request.size ?: 0
            val byRead = request.sort?.orders.orEmpty().any { "readProgress" in it.property }
            val sorted = books.entries.sortedByDescending { (_, at) -> (if (byRead) at.second else at.first) ?: -1 }
            page(sorted.take(request.size ?: 0).map { (id, at) -> book(id, at.first, at.second) })
        },
        series = { page(emptyList<KomgaSeries>()) },
    )

    private suspend fun changed() = missed.look().map { (it as KomgaEvent.BookChanged).bookId.value }

    @Test
    fun `nothing new costs one small request a list`() = runTest {
        missed.remember()
        asked.clear()
        assertEquals(emptyList(), changed())
        assertEquals(listOf(1, 1), asked)
    }

    @Test
    fun `what changed or was read is told once`() = runTest {
        missed.remember()
        books["b1"] = 1 to 9
        books["b3"] = 7 to null
        assertEquals(setOf("b1", "b3"), changed().toSet())
        assertEquals(emptyList(), changed())
    }

    @Test
    fun `without a connection what changed is told the next time`() = runTest {
        missed.remember()
        books["b3"] = 7 to null
        fails = true
        assertFailsWith<IllegalStateException> { missed.look() }
        fails = false
        assertEquals(listOf("b3"), changed())
    }

    @Test
    fun `with nothing to compare with, nothing is told`() = runTest {
        assertEquals(emptyList(), changed())
        books["b3"] = 7 to null
        assertEquals(listOf("b3"), changed())
    }

    private fun at(minute: Int) = Instant.parse("2026-01-01T00:00:00Z").toString()
        .replace("00:00Z", "${minute.toString().padStart(2, '0')}:00Z")

    private fun book(id: String, changed: Int, read: Int?): KomgaBook {
        val progress = read?.let {
            """{"page":1,"completed":false,"readDate":"${at(it)}","created":"${at(it)}","lastModified":"${at(it)}",
            "deviceId":"","deviceName":""}"""
        }
        return json.decodeFromString(
            """
            {"id":"$id","seriesId":"s","seriesTitle":"s","libraryId":"l","name":"$id","url":"/$id","number":1,
            "created":"${at(0)}","lastModified":"${at(changed)}","fileLastModified":"${at(0)}","sizeBytes":1,
            "size":"1 B","media":{"status":"READY","mediaType":"application/zip","pagesCount":1,"comment":"",
            "epubDivinaCompatible":false,"epubIsKepub":false,"mediaProfile":"DIVINA"},
            "metadata":{"title":"$id","titleLock":false,"summary":"","summaryLock":false,"number":"1",
            "numberLock":false,"numberSort":1,"numberSortLock":false,"releaseDate":null,"releaseDateLock":false,
            "authors":[],"authorsLock":false,"tags":[],"tagsLock":false,"isbn":"","isbnLock":false,"links":[],
            "linksLock":false,"created":"${at(0)}","lastModified":"${at(0)}"},
            "readProgress":${progress ?: "null"},"deleted":false,"fileHash":"","oneshot":false}
            """
        )
    }

    private fun <T> page(items: List<T>): Page<T> {
        val sort = Sort(sorted = true, unsorted = false, empty = false)
        return Page(
            content = items,
            pageable = Pageable(sort, pageNumber = 0, pageSize = items.size, offset = 0, paged = true, unpaged = false),
            totalElements = items.size, totalPages = 1, last = true, number = 0, sort = sort, first = true,
            numberOfElements = items.size, size = items.size, empty = items.isEmpty(),
        )
    }
}

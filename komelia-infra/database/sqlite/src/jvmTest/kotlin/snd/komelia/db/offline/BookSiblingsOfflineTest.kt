// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.runBlocking
import snd.komga.client.book.KomgaBookId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** What the device's data answers about a book: the books beside it, and its format. Both were wrong in Komelia. */
class BookSiblingsOfflineTest {
    private val env = OfflineTestEnvironment()
    private val komga = env.komga

    @AfterTest
    fun cleanup() = env.close()

    private fun withBooks(vararg numbers: Int, check: suspend (userBooks: Books) -> Unit) = runBlocking {
        val saga = komga.series("ser1", komga.library("lib1", "Comics"), "Saga")
        numbers.forEach { komga.book("b$it", saga, it) }
        val user = env.clients.userClient().getMe()
        checkNotNull(env.offline.komgaCopySync).syncIfNeeded(user)
        val repository = env.repositories.bookDtoRepository
        check(object : Books {
            override suspend fun previous(number: Int) =
                repository.findPreviousInSeriesOrNull(KomgaBookId("b$number"), user.id)?.id?.value

            override suspend fun next(number: Int) =
                repository.findNextInSeriesOrNull(KomgaBookId("b$number"), user.id)?.id?.value

            override suspend fun mediaType(number: Int) =
                repository.get(KomgaBookId("b$number"), user.id).media.mediaType
        })
    }

    private interface Books {
        suspend fun previous(number: Int): String?
        suspend fun next(number: Int): String?
        suspend fun mediaType(number: Int): String?
    }

    @Test
    fun `the previous book is the one before, not the last`() = withBooks(1, 2, 3, 4, 5) { books ->
        assertEquals("b2", books.previous(3))
        assertEquals("b4", books.next(3))
        assertEquals("b4", books.previous(5))
    }

    @Test
    fun `nothing before the first or after the last`() = withBooks(1, 2, 3) { books ->
        assertEquals(null, books.previous(1))
        assertEquals(null, books.next(3))
    }

    @Test
    fun `numbers may be missing`() = withBooks(2, 7, 30) { books ->
        assertEquals("b2", books.previous(7))
        assertEquals("b30", books.next(7))
        assertEquals("b7", books.previous(30))
    }

    @Test
    fun `the format is the file's, not its status`() = withBooks(1) { books ->
        assertEquals("application/zip", books.mediaType(1))
    }
}

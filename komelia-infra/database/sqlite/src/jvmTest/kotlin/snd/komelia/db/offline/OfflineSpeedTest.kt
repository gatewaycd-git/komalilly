// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import snd.komelia.db.KomeliaDatabase
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.book.KomgaMediaStatus
import snd.komga.client.book.KomgaReadStatus
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.anyOfBooks
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What keeps the device's data quick with a large library: indexes used, counts counted. */
class OfflineSpeedTest {
    private val env = OfflineTestEnvironment()
    private val komga = env.komga
    private val folders = mutableListOf<File>()

    @AfterTest
    fun cleanup() {
        env.close()
        folders.forEach { it.deleteRecursively() }
    }

    private fun database() = createTempDirectory("komalilly-speed").toFile().let {
        folders += it
        KomeliaDatabase(it.path)
    }

    private fun planOf(database: KomeliaDatabase, sql: String): String = transaction(database.offline) {
        val rows = mutableListOf<String>()
        TransactionManager.current().exec("EXPLAIN QUERY PLAN $sql", explicitStatementType =
            org.jetbrains.exposed.v1.core.statements.StatementType.SELECT) { result ->
            while (result.next()) rows += result.getString("detail")
        }
        rows.joinToString()
    }

    @Test
    fun `a series' books are found through an index`() {
        val plan = planOf(database(), "SELECT * FROM BOOK WHERE series_id = 'a'")
        assertTrue("book__series_idx" in plan, plan)
    }

    @Test
    fun `recently added books come from an index`() {
        val plan = planOf(database(), "SELECT * FROM BOOK ORDER BY created_date DESC LIMIT 20")
        assertTrue("book__created_idx" in plan, plan)
    }

    @Test
    fun `a library's series are found through an index`() {
        val plan = planOf(database(), "SELECT * FROM SERIES WHERE library_id = 'a'")
        assertTrue("series__library_idx" in plan, plan)
    }

    @Test
    fun `downloads are counted as the list of them says`() = runBlocking {
        val comics = komga.library("lib1", "Comics")
        val manga = komga.library("lib2", "Manga")
        val saga = komga.series("ser1", comics, "Saga")
        val akira = komga.series("ser2", manga, "Akira")
        komga.book("b1", saga, 1)
        komga.book("b2", saga, 2)
        komga.book("b3", akira, 1)
        checkNotNull(env.offline.komgaCopySync).syncIfNeeded(env.clients.userClient().getMe())
        val books = env.repositories.bookRepository
        for (id in listOf("b1", "b2", "b3")) {
            val file = PlatformFile(env.downloads.resolve("$id.cbz"))
            books.save(books.get(KomgaBookId(id)).copy(fileDownloaded = id != "b2", fileDownloadPath = file))
        }

        assertEquals(setOf("lib1", "lib2"), books.findLibrariesWithDownloads().map { it.value }.toSet())
        assertEquals(
            mapOf(KomgaSeriesId("ser1") to 1, KomgaSeriesId("ser2") to 1),
            books.countDownloadedBySeries(emptyList()),
        )
        assertEquals(
            mapOf(KomgaSeriesId("ser1") to 1),
            books.countDownloadedBySeries(listOf(KomgaLibraryId("lib2"))),
        )
    }

    @Test
    fun `reading works before anything was written, and by many at once`() = runBlocking {
        val owners = ExposedItemOwnerRepository(database().offlineReadOnly)
        val answers = (1..64).map { async(Dispatchers.Default) { owners.serverOfBook(KomgaBookId("b$it")) } }.awaitAll()
        assertEquals(List(64) { null }, answers)
    }

    @Test
    fun `what is written is read at once`() = runBlocking {
        val user = env.clients.userClient().getMe()
        val saga = komga.series("ser1", komga.library("lib1", "Comics"), "Saga")
        komga.book("b1", saga, 1)
        checkNotNull(env.offline.komgaCopySync).syncIfNeeded(user)
        val books = env.repositories.bookRepository
        repeat(20) { i ->
            books.save(books.get(KomgaBookId("b1")).copy(name = "name $i"))
            assertEquals("name $i", env.repositories.bookDtoRepository.get(KomgaBookId("b1"), user.id).name)
        }
    }

    @Test
    fun `the number of books is right for every kind of filter`() = runBlocking {
        val user = env.clients.userClient().getMe()
        val comics = komga.library("lib1", "Comics")
        val saga = komga.series("ser1", comics, "Saga")
        val akira = komga.series("ser2", comics, "Akira")
        repeat(7) { komga.book("s$it", saga, it + 1) }
        repeat(4) { komga.book("a$it", akira, it + 1) }
        komga.books.getValue("s1").apply { pageRead = 2 }
        komga.books.getValue("s2").apply { pageRead = 3; deleted = true }
        checkNotNull(env.offline.komgaCopySync).syncIfNeeded(user)
        val filters = mapOf(
            "none" to null,
            "library" to allOfBooks { library { isEqualTo(KomgaLibraryId("lib1")) } },
            "series" to allOfBooks { seriesId { isEqualTo(KomgaSeriesId("ser1")) } },
            "title" to allOfBooks { title { contains("Volume") } },
            "number" to allOfBooks { numberSort { greaterThan(3f) } },
            "unread" to allOfBooks { readStatus { isEqualTo(KomgaReadStatus.UNREAD) } },
            "in progress" to allOfBooks { readStatus { isEqualTo(KomgaReadStatus.IN_PROGRESS) } },
            "not read" to allOfBooks { readStatus { isNotEqualTo(KomgaReadStatus.READ) } },
            "media status" to allOfBooks { mediaStatus { isEqualTo(KomgaMediaStatus.READY) } },
            "deleted" to allOfBooks { isDeleted() },
            "either" to anyOfBooks {
                numberSort { greaterThan(5f) }
                readStatus { isEqualTo(KomgaReadStatus.IN_PROGRESS) }
            },
        )
        val dto = env.repositories.bookDtoRepository
        for ((name, filter) in filters) for (search in listOf(null, "saga", "Volume 2")) {
            val condition = filter?.toBookCondition()
            val all = dto.findAll(
                user.id, KomgaBookSearch(condition, search), KomgaPageRequest(unpaged = true), downloadedOnly = false,
            )
            val page = dto.findAll(
                user.id, KomgaBookSearch(condition, search), KomgaPageRequest(size = 2), downloadedOnly = false,
            )
            assertEquals(all.content.map { it.id }.toSet().size, page.totalElements, "$name, search $search")
        }
    }

    @Test
    fun `on deck is the next book of each begun series, most recent first`() = runBlocking {
        val user = env.clients.userClient().getMe()
        val comics = komga.library("lib1", "Comics")
        val begun = komga.series("ser1", comics, "Begun")
        val untouched = komga.series("ser2", comics, "Untouched")
        val inProgress = komga.series("ser3", comics, "In progress")
        val finished = komga.series("ser4", comics, "Finished")
        repeat(3) { komga.book("b$it", begun, it + 1) }
        repeat(3) { komga.book("u$it", untouched, it + 1) }
        repeat(3) { komga.book("p$it", inProgress, it + 1) }
        komga.book("f0", finished, 1)
        for (id in listOf("b0", "p0", "f0")) komga.books.getValue(id).pageRead = 3
        komga.books.getValue("p1").pageRead = 1
        checkNotNull(env.offline.komgaCopySync).syncIfNeeded(user)

        val deck = env.repositories.bookDtoRepository
            .findAllOnDeck(user.id, null, KomgaPageRequest(size = 20), downloadedOnly = false)
        assertEquals(listOf("b1"), deck.content.map { it.id.value })
        assertEquals(1, deck.totalElements)
    }
}

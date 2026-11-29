// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.api.LocalRoutingApi
import snd.komelia.offline.local.LocalLibraries.AddResult
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komelia.offline.server.ServerConnection.Status
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.allOfSeries
import snd.komga.client.series.KomgaSeriesSearch
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Several servers, several folders of libraries and several single local libraries at once (several servers, step 8),
 * with the same names used in all of them, while servers stop answering, folders vanish and everything is scanned and
 * synced at the same time.
 */
class ServersAndLocalLibrariesTest : TwoServersTest() {
    private val temp: File = createTempDirectory("komalilly-servers-and-folders").toFile()
    private val local = checkNotNull(env.offline.localLibraries)
    private val shelf = temp.resolve("Shelf")
    private val attic = temp.resolve("Attic")
    private val manga = temp.resolve("Manga")
    private val zines = temp.resolve("Zines")

    private val localSeries = setOf("Akira", "Bone", "Moths", "Nana", "Pluto", "Scraps", "Yarn")
    private val everySeries = localSeries + setOf("Garden Walls", "Tall Grass")
    private val everyLibrary = listOf(
        "Comics", "Comics", "Friend Comics", "Home Comics", "Manga", "Manga", "Manga", "Zines",
    )

    @AfterTest
    fun deleteFolders() {
        temp.deleteRecursively()
    }

    private fun cbz(file: File, pages: Int = 3) {
        file.parentFile.mkdirs()
        ZipOutputStream(file.outputStream()).use { zip ->
            for (page in 1..pages) {
                zip.putNextEntry(ZipEntry("$page.png"))
                zip.write("${file.nameWithoutExtension} page $page".toByteArray())
                zip.closeEntry()
            }
        }
    }

    /** Two folders of libraries and two single libraries: 6 libraries, 7 series, some names used twice. */
    private suspend fun addLocals() {
        cbz(shelf.resolve("Comics/Bone/Bone 01.cbz"))
        cbz(shelf.resolve("Manga/Akira/Akira 01.cbz"))
        cbz(attic.resolve("Comics/Moths/Moths 01.cbz"))
        cbz(attic.resolve("Manga/Pluto/Pluto 01.cbz"))
        cbz(manga.resolve("Nana/Nana 01.cbz"))
        cbz(zines.resolve("Scraps/Scraps 01.cbz"))
        cbz(zines.resolve("Yarn/Yarn 01.cbz"))
        for (folder in listOf(shelf, attic)) {
            val group = assertIs<AddResult.GroupAdded>(local.addGroup(PlatformFile(folder))).groupId
            local.rescanGroup(group).join()
        }
        for (folder in listOf(manga, zines)) {
            assertIs<AddResult.Added>(local.add(PlatformFile(folder), folder.name))
        }
        env.eventually("everything scanned") {
            val all = repos.localLibraryRepository.findAll()
            all.size == 6 && all.all { it.lastScanDate != null && it.status == LocalLibraryStatus.READY }
        }
    }

    private suspend fun everythingReady() {
        bothReady()
        addLocals()
        env.eventually("one list of everything") { seriesIn(api).toSet() == everySeries }
        home.requests.clear()
        friend.requests.clear()
    }

    private suspend fun seriesIn(api: LocalRoutingApi): List<String> = api.seriesApi.getSeriesList(
        KomgaSeriesSearch(null, null),
        KomgaPageRequest(sort = KomgaSort.KomgaSeriesSort.byTitleAsc(), unpaged = true),
    ).content.map { it.metadata.title }

    private suspend fun librariesIn(api: LocalRoutingApi) = api.libraryApi.getLibraries().map { it.name }.sorted()

    private suspend fun libraryOf(series: String): KomgaLibraryId = seriesNamed(series).libraryId

    private suspend fun seriesNamed(title: String) = api.seriesApi.getSeriesList(
        KomgaSeriesSearch(null, null), KomgaPageRequest(unpaged = true),
    ).content.single { it.metadata.title == title }

    private suspend fun bookOf(series: String): KomgaBookId {
        val id = seriesNamed(series).id
        return api.bookApi.getBookList(allOfBooks { seriesId { isEqualTo(id) } }).content.single().id
    }

    private suspend fun download(vararg ids: String) = ids.forEach { id ->
        val last = env.offline.downloadService.downloadBook(KomgaBookId(id)).toList().last()
        assertIs<DownloadEvent.BookDownloadCompleted>(last)
    }

    @Test
    fun everythingIsInOneSortedListAndEveryLibraryInTheMenu() = runBlocking<Unit> {
        everythingReady()

        assertEquals(everySeries.sorted(), seriesIn(api))
        assertEquals(everyLibrary, librariesIn(api))
        val ids = api.libraryApi.getLibraries().map { it.id }
        assertEquals(ids.size, ids.toSet().size, "libraries of the same name are still different ones")
    }

    @Test
    fun anyMixOfLibrariesCanBeListedTogether() = runBlocking<Unit> {
        everythingReady()
        val nana = libraryOf("Nana")
        val akira = libraryOf("Akira")

        suspend fun listed(ids: List<KomgaLibraryId>) = api.seriesApi.getSeriesList(
            allOfSeries { anyOf { ids.forEach { id -> library { isEqualTo(id) } } } },
            null,
            KomgaPageRequest(unpaged = true),
        ).content.map { it.metadata.title }.toSet()

        assertEquals(setOf("Tall Grass", "Akira"), listed(listOf(friendLibraryId, akira)))
        assertEquals(
            setOf("Garden Walls", "Tall Grass", "Akira", "Nana"),
            listed(listOf(homeLibraryId, friendLibraryId, akira, nana)),
        )
        assertEquals(setOf("Akira", "Nana"), listed(listOf(akira, nana)))
        assertEquals(setOf("Nana"), listed(listOf(nana)))
    }

    @Test
    fun whateverIsReadGoesWhereTheBookIs() = runBlocking<Unit> {
        everythingReady()
        val books = localSeries.associateWith { bookOf(it) }

        allAtOnce(books.values.toList() + KomgaBookId("home-b1") + friendBookId) { id ->
            api.bookApi.getPage(id, 1)
            api.bookApi.markReadProgress(id, KomgaBookReadProgressUpdateRequest(page = 2))
        }

        assertEquals(listOf("home-b1"), home.progressUpdates.map { it.substringBefore(' ') })
        assertEquals(listOf("friend-b1"), friend.progressUpdates.map { it.substringBefore(' ') })
        books.forEach { (name, id) ->
            assertEquals("$name 01 page 1", api.bookApi.getPage(id, 1).decodeToString())
            assertEquals(2, api.bookApi.getOne(id).readProgress?.page, name)
        }
        assertTrue((asked(home) + asked(friend)).none { request -> books.values.any { it.value in request } })
    }

    @Test
    fun withBothServersDownTheLocalLibrariesAreAsTheyWere() = runBlocking<Unit> {
        everythingReady()
        val yarn = bookOf("Yarn")
        friend.switchOff()
        shownServerGoesDown()
        env.eventually("down") { status(friend) == Status.DOWN }
        val down = withoutShownServer()

        env.eventually("everything still listed") { seriesIn(down).toSet() == everySeries }
        assertEquals(everyLibrary, librariesIn(down))
        assertEquals("Yarn 01 page 2", down.bookApi.getPage(yarn, 2).decodeToString())
        down.bookApi.markReadProgress(yarn, KomgaBookReadProgressUpdateRequest(page = 3))
        assertEquals(3, down.bookApi.getOne(yarn).readProgress?.page)
    }

    @Test
    fun offlineTheDownloadsOfBothServersAndEveryLocalBookAreListed() = runBlocking<Unit> {
        everythingReady()
        download("home-b1", "friend-b1")
        goOfflineAs("home-user")
        val offline = offlineMode()

        val books = offline.bookApi.getBookList(allOfBooks { }).content
        assertEquals(localSeries.size + 2, books.size)
        assertEquals(everyLibrary, librariesIn(offline))
        books.forEach { offline.bookApi.getPage(it.id, 1) }
    }

    @Test
    fun aFolderOfLibrariesThatVanishesWhileAServerIsDownAndComesBack() = runBlocking<Unit> {
        everythingReady()
        friend.switchOff()
        env.eventually("down") { status(friend) == Status.DOWN }
        val away = temp.resolve("Attic-away")
        assertTrue(attic.renameTo(away))
        local.rescanAll().join()

        assertEquals(everySeries, seriesIn(api).toSet(), "a folder that can't be reached keeps its books listed")
        assertEquals("Akira 01 page 1", api.bookApi.getPage(bookOf("Akira"), 1).decodeToString())
        assertEquals("Nana 01 page 1", api.bookApi.getPage(bookOf("Nana"), 1).decodeToString())

        assertTrue(away.renameTo(attic))
        friend.switchOn()
        local.rescanAll().join()
        env.eventually("the friend's server is back") { status(friend) == Status.ONLINE }
        assertEquals(everySeries, seriesIn(api).toSet())
        assertEquals("Pluto 01 page 1", api.bookApi.getPage(bookOf("Pluto"), 1).decodeToString())
    }

    @Test
    fun scanningSyncingAndReadingAllAtOnceLosesNothing() = runBlocking<Unit> {
        everythingReady()
        val books = localSeries.map { bookOf(it) } + KomgaBookId("home-b1") + friendBookId

        repeat(5) { round ->
            cbz(zines.resolve("Yarn/Yarn 1$round.cbz"))
            friend.book("friend-x$round", friendSeries, 2 + round)
            val scans = async { local.rescanAll().join() }
            val syncs = async { connections.all.value.values.forEach { it.wake() } }
            if (round % 2 == 0) friend.switchOff()
            val reads = books.map { id -> async { runCatching { api.bookApi.getPage(id, 1) } } }
            reads.awaitAll()
            if (round % 2 == 0) friend.switchOn()
            awaitAll(scans, syncs)
            assertEquals(everySeries, seriesIn(api).toSet(), "round $round")
            assertEquals(everyLibrary, librariesIn(api), "round $round")
        }

        val yarn = seriesNamed("Yarn")
        assertEquals(6, api.bookApi.getBookList(allOfBooks { seriesId { isEqualTo(yarn.id) } }).content.size)
    }

    @Test
    fun loggingOutOfOneServerAndRemovingOneFolderLeavesTheRest() = runBlocking<Unit> {
        everythingReady()
        env.offline.savedServers!!.signedOut(friend.url)
        env.eventually("logged out") { friend.url !in connections.all.value }
        val group = repos.localLibraryRepository.findAll().first { it.libraryId == libraryOf("Pluto") }.groupId
        local.removeGroup(checkNotNull(group))

        val left = everySeries - setOf("Tall Grass", "Moths", "Pluto")
        env.eventually("the rest") { seriesIn(api).toSet() == left }
        delay(500)
        assertEquals(left, seriesIn(api).toSet())
        assertEquals(listOf("Comics", "Home Comics", "Manga", "Manga", "Zines"), librariesIn(api))
        assertTrue(attic.resolve("Manga/Pluto/Pluto 01.cbz").exists(), "no file is deleted")
    }

    private suspend fun allAtOnce(ids: List<KomgaBookId>, action: suspend (KomgaBookId) -> Unit) =
        coroutineScope { ids.map { async { action(it) } }.awaitAll() }
}

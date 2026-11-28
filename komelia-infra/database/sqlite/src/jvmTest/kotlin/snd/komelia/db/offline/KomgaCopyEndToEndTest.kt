// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import snd.komelia.api.LocalLibraryLookup
import snd.komelia.api.LocalRoutingApi
import snd.komelia.api.RemoteActuatorApi
import snd.komelia.api.RemoteAnnouncementsApi
import snd.komelia.api.RemoteApi
import snd.komelia.api.RemoteBookApi
import snd.komelia.api.RemoteCollectionsApi
import snd.komelia.api.RemoteFileSystemApi
import snd.komelia.api.RemoteLibraryApi
import snd.komelia.api.RemoteReadListApi
import snd.komelia.api.RemoteReferentialApi
import snd.komelia.api.RemoteSeriesApi
import snd.komelia.api.RemoteSettingsApi
import snd.komelia.api.RemoteTaskApi
import snd.komelia.api.RemoteUserApi
import snd.komelia.offline.local.LocalLibraries.AddResult
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesSearch
import snd.komga.client.sse.KomgaEvent
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * Part B end to end (step 19): the app's own connection to Komga (RemoteApi, as the app builds it) carries Komga's
 * live events, over real HTTP from the fake server, to the copy; the app's own offline events never do. And the
 * whole story: copy made, a local library added, an edit on Komga arriving live, "All libraries" showing both, and
 * offline every Komga series still listed.
 */
class KomgaCopyEndToEndTest {
    private val env = OfflineTestEnvironment()
    private val komga = env.komga
    private val repos = env.repositories
    private val sync = checkNotNull(env.offline.komgaCopySync)
    private val temp: File = createTempDirectory("komalilly-end-to-end").toFile()

    private val comics = komga.library("lib1", "Comics")
    private val saga = komga.series("ser1", comics, "Saga")
    private val bone = komga.series("ser2", comics, "Bone")
    private val saga1 = komga.book("b1", saga, 1)
    private val bone1 = komga.book("b2", bone, 1)

    /** What the app's own offline module announces (downloads, local edits...), kept apart from Komga's. */
    private val offlineEvents = MutableSharedFlow<KomgaEvent>()

    /** The online API as the app builds it (AppModule.createRemoteApi), against the fake server. */
    private val remote = env.clients.let { clients ->
        RemoteApi(
            actuatorApi = RemoteActuatorApi(clients.actuatorClient()),
            announcementsApi = RemoteAnnouncementsApi(clients.announcementClient()),
            bookApi = RemoteBookApi(clients.bookClient(), repos.bookRepository),
            collectionsApi = RemoteCollectionsApi(clients.collectionClient(), flowOf(null)),
            fileSystemApi = RemoteFileSystemApi(clients.fileSystemClient()),
            libraryApi = RemoteLibraryApi(clients.libraryClient()),
            readListApi = RemoteReadListApi(clients.readListClient(), repos.bookRepository),
            referentialApi = RemoteReferentialApi(clients.referentialClient()),
            seriesApi = RemoteSeriesApi(clients.seriesClient(), flowOf(null)),
            settingsApi = RemoteSettingsApi(clients.settingsClient()),
            tasksApi = RemoteTaskApi(clients.taskClient()),
            userApi = RemoteUserApi(clients.userClient()),
            komgaClientFactory = clients,
            offlineEvents = offlineEvents,
            serverEvents = env.offline.komgaServerEvents,
            serverUrl = { env.serverUrl.value },
        )
    }

    @AfterTest
    fun cleanup() {
        env.close()
        temp.deleteRecursively()
    }

    private suspend fun stored(id: String) = repos.bookRepository.find(KomgaBookId(id))
    private suspend fun catchUpDate() = repos.komgaCopyStateRepository.find(
        checkNotNull(repos.mediaServerRepository.findByUrl(komga.url)).id
    )?.catchUpDate

    /** Signed in with the copy made and the start-up sync done, and the app listening to Komga's live events. */
    private suspend fun online() {
        val user = env.clients.userClient().getMe()
        sync.syncIfNeeded(user)
        repos.offlineSettingsRepository.putUserId(user.id)
        val before = catchUpDate()
        env.onlineUser.value = user
        env.eventually("the start-up catch-up") { catchUpDate()?.let { before == null || it > before } == true }
        remote.createSSESession()
        env.eventually("listening to Komga's live events") { komga.eventListeners > 0 }
    }

    private fun bookEvent(book: FakeKomga.Book, series: FakeKomga.Series) =
        """{"bookId":"${book.id}","seriesId":"${series.id}","libraryId":"${series.libraryId}"}"""

    @Test
    fun aLiveEventFromKomgaReachesTheCopy() = runBlocking<Unit> {
        online()
        val saga2 = komga.book("b3", saga, 2)

        komga.pushEvent("BookAdded", bookEvent(saga2, saga))

        env.eventually("the new book is copied", timeout = 10.seconds) { stored(saga2.id) != null }
    }

    @Test
    fun theAppsOwnEventsNeverFeedTheCopy() = runBlocking<Unit> {
        online()
        komga.requests.clear()

        // e.g. a download finishing: the app tells its screens, which must not make the copy ask Komga
        val downloaded =
            KomgaEvent.BookChanged(KomgaBookId(saga1.id), KomgaSeriesId(saga.id), KomgaLibraryId(comics.id))
        offlineEvents.emit(downloaded)
        delay(2_000)

        assertEquals(emptyList(), komga.requests.filter { it == "GET /api/v1/books/${saga1.id}" })
    }

    @Test
    fun theWholeStory() = runBlocking<Unit> {
        online()
        // a local library next to Komga's
        val folder = temp.resolve("Manga")
        cbz(folder.resolve("Akira/Akira 01.cbz"))
        val local = (env.offline.localLibraries!!.add(PlatformFile(folder), "Manga") as AddResult.Added).libraryId
        env.eventually("scanned") {
            val library = repos.localLibraryRepository.find(local)
            library?.lastScanDate != null && library.status == LocalLibraryStatus.READY
        }
        // an edit on Komga, which only a live event brings in
        bone1.title = "Bone: The Great Cow Race"
        komga.pushEvent("BookChanged", bookEvent(bone1, bone))
        env.eventually("the edit arrives") {
            repos.bookMetadataRepository.get(KomgaBookId(bone1.id)).title == "Bone: The Great Cow Race"
        }

        // "All libraries" as the app routes it online: Komga and local together
        val lookup = object : LocalLibraryLookup {
            override suspend fun localLibraryIds() =
                repos.localLibraryRepository.findAll().map { it.libraryId }.toSet()
            override suspend fun libraryOfSeries(seriesId: KomgaSeriesId) =
                repos.seriesRepository.find(seriesId)?.libraryId
            override suspend fun libraryOfBook(bookId: KomgaBookId) = repos.bookRepository.find(bookId)?.libraryId
            override suspend fun allLibrariesFromDevice() = sync.hasCopy()
        }
        val app = LocalRoutingApi(remote, env.offline.localKomgaApi!!, lookup, env.offline.copyKomgaApi)
        val byTitle = KomgaPageRequest(sort = KomgaSort.KomgaSeriesSort.byTitleAsc(), unpaged = true)
        val series = app.seriesApi.getSeriesList(KomgaSeriesSearch(null, null), byTitle).content
        assertEquals(listOf("Akira", "Bone", "Saga"), series.map { it.metadata.title })
        val books = app.bookApi.getBookList(KomgaBookSearch(null, null), KomgaPageRequest(unpaged = true)).content
        assertTrue(books.any { it.metadata.title == "Bone: The Great Cow Race" })
        assertEquals(3, books.size)

        // offline: every Komga series is still listed (from the copy), next to the local one
        env.onlineUser.value = null
        env.isOffline.value = true
        val offline = LocalRoutingApi(env.offline.komgaApi, env.offline.localKomgaApi!!, lookup)
        val offlineSeries = offline.seriesApi.getSeriesList(KomgaSeriesSearch(null, null), byTitle).content
        assertEquals(listOf("Akira", "Bone", "Saga"), offlineSeries.map { it.metadata.title })
        // books lists offline stay downloads-only (plus local books): nothing of Komga's is downloaded here
        val offlineBooks = offline.bookApi.getBookList(KomgaBookSearch(null, null), KomgaPageRequest(unpaged = true))
        assertEquals(listOf("Akira 01"), offlineBooks.content.map { it.metadata.title })
        assertNull(offlineBooks.content.firstOrNull { it.libraryId.value == comics.id })
    }

    private fun cbz(file: File) {
        file.parentFile.mkdirs()
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("1.png"))
            zip.write("page".toByteArray())
            zip.closeEntry()
        }
    }
}

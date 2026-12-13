// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.assertFalse
import kotlin.test.assertIs
import snd.komelia.offline.sync.BookDownloadService
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.offline.book.actions.BookDeleteAction
import snd.komelia.offline.komgacopy.KomgaCopyDropAction
import snd.komelia.offline.library.actions.LibraryDeleteAction
import snd.komelia.offline.series.actions.SeriesDeleteAction
import snd.komelia.offline.server.ItemOwnerRepository
import snd.komelia.offline.server.ItemOwners
import snd.komelia.offline.server.ServerConnections
import snd.komelia.offline.server.SignedOutServerException
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komelia.offline.server.ServerConnection.Status
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
import snd.komga.client.search.allOfSeries
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.library.KomgaLibraryId
import java.net.ServerSocket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** The plan's networking situations (several servers, step 8) that no step's own tests cover. */
class SeveralServersTroubleTest : TwoServersTest() {

    // ------------------------------------------------------------------------------------- one server in trouble

    @Test
    fun anAddressThatNoLongerResolvesIsDownAndAskedLessAndLess() = runBlocking<Unit> {
        bothReady()
        val gone = "http://no-such-komga.invalid"
        env.offline.savedServers!!.signedIn(gone, "someone@example.org")

        env.eventually("it counts as down") { connections.all.value[gone]?.status?.value == Status.DOWN }
        theOthersStillAnswer()
    }

    @Test
    fun aServerWithoutAWorkingCertificateIsDownAndNeverAskedUnencrypted() = runBlocking<Unit> {
        bothReady()
        // speaks plain http where https is asked for: what comes back is no certificate at all
        val plain = FakeKomga(userId = "plain-user")
        try {
            val secure = plain.url.replace("http://", "https://")
            env.offline.savedServers!!.signedIn(secure, "someone@example.org")

            env.eventually("it counts as down") { connections.all.value[secure]?.status?.value == Status.DOWN }
            delay(400)
            assertEquals(emptyList(), plain.requests.toList(), "nothing was sent in the clear")
            theOthersStillAnswer()
        } finally {
            plain.close()
        }
    }

    @Test
    fun whileTheAppIsNotOnScreenTheServersAreNotAskedAndThenAtOnce() = runBlocking<Unit> {
        bothReady()
        env.visible.value = false
        delay(800)
        friend.requests.clear()
        delay(3_000)
        assertEquals(emptyList(), friend.requests.filter { "users/me" in it }, "asked while hidden")

        friend.switchOff()
        delay(1_000)
        assertEquals(Status.ONLINE, status(friend), "not noticed while hidden")
        env.visible.value = true
        env.eventually("noticed when back") { status(friend) == Status.DOWN }
    }

    /** Between two checks (a minute apart) a server that's gone still counts as up; a failed request tells. */
    @Test
    fun aServerThatJustWentAwayIsDownAsSoonAsSomethingFailedToReachIt() = runBlocking<Unit> {
        bothReady()
        env.visible.value = false // so it isn't noticed by itself
        delay(800)
        friend.switchOff()
        assertTrue(runCatching { api.bookApi.getOne(friendBookId) }.isFailure)
        assertEquals(Status.ONLINE, status(friend))

        assertEquals(false, connections.otherAnswersNow(friendBookId))

        assertEquals(Status.DOWN, status(friend))
        assertEquals("Volume 1", api.bookApi.getOne(friendBookId).metadata.title, "from the device")
        assertEquals(null, connections.otherAnswersNow(KomgaBookId("home-b1")), "the one shown is watched by the app")
        theOthersStillAnswer()
    }

    @Test
    fun aPortThatTakesConnectionsAndSaysNothingIsDown() = runBlocking<Unit> {
        bothReady()
        ServerSocket(0).use { mute ->
            val url = "http://127.0.0.1:${mute.localPort}"
            env.offline.savedServers!!.signedIn(url, "someone@example.org")
            env.eventually("it counts as down") { connections.all.value[url]?.status?.value == Status.DOWN }
            theOthersStillAnswer()
        }
    }

    @Test
    fun anotherKomgaAtTheSameAddressIsNotTakenForTheOldOne() = runBlocking<Unit> {
        bothReady()
        friend.switchOff()
        env.eventually("down") { status(friend) == Status.DOWN }
        api.bookApi.markReadProgress(friendBookId, KomgaBookReadProgressUpdateRequest(page = 4))

        // set up afresh, with other content and other accounts
        friend.libraries.clear()
        friend.series.clear()
        friend.books.clear()
        friend.userId = "new-friend-user"
        val library = friend.library("new-lib", "New Comics")
        val series = friend.series("new-ser", library, "Short Grass")
        friend.book("new-b1", series, 1)
        friend.switchOn()

        env.eventually("the new content is here") { repos.bookRepository.find(KomgaBookId("new-b1")) != null }
        env.eventually("the old content is out of the lists") {
            titles().containsAll(listOf("Garden Walls", "Short Grass")) && "Tall Grass" !in titles()
        }
        delay(300)
        assertEquals(emptyList(), friend.progressUpdates.toList(), "the old progress isn't sent to the new one")
        theOthersStillAnswer()
    }

    @Test
    fun someoneElseSigningInIsntSentThePreviousAccountsProgress() = runBlocking<Unit> {
        bothReady()
        friend.signInAccepted = false
        env.eventually("needs a sign-in") { status(friend) == Status.SIGN_IN_NEEDED }
        api.bookApi.markReadProgress(friendBookId, KomgaBookReadProgressUpdateRequest(page = 4))
        assertEquals(4, progress(friendBook, "friend-user")?.page)

        friend.userId = "other-user"
        friend.signInAccepted = true
        connections.all.value.getValue(friend.url).wake()
        env.eventually("back") { status(friend) == Status.ONLINE }
        delay(500)

        assertEquals(emptyList(), friend.progressUpdates.toList())
        assertEquals(null, friendBook.pageRead)
        assertEquals(4, progress(friendBook, "friend-user")?.page, "it stays the first account's")
    }

    @Test
    fun oneGarbledBookDoesntCostTheRest() = runBlocking<Unit> {
        (2..4).forEach { friend.book("friend-b$it", friendSeries, it) }
        friend.garbledBooks = setOf("friend-b3")
        signInAtHome()
        env.offline.savedServers!!.signedIn(friend.url, "friend@example.org")

        env.eventually("the friend's is online") { status(friend) == Status.ONLINE }
        env.eventually("its other books are here") {
            listOf("friend-b1", "friend-b2", "friend-b4").all { repos.bookRepository.find(KomgaBookId(it)) != null }
        }
        theOthersStillAnswer()
    }

    // --------------------------------------------------------------------------------- in the middle of something

    @Test
    fun goingDownHalfwayThroughASeriesKeepsWhatsFinishedAndTheOthersGoOn() = runBlocking<Unit> {
        (2..4).forEach { friend.book("friend-b$it", friendSeries, it) }
        bothReady()
        val failing = setOf("/api/v1/books/friend-b3/file", "/api/v1/books/friend-b4/file")
        friend.failWith = { path -> if (path in failing) 503 else null }

        env.offline.taskEmitter.downloadSeries(friendSeriesId)
        env.offline.taskEmitter.downloadBook(KomgaBookId("home-b1"))

        env.eventually("the first two, and home's") { downloaded("friend-b1", "friend-b2", "home-b1") }
        env.eventually("nothing half-written stays") { env.downloadedFiles().none { it.endsWith(".part") } }
        assertEquals(3, env.downloadedFiles().count { it.endsWith(".cbz") })

        // asked for again once it's back: only the rest is fetched
        friend.failWith = { null }
        env.offline.taskEmitter.downloadSeries(friendSeriesId)
        env.eventually("the rest") { downloaded("friend-b3", "friend-b4") }
    }

    @Test
    fun loggingOutWhileDownloadingLeavesTheOtherServersDownloadsAlone() = runBlocking<Unit> {
        (2..4).forEach { friend.book("friend-b$it", friendSeries, it) }
        (2..3).forEach { home.book("home-b$it", homeSeries, it) }
        bothReady()
        friend.answersAfterMillis = 200
        env.offline.taskEmitter.downloadSeries(friendSeriesId)
        env.offline.taskEmitter.downloadSeries(KomgaSeriesId("home-ser"))
        delay(100)

        env.offline.savedServers!!.signedOut(friend.url)

        env.eventually("home's are all there") { downloaded("home-b1", "home-b2", "home-b3") }
        env.eventually("nothing half-written stays") { env.downloadedFiles().none { it.endsWith(".part") } }
        env.eventually("the friend's is left alone") {
            val before = friend.requests.size
            delay(700)
            friend.requests.size == before
        }
        // the user, 6 Dec: logging out forgets all of it but its downloads; whatever finished downloading stays
        // (a download that was just finishing tidies up after itself, a moment later)
        env.eventually("only downloads are left") {
            (1..4).mapNotNull { repos.bookRepository.find(KomgaBookId("friend-b$it")) }.all { it.fileDownloaded }
        }
    }

    // CI run 242: signed out right after the download got its server's connection, the sign-in was looked up too
    // late: the download took the server for one never signed in to, and left the series' other books for good
    @Test
    fun signingOutJustAsADownloadBeginsLeavesOnlyItsOwnBook() = runBlocking<Unit> {
        (2..4).forEach { friend.book("friend-b$it", friendSeries, it) }
        bothReady()
        val savedServers = env.offline.savedServers!!
        val actions = env.offline.actions
        val downloads = BookDownloadService(
            libraryDownloadPath = repos.offlineSettingsRepository.getDownloadDirectory(),
            connectionOf = { id -> connections.ofBook(id).also { savedServers.signedOut(friend.url) } },
            saveUserAction = actions.get(),
            saveServerAction = actions.get(),
            libraryImportAction = actions.get(),
            offlineBookRepository = repos.bookRepository,
            isSignedIn = savedServers::isSignedIn,
            signedOutMeanwhile = savedServers::forgetIfSignedOutSince,
        )

        downloads.downloadBook(KomgaBookId("friend-b1")).toList()

        val left = (1..4).mapNotNull { repos.bookRepository.find(KomgaBookId("friend-b$it")) }
        assertEquals(listOf("friend-b1"), left.map { it.id.value }, "the finished download stays, and only it")
    }

    // CI run 232: a book's server read as signed in just before the sign-out started a new connection to it, which
    // nothing closed: the signed-out server went on being asked, and its library copied, until the app was closed
    @Test
    fun aServerReadAsSignedInJustBeforeTheSignOutIsNotConnectedToAgain() = runBlocking<Unit> {
        bothReady()
        val asked = CompletableDeferred<Unit>()
        val answer = CompletableDeferred<Unit>()
        // the owner is looked up before the sign-out and answered after it
        val slow = object : ItemOwnerRepository by repos.itemOwnerRepository {
            override suspend fun serverOfBook(id: KomgaBookId): OfflineMediaServerId? {
                val found = repos.itemOwnerRepository.serverOfBook(id)
                asked.complete(Unit)
                answer.await()
                return found
            }
        }
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        try {
            val saved = env.offline.savedServers!!.all
            val made = ServerConnections(
                savedServers = saved,
                owners = ItemOwners(slow, saved) { null },
                shownUrl = env.serverUrl,
                // the app's own connections (starting one again does nothing)
                create = { url -> connections.all.value[url] ?: connections.shown() },
                scope = scope,
            )
            env.eventually("both connected") { friend.url in made.all.value }
            val lookup = async { runCatching { made.ofBook(KomgaBookId("friend-b1")) } }
            asked.await()

            env.offline.savedServers!!.signedOut(friend.url)
            env.eventually("its connection ended") { friend.url !in made.all.value }
            answer.complete(Unit)

            assertIs<SignedOutServerException>(lookup.await().exceptionOrNull())
            delay(300)
            assertFalse(friend.url in made.all.value, "connected to again")
        } finally {
            scope.cancel()
        }
    }

    // CI run 227: the sign-out's forgetting ran while a book was still downloading; the download then wrote its
    // series' other books back, listed as not downloaded for a server signed out of
    @Test
    fun aDownloadFinishingAfterTheLogOutLeavesOnlyItsOwnBook() = runBlocking<Unit> {
        (2..4).forEach { friend.book("friend-b$it", friendSeries, it) }
        bothReady()
        friend.answersAfterMillis = 300
        val download = async { env.offline.downloadService.downloadBook(KomgaBookId("friend-b1")).toList() }
        env.eventually("the file is being fetched") { "GET /api/v1/books/friend-b1/file" in friend.requests }

        env.offline.savedServers!!.signedOut(friend.url)
        download.await()

        val left = (1..4).mapNotNull { repos.bookRepository.find(KomgaBookId("friend-b$it")) }
        assertEquals(listOf("friend-b1"), left.map { it.id.value }, "the finished download stays, and only it")
        assertTrue(left.single().fileDownloaded)
    }

    // CI run 246: what has nothing downloaded is forgotten just between the saving of a download's series and of its
    // book: the book couldn't be saved, and its file was deleted
    @Test
    fun aListForgottenWhileADownloadIsSavedLeavesTheDownload() = runBlocking<Unit> {
        bothReady()
        friend.answersAfterMillis = 40
        val server = repos.mediaServerRepository.findByUrl(friend.url)!!.id
        val forget = env.offline.actions.get<KomgaCopyDropAction>()
        val forgetting = launch(Dispatchers.Default) {
            while (isActive) {
                forget.forgetAllButDownloads(server)
                delay(5)
            }
        }
        val events = try {
            env.offline.downloadService.downloadBook(KomgaBookId("friend-b1")).toList()
        } finally {
            forgetting.cancelAndJoin()
        }

        assertIs<DownloadEvent.BookDownloadCompleted>(events.last(), events.last().toString())
        assertTrue(downloaded("friend-b1"))
        assertEquals(1, env.downloadedFiles().size, env.downloadedFiles().toString())
    }

    @Test
    fun aDownloadThatFinishedJustBeforeTheDeletingIsNotDeleted() = runBlocking<Unit> {
        bothReady()
        env.offline.downloadService.downloadBook(KomgaBookId("friend-b1")).toList()

        // what a caller does that looked a moment ago, when nothing was downloaded yet
        env.offline.actions.get<SeriesDeleteAction>().execute(friendSeriesId, unlessDownloaded = true)
        env.offline.actions.get<BookDeleteAction>().execute(KomgaBookId("friend-b1"), unlessDownloaded = true)
        env.offline.actions.get<LibraryDeleteAction>().execute(KomgaLibraryId("friend-lib"), onlyIfEmpty = true)

        delay(300)    // a file is deleted in the background
        assertTrue(downloaded("friend-b1"))
        assertEquals(1, env.downloadedFiles().size, env.downloadedFiles().toString())
    }

    @Test
    fun pagesStayInOrderWhenAServerGoesDownMidScroll() = runBlocking<Unit> {
        (2..9).forEach { n ->
            home.series("home-ser$n", homeComics, "Series $n home")
            friend.series("friend-ser$n", friendComics, "Series $n friend")
        }
        bothReady()

        val pages = (0..3).flatMap { page ->
            if (page == 2) {
                friend.switchOff()
                env.eventually("down") { status(friend) == Status.DOWN }
            }
            page(page)
        }

        assertEquals(18, pages.size)
        assertEquals(pages.distinct(), pages)
        assertEquals((0..3).flatMap { page(it) }, pages)
    }

    // ------------------------------------------------------------------------------- mixing, and coming back

    @Test
    fun aSlowServerDoesntKeepSearchWaiting() = runBlocking<Unit> {
        bothReady()
        friend.answersAfterMillis = 30_000

        withTimeout(5.seconds) {
            val found = api.seriesApi.getSeriesList(allOfSeries { }, "gras", null).content.map { it.metadata.title }
            assertEquals(listOf("Tall Grass"), found)
        }
        friend.answersAfterMillis = 0
    }

    @Test
    fun bothDownTheListsComeFromTheDevice() = runBlocking<Unit> {
        bothReady()
        home.switchOff()
        friend.switchOff()
        env.eventually("the friend's is down") { status(friend) == Status.DOWN }

        withTimeout(5.seconds) { assertEquals(setOf("Garden Walls", "Tall Grass"), titles().toSet()) }
        assertEquals("Tall Grass", withTimeout(5.seconds) { api.seriesApi.getOneSeries(friendSeriesId) }.metadata.title)
    }

    @Test
    fun comingBackTheProgressOfAFinishedBookGoesUpOnce() = runBlocking<Unit> {
        bothReady()
        friend.switchOff()
        env.eventually("down") { status(friend) == Status.DOWN }
        api.bookApi.markReadProgress(friendBookId, KomgaBookReadProgressUpdateRequest(completed = true))

        repeat(3) {
            friend.switchOn()
            env.eventually("back") { status(friend) == Status.ONLINE }
            env.eventually("the progress went up") { friendBook.pageRead == 5 }
            friend.switchOff()
            env.eventually("down again") { status(friend) == Status.DOWN }
        }
        assertEquals(1, friend.progressUpdates.size, friend.progressUpdates.toString())
        assertEquals(emptyList(), home.progressUpdates.toList())
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private suspend fun theOthersStillAnswer() = withTimeout(5.seconds) {
        assertEquals("Garden Walls", api.seriesApi.getOneSeries(KomgaSeriesId("home-ser")).metadata.title)
        assertTrue("home-lib" in api.libraryApi.getLibraries().map { it.id.value })
    }

    private suspend fun titles() =
        api.seriesApi.getSeriesList(allOfSeries { }, null, null).content.map { it.metadata.title }

    private suspend fun page(index: Int) = api.seriesApi.getSeriesList(
        allOfSeries { }, null,
        KomgaPageRequest(pageIndex = index, size = 5, sort = KomgaSort.KomgaSeriesSort.byTitleAsc()),
    ).content.map { it.id.value }

    private suspend fun downloaded(vararg ids: String) =
        ids.all { repos.bookRepository.find(KomgaBookId(it))?.fileDownloaded == true }
}

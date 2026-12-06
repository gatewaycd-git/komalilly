// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import snd.komelia.offline.readprogress.OfflineReadProgress
import snd.komelia.offline.server.ConnectionTimings
import snd.komelia.offline.server.ServerConnection
import snd.komelia.offline.server.ServerConnection.Status
import snd.komelia.offline.server.ServerEvent
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.user.KomgaUserId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Two Komga servers at once (several servers, step 2): [home] is the one shown, [friend] is looked after in the
 * background. A problem with one never reaches the other, never loses data and never leaves anything stuck.
 */
class SeveralServersTest {
    private val env = OfflineTestEnvironment(
        komga = FakeKomga(userId = "home-user"),
        timings = ConnectionTimings(
            whileUp = 150.milliseconds,
            whileDown = 50.milliseconds,
            whileDownAtMost = 200.milliseconds,
            whileRefused = 150.milliseconds,
            answerWithin = 3.seconds,
            answerAgainWithin = 1.seconds,
            catchUpEvery = 1.hours,
            eventsRetry = 50.milliseconds,
            syncRetry = 200.milliseconds,
        ),
    )
    private val home = env.komga
    private val friend = FakeKomga(userId = "friend-user")
    private val repos = env.repositories
    private val connections = checkNotNull(env.offline.serverConnections)

    private val homeComics = home.library("home-lib", "Home Comics")
    private val homeSeries = home.series("home-ser", homeComics, "Garden Walls")
    private val homeBook = home.book("home-b1", homeSeries, 1, pageCount = 5)

    private val friendComics = friend.library("friend-lib", "Friend Comics")
    private val friendSeries = friend.series("friend-ser", friendComics, "Tall Grass")
    private val friendBook = friend.book("friend-b1", friendSeries, 1, pageCount = 5)

    @AfterTest
    fun cleanup() {
        val unhandled = home.unhandled.toList() + friend.unhandled.toList()
        friend.close()
        env.close()
        assertEquals(emptyList(), unhandled, "the app made requests the fake servers have no answer for")
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private suspend fun signInAtHome() {
        env.offline.savedServers!!.signedIn(home.url, "home@example.org")
        env.onlineUser.value = env.clients.userClient().getMe()
        env.eventually("home is online") { status(home) == Status.ONLINE }
    }

    private suspend fun signInAtFriends() {
        env.offline.savedServers!!.signedIn(friend.url, "friend@example.org")
    }

    private suspend fun connection(server: FakeKomga): ServerConnection =
        withTimeout(5.seconds) { connections.all.first { server.url in it }.getValue(server.url) }

    private fun status(server: FakeKomga): Status? = connections.all.value[server.url]?.status?.value

    private suspend fun serverId(server: FakeKomga) = repos.mediaServerRepository.findByUrl(server.url)?.id
    private suspend fun hasCopy(server: FakeKomga) =
        serverId(server)?.let { repos.komgaCopyStateRepository.find(it)?.fullSyncDate } != null

    private suspend fun stored(book: FakeKomga.Book) = repos.bookRepository.find(KomgaBookId(book.id))
    private suspend fun libraryServer(library: FakeKomga.Library) =
        repos.libraryRepository.find(KomgaLibraryId(library.id))?.mediaServerId

    private suspend fun bothReady() {
        signInAtHome()
        signInAtFriends()
        env.eventually("both copies are made") { hasCopy(home) && hasCopy(friend) }
        env.eventually("listening to the friend's live events") { friend.eventListeners == 1 }
    }

    private suspend fun homeStillWorks() {
        val added = home.book("home-extra-${home.books.size}", homeSeries, home.books.size + 1)
        env.offline.komgaServerEvents!!.emit(
            ServerEvent(
                home.url,
                KomgaEvent.BookAdded(
                    KomgaBookId(added.id), KomgaSeriesId(homeSeries.id), KomgaLibraryId(homeComics.id),
                ),
            )
        )
        env.eventually("home's live updates still arrive") { stored(added) != null }
    }

    /** Progress made on this device and not sent yet. */
    private suspend fun readOffline(book: FakeKomga.Book, user: String, page: Int) = repos.readProgressRepository.save(
        OfflineReadProgress(
            bookId = KomgaBookId(book.id),
            userId = KomgaUserId(user),
            page = page,
            completed = false,
            readDate = Clock.System.now(),
            deviceId = "",
            deviceName = "",
            locator = null,
            createdDate = Clock.System.now(),
            lastModifiedDate = Clock.System.now(),
        )
    )

    // ------------------------------------------------------------------------------------- both servers fine

    @Test
    fun bothServersGetTheirCopyAtOnce() = runBlocking<Unit> {
        bothReady()

        assertNotNull(stored(homeBook))
        assertNotNull(stored(friendBook))
        assertEquals(serverId(home), libraryServer(homeComics))
        assertEquals(serverId(friend), libraryServer(friendComics))
        assertTrue(home.requests.none { "friend" in it }, "nothing of the friend's asked at home")
        assertTrue(friend.requests.none { "home" in it }, "nothing of home's asked at the friend's")
    }

    @Test
    fun theBackgroundServersLiveUpdatesArrive() = runBlocking<Unit> {
        bothReady()
        val second = friend.book("friend-b2", friendSeries, 2)

        friend.pushEvent(
            "BookAdded",
            """{"bookId":"${second.id}","seriesId":"${friendSeries.id}","libraryId":"${friendComics.id}"}""",
        )

        env.eventually("the friend's new book is in the copy") { stored(second) != null }
    }

    @Test
    fun aLiveEventOfOneServerNeverTouchesTheOther() = runBlocking<Unit> {
        bothReady()

        // "deleted" at home, with the id of one of the friend's books
        env.offline.komgaServerEvents!!.emit(
            ServerEvent(
                home.url,
                KomgaEvent.BookDeleted(
                    KomgaBookId(friendBook.id), KomgaSeriesId(friendSeries.id), KomgaLibraryId(friendComics.id),
                ),
            )
        )
        homeStillWorks()

        assertNotNull(stored(friendBook))
    }

    @Test
    fun eachServerGetsOnlyItsOwnReadingProgress() = runBlocking<Unit> {
        bothReady()
        env.isOffline.value = true
        env.onlineUser.value = null
        env.eventually("offline") { status(friend) == Status.OFFLINE }
        readOffline(homeBook, "home-user", page = 3)
        readOffline(friendBook, "friend-user", page = 4)

        env.isOffline.value = false
        env.onlineUser.value = env.clients.userClient().getMe()

        env.eventually("both have theirs") { homeBook.pageRead == 3 && friendBook.pageRead == 4 }
        assertEquals(listOf("home-b1"), home.progressUpdates.map { it.substringBefore(' ') })
        assertEquals(listOf("friend-b1"), friend.progressUpdates.map { it.substringBefore(' ') })
    }

    @Test
    fun progressMadeOfflineIsSentEvenAfterTheOtherServerSynced() = runBlocking<Unit> {
        bothReady()
        friend.switchOff()
        env.eventually("the friend's is down") { status(friend) == Status.DOWN }
        readOffline(friendBook, "friend-user", page = 4)
        // home syncs afterwards: with one date for every server, the friend's progress was "older" and never sent
        delay(1100)
        env.onlineUser.value = null
        env.onlineUser.value = env.clients.userClient().getMe()
        val synced = Clock.System.now()
        env.eventually("home synced again") {
            val date = repos.mediaServerRepository.findByUrl(home.url)?.readProgressSyncDate
            date != null && date.epochSeconds >= synced.epochSeconds - 1
        }

        friend.switchOn()

        env.eventually("the friend's server has page 4") { friendBook.pageRead == 4 }
        assertEquals(1, friend.progressUpdates.size, "sent once")
        assertEquals(emptyList(), home.progressUpdates.toList())
    }

    // ------------------------------------------------------------------------------- one server in trouble

    @Test
    fun aServerThatIsOffDoesntDisturbTheOther() = runBlocking<Unit> {
        bothReady()

        friend.switchOff()
        env.eventually("the friend's is down") { status(friend) == Status.DOWN }
        homeStillWorks()
        assertEquals(Status.ONLINE, status(home))
        assertNotNull(stored(friendBook), "its books stay")

        friend.switchOn()
        env.eventually("the friend's is back by itself") { status(friend) == Status.ONLINE }
    }

    @Test
    fun aServerThatNeverAnswersDoesntDisturbTheOther() = runBlocking<Unit> {
        bothReady()

        friend.trouble = FakeKomga.Trouble.HANGS
        env.eventually("the friend's counts as down") { status(friend) == Status.DOWN }
        homeStillWorks()

        friend.trouble = null
        env.eventually("the friend's is back") { status(friend) == Status.ONLINE }
    }

    @Test
    fun aSlowServerDoesntSlowTheOtherDown() = runBlocking<Unit> {
        signInAtHome()
        env.eventually("home's copy") { hasCopy(home) }
        friend.answersAfterMillis = 400
        signInAtFriends()

        // home goes on while the friend's first copy crawls
        homeStillWorks()

        env.eventually("the friend's copy gets there too") { hasCopy(friend) }
    }

    @Test
    fun serverErrorsCountAsDown() = runBlocking<Unit> {
        bothReady()

        friend.failWith = { 500 }
        env.eventually("the friend's is down") { status(friend) == Status.DOWN }
        homeStillWorks()
        assertNotNull(stored(friendBook))

        friend.failWith = { null }
        env.eventually("the friend's is back") { status(friend) == Status.ONLINE }
    }

    @Test
    fun nonsenseForAnAnswerCountsAsDown() = runBlocking<Unit> {
        bothReady()

        friend.trouble = FakeKomga.Trouble.NONSENSE
        env.eventually("the friend's is down") { status(friend) == Status.DOWN }
        homeStillWorks()
        assertNotNull(stored(friendBook))

        friend.trouble = null
        env.eventually("the friend's is back") { status(friend) == Status.ONLINE }
    }

    @Test
    fun hangingUpHalfWayCountsAsDown() = runBlocking<Unit> {
        bothReady()

        friend.trouble = FakeKomga.Trouble.HANGS_UP
        env.eventually("the friend's is down") { status(friend) == Status.DOWN }
        homeStillWorks()
        assertNotNull(stored(friendBook))

        friend.trouble = null
        env.eventually("the friend's is back") { status(friend) == Status.ONLINE }
    }

    @Test
    fun aCopyCutOffHalfWayIsMadeAgainNotTakenForWhole() = runBlocking<Unit> {
        signInAtHome()
        friend.failWith = { path -> if (path == "/api/v1/books/list") 503 else null }
        signInAtFriends()
        env.eventually("the friend's series came") {
            repos.seriesRepository.find(KomgaSeriesId(friendSeries.id)) != null
        }
        delay(300)
        assertTrue(!hasCopy(friend), "not taken for a whole copy")

        friend.failWith = { null }
        // the next time it is reached it starts over
        friend.switchOff()
        env.eventually("down") { status(friend) == Status.DOWN }
        friend.switchOn()

        env.eventually("the copy is whole") { hasCopy(friend) && stored(friendBook) != null }
    }

    @Test
    fun aRefusedSignInStopsOnlyThatServerAndKeepsItsData() = runBlocking<Unit> {
        bothReady()
        readOffline(friendBook, "friend-user", page = 2)

        friend.signInAccepted = false
        env.eventually("the friend's needs a sign-in") { status(friend) == Status.SIGN_IN_NEEDED }
        homeStillWorks()
        assertEquals(Status.ONLINE, status(home))
        assertNotNull(stored(friendBook))
        assertTrue(repos.mediaServerRepository.findByUrl(friend.url)!!.signedIn, "not logged out by itself")

        // signed in to again
        friend.signInAccepted = true
        connection(friend).wake()
        env.eventually("the friend's is back") { status(friend) == Status.ONLINE }
        env.eventually("and gets its progress") { friendBook.pageRead == 2 }
    }

    // ------------------------------------------------------------------------------- both, and coming back

    @Test
    fun offlineModeAsksNoServerAnything() = runBlocking<Unit> {
        bothReady()
        env.isOffline.value = true
        env.onlineUser.value = null
        env.eventually("offline") { status(friend) == Status.OFFLINE }
        delay(200)
        val asked = friend.requests.size

        delay(800)

        assertEquals(asked, friend.requests.size, "nothing asked while offline")
        env.isOffline.value = false
        env.eventually("the friend's is back online") { status(friend) == Status.ONLINE }
    }

    @Test
    fun aSyncCutShortIsTriedAgainThoughTheServerNeverWentDown() = runBlocking<Unit> {
        bothReady()
        // asking who we are works throughout; only the first time the progress goes up, it fails
        friend.switchOff()
        env.eventually("down") { status(friend) == Status.DOWN }
        readOffline(friendBook, "friend-user", page = 3)
        var refused = 0
        friend.failWith = { path ->
            if (path.endsWith("/books/friend-b1") && refused == 0) 500.also { refused++ } else null
        }
        friend.switchOn()

        env.eventually("the progress went up") { friendBook.pageRead == 3 }
        assertEquals(1, refused, "it did fail once")
        assertEquals(1, friend.progressUpdates.size, friend.progressUpdates.toString())
    }

    @Test
    fun aNetworkThatComesAndGoesSettlesWithoutDoubleSends() = runBlocking<Unit> {
        bothReady()
        readOffline(friendBook, "friend-user", page = 3)

        repeat(5) {
            friend.switchOff()
            delay(120)
            friend.switchOn()
            delay(120)
        }

        env.eventually("settled") { status(friend) == Status.ONLINE && friendBook.pageRead == 3 }
        delay(400)
        assertEquals(1, friend.progressUpdates.size, friend.progressUpdates.toString())
        assertEquals(Status.ONLINE, status(home))
        env.eventually("one live-event connection, not several") { friend.eventListeners == 1 }
    }

    @Test
    fun goingDownWhileLiveEventsBreakNeverEndsAServersWork() = runBlocking<Unit> {
        bothReady()

        // each time the stream fails and the server is found down at about the same moment, in another order
        repeat(40) { round ->
            friend.dropEventStreams()
            delay((round % 7) * 10L)
            friend.switchOff()
            connection(friend).wake()
            delay(40 + (round % 5) * 20L)
            connection(friend).wake()
            friend.switchOn()
            connection(friend).wake()
            delay(30)
        }

        env.eventually("back by itself") { status(friend) == Status.ONLINE }
        env.eventually("listening again") { friend.eventListeners >= 1 }
    }

    @Test
    fun whatChangedWhileItWasDownIsCaughtUp() = runBlocking<Unit> {
        bothReady()
        friend.switchOff()
        env.eventually("down") { status(friend) == Status.DOWN }
        val missed = friend.book("friend-b2", friendSeries, 2)
        missed.lastModified = Clock.System.now().toString()

        friend.switchOn()

        env.eventually("the book added meanwhile is here") { stored(missed) != null }
    }

    @Test
    fun brokenLiveEventsAreReopenedAndWhatWasMissedCaughtUp() = runBlocking<Unit> {
        bothReady()
        val missed = friend.book("friend-b2", friendSeries, 2)
        missed.lastModified = Clock.System.now().toString()

        friend.dropEventStreams()

        env.eventually("listening again") { friend.eventListeners == 1 }
        env.eventually("the book added meanwhile is here") { stored(missed) != null }
    }

    @Test
    fun bothComingBackAtOnceEachCatchUp() = runBlocking<Unit> {
        bothReady()
        readOffline(homeBook, "home-user", page = 2)
        readOffline(friendBook, "friend-user", page = 5)
        home.switchOff()
        friend.switchOff()
        env.onlineUser.value = null
        env.eventually("the friend's is down") { status(friend) == Status.DOWN }

        home.switchOn()
        friend.switchOn()
        env.onlineUser.value = env.clients.userClient().getMe()

        env.eventually("both got theirs") { homeBook.pageRead == 2 && friendBook.pageRead == 5 }
        assertEquals(1, home.progressUpdates.size)
        assertEquals(1, friend.progressUpdates.size)
    }

    // ------------------------------------------------------------------------------------------ in the middle

    @Test
    fun switchingInTheMiddleOfACopyNeverMixesTheServers() = runBlocking<Unit> {
        repeat(30) { home.book("home-extra$it", homeSeries, it + 2) }
        signInAtFriends()
        env.eventually("the friend's copy") { hasCopy(friend) }
        var switched = false
        home.beforeListPage = { path, _ ->
            if (!switched && path == "/api/v1/books/list") {
                switched = true
                // the app now shows the friend's server, exactly while home's list is being read
                env.serverUrl.value = friend.url
                Thread.sleep(200)
            }
        }

        signInAtHome()

        env.eventually("home's copy gets whole in the background") { hasCopy(home) }
        assertEquals(serverId(home), libraryServer(homeComics))
        assertEquals(serverId(friend), libraryServer(friendComics))
        assertNotNull(stored(friendBook))
        assertNotNull(stored(homeBook))
        assertTrue(friend.requests.none { "home" in it }, friend.requests.filter { "home" in it }.toString())
    }

    @Test
    fun typingAnotherAddressDoesntGiveItTheShownServersAccount() = runBlocking<Unit> {
        bothReady()

        // "Another Komga server": the address is stored before anyone is signed in there
        val third = FakeKomga(userId = "third-user")
        try {
            env.serverUrl.value = third.url
            delay(400)

            assertNull(repos.userRepository.find(KomgaUserId("third-user")))
            assertEquals(serverId(home), repos.userRepository.find(KomgaUserId("home-user"))?.serverId)
            assertEquals(emptyList(), third.requests.filter { "list" in it })
            env.eventually("home goes on in the background") { status(home) == Status.ONLINE }
        } finally {
            third.close()
        }
    }

    @Test
    fun loggingOutOfOneEndsItsWorkAndKeepsTheOthers() = runBlocking<Unit> {
        bothReady()
        friend.answersAfterMillis = 100
        val second = friend.book("friend-b2", friendSeries, 2)
        second.lastModified = Clock.System.now().toString()
        friend.dropEventStreams()

        env.offline.savedServers!!.signedOut(friend.url)

        env.eventually("its connection is gone") { friend.url !in connections.all.value }
        delay(300)
        val asked = friend.requests.size
        delay(600)
        assertEquals(asked, friend.requests.size, "nothing asked any more")
        // the user, 6 Dec: logging out forgets all of it but its downloads (this book wasn't downloaded)
        assertNull(stored(friendBook), "its list is forgotten")
        assertNotNull(stored(homeBook))
        homeStillWorks()
    }

    @Test
    fun afterARestartBothAreLookedAfterAgain() = runBlocking<Unit> {
        bothReady()
        env.close(keepFiles = true)

        val restarted = OfflineTestEnvironment(folder = env.folder, komga = home)
        try {
            restarted.eventually("the friend's is online again") {
                restarted.offline.serverConnections!!.all.value[friend.url]?.status?.value == Status.ONLINE
            }
        } finally {
            restarted.close(keepFiles = true)
        }
    }

    // ------------------------------------------------------------------------------------- mixing and routing

    @Test
    fun theSameIdOnTwoServersIsNeverMixed() = runBlocking<Unit> {
        signInAtHome()
        env.eventually("home's copy") { hasCopy(home) }
        // the friend's server has a library, a series and a book with home's ids
        val twinLibrary = friend.library("home-lib", "Twin library")
        val twinSeries = friend.series("home-ser", twinLibrary, "Twin series")
        friend.book("home-b1", twinSeries, 1)

        signInAtFriends()

        env.eventually("the friend's copy") { hasCopy(friend) }
        assertEquals(serverId(home), libraryServer(homeComics))
        assertEquals("Home Comics", repos.libraryRepository.get(KomgaLibraryId("home-lib")).name)
        assertEquals("Garden Walls", repos.seriesRepository.get(KomgaSeriesId("home-ser")).name)
        assertNotNull(stored(friendBook), "the rest of the friend's is here")
        assertEquals(serverId(friend), libraryServer(friendComics))
    }

    @Test
    fun oneServerUnderTwoAddressesIsConnectedOnce() = runBlocking<Unit> {
        bothReady()
        // the same Komga (the same account) at another address: not another server
        val otherAddress = FakeKomga(userId = "home-user")
        try {
            otherAddress.library("home-lib", "Home Comics")
            env.offline.savedServers!!.signedIn(otherAddress.url, "home@example.org")

            env.eventually("recognised") { status(otherAddress) == Status.CONNECTED_ELSEWHERE }
            delay(300)

            assertEquals(serverId(home), libraryServer(homeComics))
            assertEquals(serverId(home), repos.userRepository.find(KomgaUserId("home-user"))?.serverId)
            assertEquals(emptyList(), otherAddress.requests.filter { "list" in it }, "nothing copied from it")
            homeStillWorks()
        } finally {
            otherAddress.close()
        }
    }

    @Test
    fun aServersDeletionsAreItsOwn() = runBlocking<Unit> {
        bothReady()
        friend.books.remove(friendBook.id)

        friend.pushEvent(
            "BookDeleted",
            """{"bookId":"${friendBook.id}","seriesId":"${friendSeries.id}","libraryId":"${friendComics.id}"}""",
        )

        env.eventually("gone from the friend's copy") { stored(friendBook) == null }
        assertNotNull(stored(homeBook))
    }
}

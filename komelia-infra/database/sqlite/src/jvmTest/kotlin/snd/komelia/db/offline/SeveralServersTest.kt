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
 * Two servers, both fine; switching, signing out and restarting in the middle; mixing and routing. See
 * [SeveralServersFixture].
 */
class SeveralServersTest : SeveralServersFixture() {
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

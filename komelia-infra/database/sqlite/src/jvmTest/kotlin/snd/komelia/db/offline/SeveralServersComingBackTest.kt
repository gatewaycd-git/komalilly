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

/** Offline mode, a network that comes and goes, and servers coming back. See [SeveralServersFixture]. */
class SeveralServersComingBackTest : SeveralServersFixture() {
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
        // found down once: a place saved past the app is only sent when its server comes back, and all five gaps
        // below can be too short to count as down, each a single missed answer
        friend.switchOff()
        env.eventually("down") { status(friend) == Status.DOWN }
        readOffline(friendBook, "friend-user", page = 3)

        repeat(5) {
            friend.switchOn()
            delay(120)
            friend.switchOff()
            delay(120)
        }
        friend.switchOn()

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
        readOffline(friendBook, "friend-user", page = 4)
        home.switchOff()
        friend.switchOff()
        env.onlineUser.value = null
        env.eventually("the friend's is down") { status(friend) == Status.DOWN }

        home.switchOn()
        friend.switchOn()
        env.onlineUser.value = env.clients.userClient().getMe()

        env.eventually("both got theirs") { homeBook.pageRead == 2 && friendBook.pageRead == 4 }
        assertEquals(1, home.progressUpdates.size)
        assertEquals(1, friend.progressUpdates.size)
    }
}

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
 * One server answering badly (errors, nonsense, hanging up, refusing): it counts as down and keeps its data. See
 * [SeveralServersFixture].
 */
class SeveralServersBadAnswersTest : SeveralServersFixture() {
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
}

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

/** One server off, never answering or slow: the other carries on. See [SeveralServersFixture]. */
class SeveralServersDownTest : SeveralServersFixture() {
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
}

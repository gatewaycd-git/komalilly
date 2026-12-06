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
 * Shared by the SeveralServers*Test classes, which are split so they run side by side.
 */
abstract class SeveralServersFixture {
    protected val env = OfflineTestEnvironment(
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
    protected val home = env.komga
    protected val friend = FakeKomga(userId = "friend-user")
    protected val repos = env.repositories
    protected val connections = checkNotNull(env.offline.serverConnections)

    protected val homeComics = home.library("home-lib", "Home Comics")
    protected val homeSeries = home.series("home-ser", homeComics, "Garden Walls")
    protected val homeBook = home.book("home-b1", homeSeries, 1, pageCount = 5)

    protected val friendComics = friend.library("friend-lib", "Friend Comics")
    protected val friendSeries = friend.series("friend-ser", friendComics, "Tall Grass")
    protected val friendBook = friend.book("friend-b1", friendSeries, 1, pageCount = 5)

    @AfterTest
    fun cleanup() {
        val unhandled = home.unhandled.toList() + friend.unhandled.toList()
        friend.close()
        env.close()
        assertEquals(emptyList(), unhandled, "the app made requests the fake servers have no answer for")
    }

    // ------------------------------------------------------------------------------------------------ helpers

    protected suspend fun signInAtHome() {
        env.offline.savedServers!!.signedIn(home.url, "home@example.org")
        env.onlineUser.value = env.clients.userClient().getMe()
        env.eventually("home is online") { status(home) == Status.ONLINE }
    }

    protected suspend fun signInAtFriends() {
        env.offline.savedServers!!.signedIn(friend.url, "friend@example.org")
    }

    protected suspend fun connection(server: FakeKomga): ServerConnection =
        withTimeout(5.seconds) { connections.all.first { server.url in it }.getValue(server.url) }

    protected fun status(server: FakeKomga): Status? = connections.all.value[server.url]?.status?.value

    protected suspend fun serverId(server: FakeKomga) = repos.mediaServerRepository.findByUrl(server.url)?.id
    protected suspend fun hasCopy(server: FakeKomga) =
        serverId(server)?.let { repos.komgaCopyStateRepository.find(it)?.fullSyncDate } != null

    protected suspend fun stored(book: FakeKomga.Book) = repos.bookRepository.find(KomgaBookId(book.id))
    protected suspend fun libraryServer(library: FakeKomga.Library) =
        repos.libraryRepository.find(KomgaLibraryId(library.id))?.mediaServerId

    protected suspend fun bothReady() {
        signInAtHome()
        signInAtFriends()
        env.eventually("both copies are made") { hasCopy(home) && hasCopy(friend) }
        env.eventually("listening to the friend's live events") { friend.eventListeners == 1 }
    }

    protected suspend fun homeStillWorks() {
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
    protected suspend fun readOffline(book: FakeKomga.Book, user: String, page: Int) =
        repos.readProgressRepository.save(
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
}

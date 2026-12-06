// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import snd.komelia.api.LocalFirstBookApi
import snd.komelia.api.LocalLibraryLookup
import snd.komelia.api.LocalRoutingApi
import snd.komelia.api.OfflineOtherServers
import snd.komelia.api.OfflineTogetherLookup
import snd.komelia.api.OtherServerApis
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
import snd.komelia.offline.server.ConnectionTimings
import snd.komelia.offline.server.ServerConnection.Status
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komga.client.KomgaClientFactory
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.user.KomgaUserId
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Two fake servers, [home] shown and [friend] in the background, with the app's API over them as AppModule has it. */
abstract class TwoServersTest {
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

    protected val localLookup = object : LocalLibraryLookup {
        override suspend fun localLibraryIds() = repos.localLibraryRepository.findAll().map { it.libraryId }.toSet()
        override suspend fun libraryOfSeries(seriesId: KomgaSeriesId) = repos.seriesRepository.find(seriesId)?.libraryId
        override suspend fun libraryOfBook(bookId: KomgaBookId) = repos.bookRepository.find(bookId)?.libraryId
        override suspend fun allLibrariesFromDevice() = env.offline.komgaCopySync?.hasCopy() == true
    }

    protected val others = OtherServerApis(
        connections = connections,
        owners = checkNotNull(env.offline.itemOwners),
        isOffline = env.isOffline,
        online = { remote(it.clients) },
        fromDevice = env.offline.deviceApiOf,
        copiesKept = { repos.offlineSettingsRepository.getKomgaCopyEnabled().first() },
        downloadsOf = env.offline.downloadsApiOf,
    )

    /** The app's API with home shown, as AppModule builds it. */
    protected val api = LocalRoutingApi(
        current = remote(env.clients),
        local = checkNotNull(env.offline.localKomgaApi),
        lookup = localLookup,
        device = env.offline.copyKomgaApi,
        others = others,
    )

    protected fun remote(clients: KomgaClientFactory) = RemoteApi(
        actuatorApi = RemoteActuatorApi(clients.actuatorClient()),
        announcementsApi = RemoteAnnouncementsApi(clients.announcementClient()),
        bookApi = LocalFirstBookApi(
            remote = RemoteBookApi(clients.bookClient(), repos.bookRepository),
            local = env.offline.komgaApi.bookApi,
            offlineBookRepository = repos.bookRepository,
            preferLocal = MutableStateFlow(true),
        ),
        collectionsApi = RemoteCollectionsApi(clients.collectionClient(), flowOf(null)),
        fileSystemApi = RemoteFileSystemApi(clients.fileSystemClient()),
        libraryApi = RemoteLibraryApi(clients.libraryClient()),
        readListApi = RemoteReadListApi(clients.readListClient(), repos.bookRepository),
        referentialApi = RemoteReferentialApi(clients.referentialClient()),
        seriesApi = RemoteSeriesApi(clients.seriesClient(), flowOf(null), clients.ktor()),
        settingsApi = RemoteSettingsApi(clients.settingsClient()),
        tasksApi = RemoteTaskApi(clients.taskClient()),
        userApi = RemoteUserApi(clients.userClient()),
        komgaClientFactory = clients,
        offlineEvents = env.offline.komgaEvents,
    )

    @AfterTest
    fun cleanup() {
        val unhandled = home.unhandled.toList() + friend.unhandled.toList()
        friend.close()
        env.close()
        assertEquals(emptyList(), unhandled, "the app made requests the fake servers have no answer for")
    }

    // ------------------------------------------------------------------------------------------------ helpers

    protected fun status(server: FakeKomga): Status? = connections.all.value[server.url]?.status?.value

    protected suspend fun hasCopy(server: FakeKomga) = repos.mediaServerRepository.findByUrl(server.url)
        ?.let { repos.komgaCopyStateRepository.find(it.id)?.fullSyncDate } != null

    protected suspend fun signInAtHome() {
        env.offline.savedServers!!.signedIn(home.url, "home@example.org")
        env.onlineUser.value = env.clients.userClient().getMe()
        env.eventually("home's copy") { hasCopy(home) }
    }

    protected suspend fun signInAtFriends() {
        env.offline.savedServers!!.signedIn(friend.url, "friend@example.org")
        env.eventually("the friend's copy") { hasCopy(friend) }
        env.eventually("listening to the friend's live events") { friend.eventListeners == 1 }
    }

    /** Both signed in, with nothing left running, and only what comes from here on counted. */
    protected suspend fun bothReady() {
        signInAtHome()
        signInAtFriends()
        delay(300)
        home.requests.clear()
        friend.requests.clear()
    }

    /** What [server] was asked, without the once-in-a-while "are you there". */
    protected fun asked(server: FakeKomga) = server.requests.filterNot { it.endsWith("/users/me") || "sse" in it }

    protected val friendBookId = KomgaBookId("friend-b1")
    protected val friendSeriesId = KomgaSeriesId("friend-ser")
    protected val homeLibraryId = KomgaLibraryId("home-lib")
    protected val friendLibraryId = KomgaLibraryId("friend-lib")

    /** What the app reads through while the server shown is down and another answers (see AppModule). */
    protected fun withoutShownServer() = LocalRoutingApi(
        current = env.offline.komgaApi,
        local = checkNotNull(env.offline.localKomgaApi),
        lookup = localLookup,
        device = env.offline.copyKomgaApi,
        others = others,
    )

    protected suspend fun shownServerGoesDown() {
        home.switchOff()
        repos.offlineSettingsRepository.putUserId(KomgaUserId("home-user"))
        env.onlineUser.value = null
    }

    /** What the app reads through in offline mode, or while no server answers (see AppModule). */
    protected fun offlineMode(
        servers: StateFlow<List<OfflineMediaServer>> = env.offline.savedServers!!.all,
    ): LocalRoutingApi {
        val together = checkNotNull(env.offline.offlineTogether)
        return LocalRoutingApi(
            current = env.offline.komgaApi,
            local = checkNotNull(env.offline.localKomgaApi),
            lookup = OfflineTogetherLookup(localLookup, together),
            device = env.offline.togetherKomgaApi,
            others = OfflineOtherServers(
                servers, env.offline.itemOwners!!, together, env.offline.downloadsApiOf,
            ),
        )
    }

    protected suspend fun goOfflineAs(user: String) {
        repos.offlineSettingsRepository.putUserId(KomgaUserId(user))
        env.isOffline.value = true
        env.onlineUser.value = null
    }

    protected suspend fun progress(book: FakeKomga.Book, user: String) =
        repos.readProgressRepository.find(KomgaBookId(book.id), KomgaUserId(user))
}

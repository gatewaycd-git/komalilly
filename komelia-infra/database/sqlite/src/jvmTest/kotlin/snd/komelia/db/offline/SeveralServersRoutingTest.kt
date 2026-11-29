// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import snd.komelia.ServerLibraries
import snd.komelia.api.SeveralServersInOneListException
import snd.komga.client.collection.KomgaCollectionCreateRequest
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.collection.KomgaCollectionUpdateRequest
import snd.komga.client.common.PatchValue
import kotlin.test.assertFailsWith
import snd.komelia.api.LocalFirstBookApi
import snd.komelia.api.LocalLibraryLookup
import snd.komelia.api.LocalRoutingApi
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
import snd.komelia.offline.server.ItemOwnerRepository
import snd.komelia.offline.server.ItemOwners
import snd.komelia.offline.server.ServerConnection
import snd.komelia.offline.server.ServerConnection.Status
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komga.client.KomgaClientFactory
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.book.KomgaReadStatus
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.allOfSeries
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.user.KomgaUserId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Every library, series and book goes to its own server (several servers, step 3), with [home] shown and [friend] in
 * the background: what is asked, what is read, what is downloaded, and what happens while the friend's doesn't answer.
 */
class SeveralServersRoutingTest {
    private val env = OfflineTestEnvironment(
        komga = FakeKomga(userId = "home-user"),
        timings = ConnectionTimings(
            whileUp = 150.milliseconds,
            whileDown = 50.milliseconds,
            whileDownAtMost = 200.milliseconds,
            whileRefused = 150.milliseconds,
            answerWithin = 3.seconds,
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

    private val localLookup = object : LocalLibraryLookup {
        override suspend fun localLibraryIds() = repos.localLibraryRepository.findAll().map { it.libraryId }.toSet()
        override suspend fun libraryOfSeries(seriesId: KomgaSeriesId) = repos.seriesRepository.find(seriesId)?.libraryId
        override suspend fun libraryOfBook(bookId: KomgaBookId) = repos.bookRepository.find(bookId)?.libraryId
        override suspend fun allLibrariesFromDevice() = env.offline.komgaCopySync?.hasCopy() == true
    }

    private val others = OtherServerApis(
        connections = connections,
        owners = checkNotNull(env.offline.itemOwners),
        isOffline = env.isOffline,
        online = { remote(it.clients) },
        fromDevice = env.offline.deviceApiOf,
        copiesKept = { repos.offlineSettingsRepository.getKomgaCopyEnabled().first() },
    )

    /** The app's API with home shown, as AppModule builds it. */
    private val api = LocalRoutingApi(
        current = remote(env.clients),
        local = checkNotNull(env.offline.localKomgaApi),
        lookup = localLookup,
        device = env.offline.copyKomgaApi,
        others = others,
    )

    private fun remote(clients: KomgaClientFactory) = RemoteApi(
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
        seriesApi = RemoteSeriesApi(clients.seriesClient(), flowOf(null)),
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

    private fun status(server: FakeKomga): Status? = connections.all.value[server.url]?.status?.value

    private suspend fun hasCopy(server: FakeKomga) = repos.mediaServerRepository.findByUrl(server.url)
        ?.let { repos.komgaCopyStateRepository.find(it.id)?.fullSyncDate } != null

    private suspend fun signInAtHome() {
        env.offline.savedServers!!.signedIn(home.url, "home@example.org")
        env.onlineUser.value = env.clients.userClient().getMe()
        env.eventually("home's copy") { hasCopy(home) }
    }

    private suspend fun signInAtFriends() {
        env.offline.savedServers!!.signedIn(friend.url, "friend@example.org")
        env.eventually("the friend's copy") { hasCopy(friend) }
        env.eventually("listening to the friend's live events") { friend.eventListeners == 1 }
    }

    /** Both signed in, with nothing left running, and only what comes from here on counted. */
    private suspend fun bothReady() {
        signInAtHome()
        signInAtFriends()
        delay(300)
        home.requests.clear()
        friend.requests.clear()
    }

    /** What [server] was asked, without the once-in-a-while "are you there". */
    private fun asked(server: FakeKomga) = server.requests.filterNot { it.endsWith("/users/me") || "sse" in it }

    private val friendBookId = KomgaBookId("friend-b1")
    private val friendSeriesId = KomgaSeriesId("friend-ser")
    private val homeLibraryId = KomgaLibraryId("home-lib")
    private val friendLibraryId = KomgaLibraryId("friend-lib")

    private suspend fun progress(book: FakeKomga.Book, user: String) =
        repos.readProgressRepository.find(KomgaBookId(book.id), KomgaUserId(user))

    // ------------------------------------------------------------------------------------- what is asked where

    @Test
    fun aBooksDetailsComeFromItsOwnServer() = runBlocking<Unit> {
        bothReady()

        assertEquals("Volume 1", api.bookApi.getOne(friendBookId).metadata.title)
        assertEquals("Tall Grass", api.seriesApi.getOneSeries(friendSeriesId).metadata.title)
        assertEquals("Friend Comics", api.libraryApi.getLibrary(friendLibraryId).name)
        assertEquals("Garden Walls", api.seriesApi.getOneSeries(KomgaSeriesId("home-ser")).metadata.title)

        assertEquals(listOf("GET /api/v1/series/home-ser"), asked(home))
        assertEquals(3, asked(friend).size, asked(friend).toString())
    }

    @Test
    fun aBooksPagesComeFromItsOwnServer() = runBlocking<Unit> {
        bothReady()

        assertEquals("friend-b1 page 1", api.bookApi.getPage(friendBookId, 1).decodeToString())
        assertEquals("home-b1 page 1", api.bookApi.getPage(KomgaBookId("home-b1"), 1).decodeToString())

        assertTrue(asked(home).none { "friend" in it })
        assertTrue(asked(friend).none { "home" in it })
    }

    @Test
    fun readingProgressGoesToTheBooksServerOnly() = runBlocking<Unit> {
        bothReady()

        api.bookApi.markReadProgress(friendBookId, KomgaBookReadProgressUpdateRequest(page = 3))
        api.bookApi.markReadProgress(KomgaBookId("home-b1"), KomgaBookReadProgressUpdateRequest(page = 2))

        assertEquals(3, friendBook.pageRead)
        assertEquals(2, homeBook.pageRead)
        assertEquals(listOf("friend-b1"), friend.progressUpdates.map { it.substringBefore(' ') })
        assertEquals(listOf("home-b1"), home.progressUpdates.map { it.substringBefore(' ') })
    }

    @Test
    fun aListOfOneServersLibraryOrSeriesComesFromThere() = runBlocking<Unit> {
        bothReady()

        val series = api.seriesApi.getSeriesList(allOfSeries { library { isEqualTo(friendLibraryId) } }, null, null)
        val books = api.bookApi.getBookList(allOfBooks { seriesId { isEqualTo(friendSeriesId) } })

        assertEquals(listOf("friend-ser"), series.content.map { it.id.value })
        assertEquals(listOf("friend-b1"), books.content.map { it.id.value })
        assertEquals(emptyList(), asked(home))
    }

    @Test
    fun aListOfTheShownServersLibraryIsStillTheShownServers() = runBlocking<Unit> {
        bothReady()

        val homeOnly = allOfSeries { library { isEqualTo(homeLibraryId) } }
        val named = api.seriesApi.getSeriesList(homeOnly, null, null)

        assertEquals(listOf("home-ser"), named.content.map { it.id.value })
        assertEquals(1, asked(home).size)
        assertEquals(emptyList(), asked(friend))
    }

    // ------------------------------------------------------------------------------ everything in one place

    @Test
    fun allLibrariesMixesTheServersInOrderWithoutAskingThem() = runBlocking<Unit> {
        bothReady()

        val all = api.seriesApi.getSeriesList(
            allOfSeries { }, null, KomgaPageRequest(sort = KomgaSort.KomgaSeriesSort.byTitleAsc()),
        )

        assertEquals(listOf("Garden Walls", "Tall Grass"), all.content.map { it.metadata.title })
        assertEquals(emptyList(), asked(home) + asked(friend))
    }

    @Test
    fun severalLibrariesOfDifferentServersAreOneList() = runBlocking<Unit> {
        bothReady()
        home.library("home-other", "Not picked")

        val picked = allOfSeries {
            anyOf {
                library { isEqualTo(homeLibraryId) }
                library { isEqualTo(friendLibraryId) }
            }
        }
        val list = api.seriesApi.getSeriesList(picked, null, null)

        assertEquals(setOf("home-ser", "friend-ser"), list.content.map { it.id.value }.toSet())
        assertEquals(2, list.totalElements)
    }

    @Test
    fun pagesOfAMixedListNeitherRepeatNorSkip() = runBlocking<Unit> {
        (2..9).forEach { n ->
            home.series("home-ser$n", homeComics, "Series $n home")
            friend.series("friend-ser$n", friendComics, "Series $n friend")
        }
        bothReady()

        val pages = (0..3).map { page ->
            api.seriesApi.getSeriesList(
                allOfSeries { }, null,
                KomgaPageRequest(pageIndex = page, size = 5, sort = KomgaSort.KomgaSeriesSort.byTitleAsc()),
            ).content.map { it.id.value }
        }.flatten()

        assertEquals(18, pages.size)
        assertEquals(18, pages.toSet().size)
    }

    @Test
    fun eachServersProgressShowsInAMixedList() = runBlocking<Unit> {
        friendBook.pageRead = 3
        friendBook.progressModified = kotlin.time.Clock.System.now().toString()
        homeBook.pageRead = 2
        homeBook.progressModified = kotlin.time.Clock.System.now().toString()
        bothReady()
        env.eventually("both servers' progress is here") {
            progress(friendBook, "friend-user") != null && progress(homeBook, "home-user") != null
        }

        val reading = api.bookApi.getBookList(allOfBooks { readStatus { isEqualTo(KomgaReadStatus.IN_PROGRESS) } })

        assertEquals(
            mapOf("home-b1" to 2, "friend-b1" to 3),
            reading.content.associate { it.id.value to it.readProgress?.page },
        )
    }

    @Test
    fun theLibraryListHoldsEveryServersLibraries() = runBlocking<Unit> {
        bothReady()

        assertEquals(listOf("home-lib", "friend-lib"), api.libraryApi.getLibraries().map { it.id.value })
        assertEquals(emptyList(), asked(friend))
    }

    @Test
    fun aServerThatsDownKeepsItsPlaceInTheLists() = runBlocking<Unit> {
        bothReady()
        friend.switchOff()
        env.eventually("down") { status(friend) == Status.DOWN }

        assertEquals(listOf("home-lib", "friend-lib"), api.libraryApi.getLibraries().map { it.id.value })
        val all = api.seriesApi.getSeriesList(allOfSeries { }, null, null)
        assertEquals(setOf("home-ser", "friend-ser"), all.content.map { it.id.value }.toSet())
    }

    @Test
    fun aServerLoggedOutOfLeavesTheLists() = runBlocking<Unit> {
        bothReady()
        env.offline.savedServers!!.signedOut(friend.url)
        env.eventually("gone") { friend.url !in connections.all.value }

        env.eventually("out of All libraries") {
            api.seriesApi.getSeriesList(allOfSeries { }, null, null).content.map { it.id.value } == listOf("home-ser")
        }
        assertEquals(listOf("home-lib"), api.libraryApi.getLibraries().map { it.id.value })
    }

    @Test
    fun withoutTheCopyOnlyTheShownServerIsListed() = runBlocking<Unit> {
        bothReady()
        repos.offlineSettingsRepository.putKomgaCopyEnabled(false)

        assertEquals(listOf("home-lib"), api.libraryApi.getLibraries().map { it.id.value })
        val all = api.seriesApi.getSeriesList(allOfSeries { }, null, null)
        assertEquals(listOf("home-ser"), all.content.map { it.id.value })
    }

    @Test
    fun whatActsOnEveryLibraryOfAServerStaysOnThatServer() = runBlocking<Unit> {
        bothReady()
        val all = MutableStateFlow(api.libraryApi.getLibraries())
        val libraries = ServerLibraries(
            allLibraries = all,
            localIds = null,
            owners = env.offline.itemOwners,
            savedServers = env.offline.savedServers!!.all,
            shownUrl = env.serverUrl,
        )

        assertEquals(2, all.value.size)
        assertEquals(listOf("home-lib"), libraries.ofShown().map { it.id.value })
        assertEquals(listOf("friend-lib"), libraries.of(friend.url).map { it.id.value })
        assertEquals(listOf("home-lib"), libraries.shown.first().map { it.id.value })

        // the other one shown: it turns around
        env.serverUrl.value = friend.url
        assertEquals(listOf("friend-lib"), libraries.ofShown().map { it.id.value })
    }

    @Test
    fun onDeckMixesTheServers() = runBlocking<Unit> {
        homeBook.pageRead = 5
        friendBook.pageRead = 5
        home.book("home-b2", homeSeries, 2)
        friend.book("friend-b2", friendSeries, 2)
        bothReady()
        env.eventually("both servers' progress is here") {
            progress(friendBook, "friend-user") != null && progress(homeBook, "home-user") != null
        }

        val onDeck = api.bookApi.getBooksOnDeck(null, null).content.map { it.id.value }.toSet()

        assertEquals(setOf("home-b2", "friend-b2"), onDeck)
    }

    @Test
    fun theFiltersOfAnotherServersLibraryAreItsOwn() = runBlocking<Unit> {
        bothReady()

        api.referentialApi.getGenres(libraryIds = listOf(friendLibraryId))

        assertEquals(1, asked(friend).size, asked(friend).toString())
        assertEquals(emptyList(), asked(home))
    }

    @Test
    fun somethingUnknownIsAskedAtTheShownServer() = runBlocking<Unit> {
        bothReady()

        runCatching { api.bookApi.getOne(KomgaBookId("never-seen")) }

        assertEquals(listOf("GET /api/v1/books/never-seen"), asked(home))
        assertEquals(emptyList(), asked(friend))
    }

    @Test
    fun withOneServerNothingIsLookedUp() = runBlocking<Unit> {
        signInAtHome()
        var lookups = 0
        val counting = object : ItemOwnerRepository by repos.itemOwnerRepository {
            override suspend fun serverOfBook(id: KomgaBookId) =
                repos.itemOwnerRepository.serverOfBook(id).also { lookups++ }
        }
        val single = LocalRoutingApi(
            current = remote(env.clients),
            local = checkNotNull(env.offline.localKomgaApi),
            lookup = localLookup,
            others = OtherServerApis(
                connections = connections,
                owners = ItemOwners(counting, env.offline.savedServers!!.all) { null },
                isOffline = env.isOffline,
                online = { remote(it.clients) },
                fromDevice = { null },
            ),
        )

        single.bookApi.getPage(KomgaBookId("home-b1"), 1)
        single.bookApi.getOne(KomgaBookId("home-b1"))

        assertEquals(0, lookups)
    }

    @Test
    fun anAnswerIsRemembered() = runBlocking<Unit> {
        bothReady()
        var lookups = 0
        val counting = object : ItemOwnerRepository by repos.itemOwnerRepository {
            override suspend fun serverOfBook(id: KomgaBookId) =
                repos.itemOwnerRepository.serverOfBook(id).also { lookups++ }
        }
        val owners = ItemOwners(counting, env.offline.savedServers!!.all) { null }

        repeat(20) { assertEquals(friend.url, owners.ofBook(friendBookId)?.url) }

        assertEquals(1, lookups)
    }

    @Test
    fun theOwnerIsKnownBeforeTheServerListIsRead() = runBlocking<Unit> {
        bothReady()

        // a download started by Android with the app closed asks right away
        val justStarted = ItemOwners(
            repos.itemOwnerRepository, MutableStateFlow<List<OfflineMediaServer>>(emptyList()),
        ) { repos.mediaServerRepository.find(it) }

        assertEquals(friend.url, justStarted.ofBook(friendBookId)?.url)
    }

    @Test
    fun switchingServersTurnsTheRoutingAround() = runBlocking<Unit> {
        bothReady()

        env.onlineUser.value = null
        env.serverUrl.value = friend.url
        env.onlineUser.value = env.clients.userClient().getMe()
        env.eventually("home in the background") { status(home) == Status.ONLINE }
        home.requests.clear()
        friend.requests.clear()

        api.bookApi.getPage(KomgaBookId("home-b1"), 1)
        api.bookApi.getPage(friendBookId, 1)

        assertTrue(asked(home).any { "home-b1" in it } && asked(home).none { "friend" in it }, asked(home).toString())
        val atFriends = asked(friend)
        assertTrue(atFriends.any { "friend-b1" in it } && atFriends.none { "home" in it }, atFriends.toString())
    }

    @Test
    fun afterLoggingOutNothingMoreGoesThere() = runBlocking<Unit> {
        bothReady()

        env.offline.savedServers!!.signedOut(friend.url)
        env.eventually("gone") { friend.url !in connections.all.value }
        friend.requests.clear()
        runCatching { api.bookApi.getOne(friendBookId) }

        assertEquals(emptyList(), asked(friend))
    }

    @Test
    fun offlineModeAsksNoOtherServer() = runBlocking<Unit> {
        bothReady()
        env.isOffline.value = true

        assertEquals(null, others.takeIf { it.active })
    }

    // ------------------------------------------------------------------------- while the other doesn't answer

    @Test
    fun whileItDoesntAnswerItsBooksAreReadFromTheDevice() = runBlocking<Unit> {
        bothReady()
        friend.switchOff()
        env.eventually("down") { status(friend) == Status.DOWN }

        assertEquals("Volume 1", api.bookApi.getOne(friendBookId).metadata.title)
        assertEquals("Tall Grass", api.seriesApi.getOneSeries(friendSeriesId).metadata.title)
        assertEquals(emptyList(), asked(home))
    }

    @Test
    fun whatIsReadMeanwhileIsSentToItLater() = runBlocking<Unit> {
        bothReady()
        friend.switchOff()
        env.eventually("down") { status(friend) == Status.DOWN }

        api.bookApi.markReadProgress(friendBookId, KomgaBookReadProgressUpdateRequest(page = 4))
        assertEquals(4, progress(friendBook, "friend-user")?.page)
        assertEquals(null, progress(friendBook, "home-user"))

        friend.switchOn()
        env.eventually("the friend's server has page 4") { friendBook.pageRead == 4 }
        assertEquals(1, friend.progressUpdates.size)
        assertEquals(emptyList(), home.progressUpdates.toList())
    }

    @Test
    fun aDownloadedBookOfAServerThatsDownStillOpens() = runBlocking<Unit> {
        bothReady()
        val result = env.offline.downloadService.downloadBook(friendBookId).toList().last()
        assertIs<DownloadEvent.BookDownloadCompleted>(result)
        friend.switchOff()
        env.eventually("down") { status(friend) == Status.DOWN }

        assertTrue(api.bookApi.isContentLocal(friendBookId))
        assertEquals(5, api.bookApi.getBookPages(friendBookId).size)
        assertEquals("friend-b1 001.jpg", api.bookApi.getPage(friendBookId, 1).decodeToString())
    }

    /** What the app reads through while the server shown is down and another answers (see AppModule). */
    private fun withoutShownServer() = LocalRoutingApi(
        current = env.offline.komgaApi,
        local = checkNotNull(env.offline.localKomgaApi),
        lookup = localLookup,
        device = env.offline.copyKomgaApi,
        others = others,
    )

    private suspend fun shownServerGoesDown() {
        home.switchOff()
        repos.offlineSettingsRepository.putUserId(KomgaUserId("home-user"))
        env.onlineUser.value = null
    }

    @Test
    fun whileTheShownServerIsDownTheListsStillMix() = runBlocking<Unit> {
        bothReady()
        shownServerGoesDown()
        val down = withoutShownServer()

        env.eventually("both servers' series") {
            down.seriesApi.getSeriesList(allOfSeries { }, null, null).content.map { it.id.value }.toSet() ==
                setOf("home-ser", "friend-ser")
        }
        assertEquals(setOf("home-lib", "friend-lib"), down.libraryApi.getLibraries().map { it.id.value }.toSet())
    }

    @Test
    fun whileTheShownServerIsDownTheOtherOnesBooksAreReadFromIt() = runBlocking<Unit> {
        bothReady()
        shownServerGoesDown()
        val down = withoutShownServer()

        assertEquals("friend-b1 page 1", down.bookApi.getPage(friendBookId, 1).decodeToString())
        down.bookApi.markReadProgress(friendBookId, KomgaBookReadProgressUpdateRequest(page = 2))
        assertEquals(2, friendBook.pageRead)
        assertEquals("Garden Walls", down.seriesApi.getOneSeries(KomgaSeriesId("home-ser")).metadata.title)
    }

    @Test
    fun whetherAnotherServerAnswersFollowsIt() = runBlocking<Unit> {
        bothReady()
        assertTrue(connections.othersAnswer.first())
        assertEquals(false, connections.isOtherServerDown(friendBookId))
        assertEquals(null, connections.isOtherServerDown(KomgaBookId("home-b1")))

        friend.switchOff()
        env.eventually("no other answers") { !connections.othersAnswer.first() }
        assertEquals(true, connections.isOtherServerDown(friendBookId))

        friend.switchOn()
        env.eventually("it answers again") { connections.othersAnswer.first() }
    }

    @Test
    fun theTroubleToShowFollowsEachServer() = runBlocking<Unit> {
        bothReady()
        assertEquals(emptyMap(), connections.troubles.first())

        friend.switchOff()
        env.eventually("not answering") {
            connections.troubles.first() == mapOf(friend.url to ServerConnection.Trouble.NOT_ANSWERING)
        }
        friend.signInAccepted = false
        friend.switchOn()
        env.eventually("sign in again") {
            connections.troubles.first() == mapOf(friend.url to ServerConnection.Trouble.SIGN_IN_AGAIN)
        }
        friend.signInAccepted = true
        env.eventually("nothing to say") { connections.troubles.first().isEmpty() }
    }

    // ------------------------------------------------------------------------------ collections and read lists

    private suspend fun collectionNames() =
        api.collectionsApi.getAll(pageRequest = KomgaPageRequest(unpaged = true)).content.map { it.name }

    @Test
    fun collectionsAndReadListsOfEveryServerAreListedTheShownOnesFirst() = runBlocking<Unit> {
        home.collection("home-col", "Zinnias", homeSeries)
        friend.collection("friend-col", "Asters", friendSeries)
        home.readList("home-rl", "Mine", homeBook)
        friend.readList("friend-rl", "Theirs", friendBook)
        bothReady()

        assertEquals(listOf("Zinnias", "Asters"), collectionNames())
        val lists = api.readListApi.getAll(pageRequest = KomgaPageRequest(unpaged = true)).content
        assertEquals(listOf("Mine", "Theirs"), lists.map { it.name })
    }

    @Test
    fun collectionsArePagedAcrossServers() = runBlocking<Unit> {
        (1..3).forEach { home.collection("home-col$it", "Home $it", homeSeries) }
        (1..4).forEach { friend.collection("friend-col$it", "Friend $it", friendSeries) }
        bothReady()

        val pages = (0..2).map { api.collectionsApi.getAll(pageRequest = KomgaPageRequest(pageIndex = it, size = 3)) }

        assertEquals(listOf(3, 3, 1), pages.map { it.content.size })
        assertEquals(7, pages.flatMap { page -> page.content.map { it.id } }.toSet().size)
        assertTrue(pages.all { it.totalElements == 7 && it.totalPages == 3 })
        assertEquals(7, api.collectionsApi.getAll(pageRequest = KomgaPageRequest(size = 0)).totalElements)
    }

    @Test
    fun aCollectionOfAnotherServerIsOpenedAndChangedThere() = runBlocking<Unit> {
        val theirs = friend.collection("friend-col", "Asters", friendSeries)
        friend.series("friend-ser2", friendComics, "Low Water")
        bothReady()
        val id = KomgaCollectionId("friend-col")

        // not listed before (opened after a restart): found where it is
        assertEquals("Asters", api.collectionsApi.getOne(id).name)
        val series = listOf(KomgaSeriesId("friend-ser"), KomgaSeriesId("friend-ser2"))
        api.collectionsApi.updateOne(id, KomgaCollectionUpdateRequest(seriesIds = PatchValue.Some(series)))

        assertEquals(listOf("friend-ser", "friend-ser2"), theirs.items)
        assertTrue(home.requests.none { it.startsWith("PATCH") })
    }

    @Test
    fun aSeriesCollectionsAreItsOwnServers() = runBlocking<Unit> {
        home.collection("home-col", "Zinnias", homeSeries)
        friend.collection("friend-col", "Asters", friendSeries)
        bothReady()

        assertEquals(listOf("Asters"), api.seriesApi.getAllCollectionsBySeries(friendSeriesId).map { it.name })
        val offered = api.collectionsApi.getAllFor(friendSeriesId, pageRequest = KomgaPageRequest(unpaged = true))
        assertEquals(listOf("Asters"), offered.content.map { it.name })
        // now it's known whose it is: opening it asks only there
        home.requests.clear()
        api.collectionsApi.getOne(KomgaCollectionId("friend-col"))
        assertEquals(emptyList(), asked(home))
    }

    @Test
    fun aNewCollectionIsMadeWhereItsSeriesAre() = runBlocking<Unit> {
        bothReady()

        val made = api.collectionsApi.addOne(KomgaCollectionCreateRequest("New", false, listOf(friendSeriesId)))

        assertEquals(listOf("friend-ser"), friend.collections.getValue(made.id.value).items)
        assertTrue(home.collections.isEmpty())
        assertEquals("New", api.collectionsApi.getOne(made.id).name)
    }

    @Test
    fun aCollectionHoldsOneServersSeriesOnly() = runBlocking<Unit> {
        val mine = home.collection("home-col", "Zinnias", homeSeries)
        bothReady()
        collectionNames()
        val both = listOf(KomgaSeriesId("home-ser"), friendSeriesId)

        assertFailsWith<SeveralServersInOneListException> {
            api.collectionsApi.addOne(KomgaCollectionCreateRequest("Both", false, both))
        }
        assertFailsWith<SeveralServersInOneListException> {
            api.collectionsApi.updateOne(
                KomgaCollectionId("home-col"), KomgaCollectionUpdateRequest(seriesIds = PatchValue.Some(both)),
            )
        }

        assertEquals(listOf("home-ser"), mine.items)
        assertTrue(friend.collections.isEmpty())
        assertTrue((home.requests + friend.requests).none { it.startsWith("POST /api/v1/coll") || "PATCH" in it })
    }

    @Test
    fun aServerThatsDownLeavesTheOthersCollections() = runBlocking<Unit> {
        home.collection("home-col", "Zinnias", homeSeries)
        friend.collection("friend-col", "Asters", friendSeries)
        bothReady()

        friend.failWith = { path -> if ("collections" in path) 500 else null }
        assertEquals(listOf("Zinnias"), collectionNames())
        friend.failWith = { null }
        friend.switchOff()
        env.eventually("down") { status(friend) == Status.DOWN }
        assertEquals(listOf("Zinnias"), collectionNames())
    }

    @Test
    fun onlyTheServersOfTheChosenLibrariesAreAskedForCollections() = runBlocking<Unit> {
        bothReady()

        api.collectionsApi.getAll(libraryIds = listOf(friendLibraryId))
        assertEquals(emptyList(), asked(home))
        friend.requests.clear()
        api.collectionsApi.getAll(libraryIds = listOf(homeLibraryId))
        assertEquals(emptyList(), asked(friend))
    }

    // ---------------------------------------------------------------------------------------------- downloads

    @Test
    fun aDownloadComesFromTheBooksServerIntoItsFolder() = runBlocking<Unit> {
        bothReady()

        val result = env.offline.downloadService.downloadBook(friendBookId).toList().last()

        assertIs<DownloadEvent.BookDownloadCompleted>(result)
        assertEquals(emptyList(), asked(home))
        val file = env.downloadedFiles().single { it.endsWith(".cbz") }
        assertTrue(file.startsWith("127.0.0.1_${friend.url.substringAfterLast(':')}/"), file)
        val server = repos.mediaServerRepository.findByUrl(friend.url)!!
        assertEquals(server.id, repos.libraryRepository.get(friendLibraryId).mediaServerId)
        assertEquals(server.id, repos.userRepository.get(KomgaUserId("friend-user")).serverId)
    }

    @Test
    fun downloadsFromBothAtOnceEachLandInTheirOwnFolder() = runBlocking<Unit> {
        bothReady()
        val more = (2..6).map { friend.book("friend-b$it", friendSeries, it) to home.book("home-b$it", homeSeries, it) }
        // known to the copies, as the app shows only those
        more.forEach { (f, h) ->
            friend.pushEvent("BookAdded", """{"bookId":"${f.id}","seriesId":"friend-ser","libraryId":"friend-lib"}""")
            env.offline.komgaServerEvents!!.emit(
                snd.komelia.offline.server.ServerEvent(
                    home.url,
                    KomgaEvent.BookAdded(KomgaBookId(h.id), KomgaSeriesId("home-ser"), KomgaLibraryId("home-lib")),
                )
            )
        }
        env.eventually("in the copies") {
            more.all { (f, h) -> listOf(f, h).all { repos.bookRepository.find(KomgaBookId(it.id)) != null } }
        }

        val results = more.flatMap { (f, h) -> listOf(f.id, h.id) }.map { id ->
            async { env.offline.downloadService.downloadBook(KomgaBookId(id)).toList().last() }
        }.awaitAll()

        assertTrue(results.all { it is DownloadEvent.BookDownloadCompleted }, results.toString())
        val friendFolder = "127.0.0.1_${friend.url.substringAfterLast(':')}/"
        val homeFolder = "127.0.0.1_${home.url.substringAfterLast(':')}/"
        val files = env.downloadedFiles().filter { it.endsWith(".cbz") }
        assertEquals(5, files.count { it.startsWith(friendFolder) && "Tall Grass" in it }, files.toString())
        assertEquals(5, files.count { it.startsWith(homeFolder) && "Garden Walls" in it }, files.toString())
    }

    @Test
    fun aWholeSeriesIsQueuedFromItsOwnServer() = runBlocking<Unit> {
        bothReady()

        env.offline.taskEmitter.downloadSeries(friendSeriesId)

        env.eventually("downloaded") { repos.bookRepository.find(friendBookId)?.fileDownloaded == true }
        assertTrue(asked(home).none { "list" in it || "friend" in it }, asked(home).toString())
    }

    @Test
    fun aDownloadsMetadataFileHasTheProgressOfItsOwnAccount() = runBlocking<Unit> {
        bothReady()
        // last used offline: the account at home
        repos.offlineSettingsRepository.putUserId(KomgaUserId("home-user"))
        friendBook.pageRead = 4
        friendBook.progressModified = kotlin.time.Clock.System.now().toString()

        env.offline.downloadService.downloadBook(friendBookId).toList()
        env.offline.downloadSidecars!!.writeBook(friendBookId)

        val file = env.downloads.walkTopDown().single { it.isFile && ".komalilly" in it.path && "Volume 01" in it.name }
        assertTrue(Regex(""""page"\s*:\s*4""").containsMatchIn(file.readText()), file.readText())
    }

    // ------------------------------------------------------------------------------------------- live events

    @Test
    fun theOtherServersLiveEventsReachTheScreens() = runBlocking<Unit> {
        bothReady()
        val heard = async { withTimeout(5.seconds) { connections.backgroundEvents.first() } }
        val pushing = launch {
            while (true) {
                delay(50)
                friend.pushEvent("ReadProgressChanged", """{"bookId":"friend-b1","userId":"friend-user"}""")
            }
        }

        val event = heard.await()
        pushing.cancel()

        assertEquals(friendBookId, assertNotNull(event as? KomgaEvent.ReadProgressChanged).bookId)
    }
}

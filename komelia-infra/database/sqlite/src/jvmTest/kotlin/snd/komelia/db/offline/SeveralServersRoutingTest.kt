// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import snd.komelia.api.LocalRoutingApi
import snd.komelia.api.OtherServerApis
import snd.komelia.offline.server.ItemOwnerRepository
import snd.komelia.offline.server.ItemOwners
import snd.komelia.offline.server.ServerConnection
import snd.komelia.offline.server.ServerConnection.Status
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.allOfSeries
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesSearch
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.user.KomgaUserId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * Every library, series and book goes to its own server (several servers, step 3), with [home] shown and [friend] in
 * the background: what is asked, what is read, what is downloaded, and what happens while the friend's doesn't answer.
 */
class SeveralServersRoutingTest : TwoServersTest() {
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

    @Test
    fun aServersOwnPagesListOnlyItsBooksTheShownOnesToo() = runBlocking<Unit> {
        bothReady()

        val homes = checkNotNull(others.onlineApiOf(home.url, shownToo = true)).bookApi.getBookList(allOfBooks { })
        val friends = checkNotNull(others.onlineApiOf(friend.url)).bookApi.getBookList(allOfBooks { })

        assertEquals(listOf("home-b1"), homes.content.map { it.id.value })
        assertEquals(listOf("friend-b1"), friends.content.map { it.id.value })
        assertEquals(null, others.onlineApiOf(home.url))
        home.switchOff()
        val page = runCatching { others.onlineApiOf(home.url, shownToo = true)!!.bookApi.getBookList(allOfBooks { }) }
        assertTrue(page.isFailure, "a server that's down has no answer, not the device's")
    }

    /** The A-Z strip of another server's library. */
    @Test
    fun theLettersOfAnotherServersLibraryAreCountedThere() = runBlocking<Unit> {
        bothReady()

        val friends = allOfSeries { library { isEqualTo(friendLibraryId) } }.toSeriesCondition()
        assertEquals(1, api.seriesApi.getFirstCharacterCounts(KomgaSeriesSearch(friends, null))?.values?.sum())
        assertEquals(1, asked(friend).size, asked(friend).toString())
        assertEquals(emptyList(), asked(home))
    }

    @Test
    fun theFiltersOfAnotherServersLibraryAreItsOwn() = runBlocking<Unit> {
        bothReady()

        api.referentialApi.getGenres(libraryIds = listOf(friendLibraryId))

        assertEquals(1, asked(friend).size, asked(friend).toString())
        assertEquals(emptyList(), asked(home))
    }

    /** Sort & filter on a series page, and Browse's books of one library. */
    @Test
    fun theTagsAndAuthorsToFilterByComeFromTheSeriesOrLibrarysServer() = runBlocking<Unit> {
        bothReady()
        val lookups = api.referentialApi

        assertEquals(listOf("noir", "southern"), lookups.getBookTags(seriesId = friendSeriesId))
        assertEquals(listOf("Jason Aaron"), lookups.getAuthors(seriesId = friendSeriesId).content.map { it.name })
        lookups.getBookTags(libraryIds = listOf(friendLibraryId))
        lookups.getAuthors(search = "aar", libraryIds = listOf(friendLibraryId))
        lookups.getSharingLabels(libraryIds = listOf(friendLibraryId))
        lookups.getSeriesTags(libraryId = friendLibraryId)

        assertEquals(6, asked(friend).size, asked(friend).toString())
        assertEquals(emptyList(), asked(home))

        lookups.getBookTags(seriesId = KomgaSeriesId("home-ser"))
        assertEquals(1, asked(home).size)
        assertEquals(6, asked(friend).size)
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

    // ------------------------------------------------------------------------------- offline mode, every server's

    /** A book of each downloaded, then offline as the account on [home]. */
    private suspend fun bothDownloadedThenOffline() {
        bothReady()
        for (id in listOf(KomgaBookId("home-b1"), friendBookId)) {
            assertIs<DownloadEvent.BookDownloadCompleted>(env.offline.downloadService.downloadBook(id).toList().last())
        }
        goOfflineAs("home-user")
        home.requests.clear()
        friend.requests.clear()
    }

    @Test
    fun offlineListsHoldTheDownloadsOfEveryServer() = runBlocking<Unit> {
        bothDownloadedThenOffline()
        val offline = offlineMode()

        val books = offline.bookApi.getBookList(allOfBooks { }).content.map { it.id.value }.toSet()
        val series = offline.seriesApi.getSeriesList(allOfSeries { }, null, null).content.map { it.id.value }.toSet()

        assertEquals(setOf("home-b1", "friend-b1"), books)
        assertEquals(setOf("home-ser", "friend-ser"), series)
        assertEquals(setOf("home-lib", "friend-lib"), offline.libraryApi.getLibraries().map { it.id.value }.toSet())
        val friends = offline.bookApi.getBookList(allOfBooks { library { isEqualTo(friendLibraryId) } })
        assertEquals(listOf("friend-b1"), friends.content.map { it.id.value })
        assertEquals(emptyList(), asked(home) + asked(friend))
    }

    @Test
    fun offlineEveryServerIsListedBeforeTheServerListIsRead() = runBlocking<Unit> {
        bothDownloadedThenOffline()
        val justStarted = offlineMode(MutableStateFlow(emptyList()))

        assertEquals(setOf("home-lib", "friend-lib"), justStarted.libraryApi.getLibraries().map { it.id.value }.toSet())
        assertEquals(setOf("home-lib", "friend-lib"), env.offline.offlineLibraries().map { it.id.value }.toSet())
        assertEquals(2, justStarted.bookApi.getBookList(allOfBooks { }).content.size)
    }

    @Test
    fun offlineListsHoldOnlyWhatIsDownloaded() = runBlocking<Unit> {
        bothReady()
        env.offline.downloadService.downloadBook(KomgaBookId("home-b1")).toList()
        goOfflineAs("home-user")
        val offline = offlineMode()

        assertEquals(listOf("home-b1"), offline.bookApi.getBookList(allOfBooks { }).content.map { it.id.value })
        val friends = offline.bookApi.getBookList(allOfBooks { library { isEqualTo(friendLibraryId) } })
        assertEquals(emptyList(), friends.content)
    }

    @Test
    fun whatIsReadOfflineIsKeptForTheBooksOwnAccountAndSentThere() = runBlocking<Unit> {
        bothDownloadedThenOffline()
        val offline = offlineMode()

        offline.bookApi.markReadProgress(friendBookId, KomgaBookReadProgressUpdateRequest(page = 4))

        assertEquals("friend-b1 001.jpg", offline.bookApi.getPage(friendBookId, 1).decodeToString())
        assertEquals(4, progress(friendBook, "friend-user")?.page)
        assertEquals(null, progress(friendBook, "home-user"))
        val listed = offline.bookApi.getBookList(allOfBooks { }).content.first { it.id == friendBookId }
        assertEquals(4, listed.readProgress?.page)

        env.isOffline.value = false
        env.onlineUser.value = env.clients.userClient().getMe()
        env.eventually("the friend's server has page 4") { friendBook.pageRead == 4 }
        assertEquals(emptyList(), home.progressUpdates.toList())
    }

    @Test
    fun goingOfflineAsTheOtherAccountListsBothStill() = runBlocking<Unit> {
        bothDownloadedThenOffline()
        val offline = offlineMode()
        offline.bookApi.getBookList(allOfBooks { })

        repos.offlineSettingsRepository.putUserId(KomgaUserId("friend-user"))

        val books = offline.bookApi.getBookList(allOfBooks { }).content.map { it.id.value }.toSet()
        assertEquals(setOf("home-b1", "friend-b1"), books)
        offline.bookApi.markReadProgress(KomgaBookId("home-b1"), KomgaBookReadProgressUpdateRequest(page = 2))
        assertEquals(2, progress(homeBook, "home-user")?.page)
        assertEquals(null, progress(homeBook, "friend-user"))
    }

    @Test
    // the user, 5 Dec: a server logged out of keeps its downloads readable (they used to leave the lists)
    fun offlineAServerLoggedOutOfKeepsItsDownloadsListed() = runBlocking<Unit> {
        bothDownloadedThenOffline()
        env.offline.savedServers!!.signedOut(friend.url)
        val offline = offlineMode()

        val books = offline.bookApi.getBookList(allOfBooks { }).content.map { it.id.value }
        assertEquals(setOf("home-b1", "friend-b1"), books.toSet())
        assertEquals(setOf("home-lib", "friend-lib"), offline.libraryApi.getLibraries().map { it.id.value }.toSet())
    }

    @Test
    fun offlineAsAnAccountLoggedOutOfEveryServersDownloadsAreListed() = runBlocking<Unit> {
        bothDownloadedThenOffline()
        env.offline.savedServers!!.signedOut(friend.url)
        repos.offlineSettingsRepository.putUserId(KomgaUserId("friend-user"))
        env.eventually("read as the friend's account, with home's downloads beside") {
            offlineMode().bookApi.getBookList(allOfBooks { }).content.map { it.id.value }.toSet() ==
                setOf("home-b1", "friend-b1")
        }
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

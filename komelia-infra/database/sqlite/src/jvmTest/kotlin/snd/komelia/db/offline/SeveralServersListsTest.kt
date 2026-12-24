// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import snd.komelia.ServerLibraries
import snd.komelia.api.SeveralServersInOneListException
import snd.komga.client.collection.KomgaCollectionCreateRequest
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.collection.KomgaCollectionUpdateRequest
import snd.komga.client.common.PatchValue
import kotlin.test.assertFailsWith
import snd.komelia.offline.server.ServerConnection.Status
import snd.komga.client.book.KomgaReadStatus
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.allOfSeries
import snd.komga.client.series.KomgaSeriesId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Lists across two servers (several servers, steps 4 and 7): series and books mixed, collections and read lists. */
class SeveralServersListsTest : TwoServersTest() {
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

    /** A Home row's editor asks for the names to choose from without a library: those of the libraries listed. */
    @Test
    fun theNamesToFilterByAreOfTheServersListed() = runBlocking<Unit> {
        bothReady()
        val genres = mapOf(KomgaSeriesId("home-ser") to "Gardening", friendSeriesId to "Botany")
        for ((series, genre) in genres) {
            val details = checkNotNull(repos.seriesMetadataRepository.find(series))
            val own = details.copy(genres = listOf(genre), tags = listOf(genre), publisher = genre, language = genre)
            repos.seriesMetadataRepository.save(own)
        }
        goOfflineAs("home-user")
        env.eventually("read as home's account") {
            env.offline.komgaApi.libraryApi.getLibraries().map { it.id } == listOf(homeLibraryId)
        }

        val alone = env.offline.komgaApi.referentialApi
        val together = offlineMode().referentialApi

        for ((where, lists, names) in listOf(
            Triple("home alone", alone, listOf("gardening")),
            Triple("both together", together, listOf("botany", "gardening")),
        )) {
            assertEquals(names, lists.getGenres().map { it.lowercase() }.sorted(), "genres, $where")
            assertEquals(names, lists.getTags().map { it.lowercase() }.sorted(), "tags, $where")
            assertEquals(names, lists.getPublishers().map { it.lowercase() }.sorted(), "publishers, $where")
            assertEquals(names, lists.getLanguages().map { it.lowercase() }.sorted(), "languages, $where")
        }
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

    // 6 Dec: at a 1.5 s round trip a big library's collections took over 8 s and were left out without a word
    @Test
    fun aSlowServerIsWaitedForNotLeftOutOfTheList() = runBlocking<Unit> {
        home.collection("home-col", "Zinnias", homeSeries)
        friend.collection("friend-col", "Asters", friendSeries)
        bothReady()
        friend.answersAfterMillis = 9_000

        assertEquals(listOf("Zinnias", "Asters"), collectionNames())
        friend.answersAfterMillis = 0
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
}

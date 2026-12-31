// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaCollectionsApi
import snd.komelia.komga.api.KomgaLibraryApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaReferentialApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.ui.LoadState
import snd.komelia.ui.fake
import snd.komelia.ui.library.LibraryTab
import snd.komelia.ui.library.LibraryViewModel
import snd.komelia.ui.library.SeriesScreenFilter
import snd.komelia.ui.suspending
import snd.komelia.ui.vm.TestData.page
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.sse.KomgaEvent
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds

/**
 * Browse's page: the Collections and Read lists counts, which tab it opens on, and narrowing to a group of
 * libraries.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {
    private var collections = 2
    private var readLists = 3
    private var countsFail = false
    private val collectionsAsked = mutableListOf<List<KomgaLibraryId>?>()
    private val readListsAsked = mutableListOf<List<KomgaLibraryId>?>()

    private val events = MutableSharedFlow<KomgaEvent>(extraBufferCapacity = 10)
    private val notifications = AppNotifications()
    private val listScope = MutableStateFlow<Any>("all")
    private var settings = Store<CommonSettingsRepository>()

    private val collectionApi = fake<KomgaCollectionsApi> { method, args ->
        when (method.name) {
            "getAll" -> {
                @Suppress("UNCHECKED_CAST")
                collectionsAsked += args[1] as List<KomgaLibraryId>?
                suspending(args) {
                    if (countsFail) error("server error") else page(emptyList<Any>(), total = collections)
                }
            }

            else -> error("unexpected ${method.name}")
        }
    }

    private val readListApi = fake<KomgaReadListApi> { method, args ->
        when (method.name) {
            "getAll" -> {
                @Suppress("UNCHECKED_CAST")
                readListsAsked += args[1] as List<KomgaLibraryId>?
                suspending(args) { page(emptyList<Any>(), total = readLists) }
            }

            else -> error("unexpected ${method.name}")
        }
    }

    private fun TestScope.library(libraries: List<String> = listOf("l1")): LibraryViewModel {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        return fresh {
            LibraryViewModel(
                libraryApi = fake<KomgaLibraryApi>(),
                collectionApi = collectionApi,
                readListsApi = readListApi,
                taskEmitter = null,
                seriesApi = fake<KomgaSeriesApi>(),
                bookApi = fake<KomgaBookApi>(),
                referentialApi = fake<KomgaReferentialApi>(),
                appNotifications = notifications,
                komgaEvents = events,
                libraryFlow = flowOf(null),
                libraries = MutableStateFlow(libraries.map { KomgaLibraryId(it) }),
                settingsRepository = settings.repo,
                listScope = listScope,
            )
        }
    }

    @AfterTest
    fun tearDown() {
        disposeTestModels()
        Dispatchers.resetMain()
    }

    private fun ids(vararg ids: String) = ids.map { KomgaLibraryId(it) }

    @Test
    fun `the counts are those of the page's libraries`() = runTest {
        val library = library(listOf("l1", "l2"))

        library.initialize()

        assertIs<LoadState.Success<Unit>>(library.state.value)
        assertEquals(2, library.collectionsCount)
        assertEquals(3, library.readListsCount)
        assertEquals<List<List<KomgaLibraryId>?>>(listOf(ids("l1", "l2")), collectionsAsked)
        assertEquals<List<List<KomgaLibraryId>?>>(listOf(ids("l1", "l2")), readListsAsked)
    }

    @Test
    fun `a group from a pill narrows the counts and the Books tab, and clearing it widens them again`() = runTest {
        val library = library(listOf("l1", "l2", "l3"))

        library.initialize(SeriesScreenFilter(libraries = ids("l2", "l3"), librariesName = "Magnolia"))

        assertEquals(ids("l2", "l3"), collectionsAsked.last())
        assertEquals("Magnolia", library.libraryGroupName)
        assertEquals(ids("l2", "l3"), library.booksTabState.filterState.state.value.libraries)

        library.clearLibraryGroup()

        assertEquals(ids("l1", "l2", "l3"), collectionsAsked.last())
        assertEquals("", library.libraryGroupName)
        assertEquals(emptyList(), library.booksTabState.filterState.state.value.libraries)
    }

    @Test
    fun `Browse reopens on Books when Books was last`() = runTest {
        settings = Store(mapOf("BrowseShowsBooks" to true))
        val library = library()

        library.initialize()

        assertEquals(LibraryTab.BOOKS, library.currentTab)
    }

    @Test
    fun `a link with a series filter opens on Series even when Books was last`() = runTest {
        settings = Store(mapOf("BrowseShowsBooks" to true))
        val library = library()

        library.initialize(SeriesScreenFilter(genres = listOf("Western")))

        assertEquals(LibraryTab.SERIES, library.currentTab)
    }

    @Test
    fun `the Series or Books tab chosen is remembered`() = runTest {
        val library = library()
        library.initialize()

        library.toBooksTab()
        assertEquals(true, settings.repo.getBrowseShowsBooks().first())
        library.toBrowseTab()
        assertEquals(false, settings.repo.getBrowseShowsBooks().first())
    }

    @Test
    fun `the sidebar's Series opens on Series even when Books was last, and is then the last`() = runTest {
        settings = Store(mapOf("BrowseShowsBooks" to true))
        val library = library()

        library.initialize(tab = LibraryTab.SERIES)
        library.openTab(LibraryTab.SERIES)

        assertEquals(LibraryTab.SERIES, library.currentTab)
        assertEquals(false, settings.repo.getBrowseShowsBooks().first())
    }

    @Test
    fun `the sidebar's Books ends the selecting of series`() = runTest {
        val library = library()
        library.initialize()
        library.seriesTabState.onEditModeChange(true)

        library.openTab(LibraryTab.BOOKS)

        assertEquals(LibraryTab.BOOKS, library.currentTab)
        assertEquals(false, library.seriesTabState.isInEditMode.value)
    }

    @Test
    fun `the Collections tab with nothing left in it goes back to Series`() = runTest {
        val library = library()
        library.initialize()
        library.toCollectionsTab()

        collections = 0
        events.emit(KomgaEvent.CollectionDeleted(KomgaCollectionId("c1"), emptyList()))
        advanceTimeBy(2.seconds)

        assertEquals(LibraryTab.SERIES, library.currentTab)
        assertEquals(0, library.collectionsCount)
    }

    @Test
    fun `counts that can't load show the page's error, with a notice`() = runTest {
        countsFail = true
        val library = library()

        library.initialize()

        assertIs<LoadState.Error>(library.state.value)
        assertEquals(1, notifications.getNotifications().first().size)
    }

    @Test
    fun `while the page isn't shown, a new collection waits until it is`() = runTest {
        val library = library()
        library.initialize()
        library.stopKomgaEventHandler()

        collections = 5
        events.emit(KomgaEvent.CollectionAdded(KomgaCollectionId("c9"), emptyList()))
        advanceTimeBy(5.seconds)
        assertEquals(2, library.collectionsCount)

        library.startKomgaEventHandler()
        advanceUntilIdle()
        assertEquals(5, library.collectionsCount)
    }

    @Test
    fun `libraries switched on or off in Settings reload the page`() = runTest {
        val library = library()
        library.initialize()
        library.toCollectionsTab()
        val asked = collectionsAsked.size

        listScope.value = "l1 off"
        advanceUntilIdle()

        assertEquals(asked + 2, collectionsAsked.size, "the count and the Collections tab")
    }
}

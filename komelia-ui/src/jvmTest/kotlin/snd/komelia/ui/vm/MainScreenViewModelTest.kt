// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.SaveableStateHolder
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.NavigatorDisposeBehavior
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaLibraryApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.MainScreenViewModel
import snd.komelia.ui.book.BookScreen
import snd.komelia.ui.fake
import snd.komelia.ui.home.HomeScreen
import snd.komelia.ui.library.LibraryScreen
import snd.komelia.ui.series.SeriesScreen
import snd.komelia.ui.topbar.NotificationsState
import snd.komelia.ui.topbar.SearchBarState
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The main screen's own decisions: which library Home and Browse show, Go online, and pages Komga deleted. */
@OptIn(ExperimentalCoroutinesApi::class, cafe.adriel.voyager.core.annotation.InternalVoyagerApi::class)
class MainScreenViewModelTest {
    private val events = MutableSharedFlow<KomgaEvent>(extraBufferCapacity = 10)
    private val notifications = AppNotifications()
    private val libraries = MutableStateFlow(listOf(TestData.library("l1"), TestData.library("l2")))
    private var settings = Store<CommonSettingsRepository>(
        mapOf("LibraryButtonHomeOnly" to true, "HomeLibrary" to null, "BrowseLibrary" to null)
    )
    private val offline = Store<OfflineSettingsRepository>(mapOf("AutoOfflineOnStartup" to true))
    private var hasKomgaServer = true

    private fun TestScope.main(): MainScreenViewModel {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        return fresh {
            MainScreenViewModel(
                libraryApi = fake<KomgaLibraryApi>(),
                appNotifications = notifications,
                komgaEvents = events,
                screenReloadFlow = MutableSharedFlow(extraBufferCapacity = 1),
                offlineSettingsRepository = offline.repo,
                taskEmitter = null,
                serverHeartbeat = null,
                heartbeatActions = null,
                showingDownloads = MutableStateFlow(false),
                dataSource = flowOf(Unit),
                searchBarState = SearchBarState(fake<KomgaSeriesApi>(), fake<KomgaBookApi>(), notifications, libraries),
                notificationsState = NotificationsState(events, null),
                libraries = libraries,
                settingsRepository = settings.repo,
                hasKomgaServer = { hasKomgaServer },
            )
        }
    }

    @AfterTest
    fun tearDown() {
        disposeTestModels()
        Dispatchers.resetMain()
    }

    private fun navigator(vararg screens: Screen) = Navigator(
        screens = screens.toList(),
        key = "test",
        stateHolder = object : SaveableStateHolder {
            @Composable
            override fun SaveableStateProvider(key: Any, content: @Composable () -> Unit) = content()
            override fun removeState(key: Any) {}
        },
        disposeBehavior = NavigatorDisposeBehavior(),
    )

    private fun ids(vararg ids: String) = ids.map { KomgaLibraryId(it) }

    // --- Which library Home and Browse show

    @Test
    fun `the stored choices are read before the pages load`() = runTest {
        settings = Store(mapOf("LibraryButtonHomeOnly" to true, "HomeLibrary" to "l2", "BrowseLibrary" to ""))
        val main = main()
        advanceUntilIdle()

        assertTrue(main.libraryChoiceLoaded.value)
        assertEquals("l2", main.homeLibrary.value)
    }

    @Test
    fun `linked, a library picked on Home is Browse's too, and both are kept`() = runTest {
        val main = main()

        main.selectHomeLibraries(ids("l2"))
        advanceUntilIdle()

        assertEquals("l2", settings.value("HomeLibrary"))
        assertEquals("l2", settings.value("BrowseLibrary"))
        assertEquals(KomgaLibraryId("l2"), main.browseScreen().libraryId)
    }

    @Test
    fun `separate, Home and Browse keep their own`() = runTest {
        settings = Store(mapOf("LibraryButtonHomeOnly" to false, "HomeLibrary" to null, "BrowseLibrary" to null))
        val main = main()

        main.selectHomeLibraries(ids("l1"))
        main.selectBrowseLibraries(ids("l2"))
        advanceUntilIdle()

        assertEquals("l1", settings.value("HomeLibrary"))
        assertEquals("l2", settings.value("BrowseLibrary"))
        assertEquals(KomgaLibraryId("l2"), main.browseScreen().libraryId)
    }

    @Test
    fun `several libraries make one Browse page for all of them`() = runTest {
        val main = main()

        main.selectHomeLibraries(ids("l1", "l2"))

        val browse = main.browseScreen()
        assertNull(browse.libraryId)
        assertEquals(ids("l1", "l2"), browse.severalLibraries)
    }

    @Test
    fun `separate, Browse with nothing picked yet opens on the first library`() = runTest {
        settings = Store(mapOf("LibraryButtonHomeOnly" to false, "HomeLibrary" to null, "BrowseLibrary" to null))
        val main = main()
        advanceUntilIdle()

        assertEquals(KomgaLibraryId("l1"), main.browseScreen().libraryId)
    }

    @Test
    fun `separate, Browse set to all libraries stays on all`() = runTest {
        settings = Store(mapOf("LibraryButtonHomeOnly" to false, "HomeLibrary" to null, "BrowseLibrary" to ""))
        val main = main()
        advanceUntilIdle()

        val browse = main.browseScreen()
        assertNull(browse.libraryId)
        assertEquals(emptyList(), browse.severalLibraries)
    }

    @Test
    fun `a library that's gone falls back to the first`() = runTest {
        settings = Store(mapOf("LibraryButtonHomeOnly" to false, "HomeLibrary" to null, "BrowseLibrary" to "gone"))
        val main = main()
        advanceUntilIdle()

        assertEquals(KomgaLibraryId("l1"), main.browseScreen().libraryId)
        assertEquals(emptyList(), main.existingLibraries("gone", libraries.value), "Home: all libraries")
    }

    // --- Go online

    @Test
    fun `offline with a Komga server to go back to shows Go online`() = runTest {
        offline.repo.putOfflineMode(true)
        val main = main()
        advanceUntilIdle()

        assertTrue(main.showGoOnline.value)
    }

    @Test
    fun `offline with only folders on the device has no Go online`() = runTest {
        hasKomgaServer = false
        offline.repo.putOfflineMode(true)
        val main = main()
        advanceUntilIdle()

        assertFalse(main.showGoOnline.value)
    }

    // --- Pages Komga deleted

    @Test
    fun `the book open is deleted, its series opens`() = runTest {
        val main = main()
        val nav = navigator(HomeScreen(), BookScreen(KomgaBookId("b1"), BookSiblingsContext.Series))
        main.initialize(nav)

        events.emit(KomgaEvent.BookDeleted(KomgaBookId("b1"), KomgaSeriesId("s1"), KomgaLibraryId("l1")))

        assertEquals(KomgaSeriesId("s1"), assertIs<SeriesScreen>(nav.lastItem).seriesId)
    }

    @Test
    fun `another book deleted leaves the page alone`() = runTest {
        val main = main()
        val nav = navigator(BookScreen(KomgaBookId("b1"), BookSiblingsContext.Series))
        main.initialize(nav)

        events.emit(KomgaEvent.BookDeleted(KomgaBookId("b2"), KomgaSeriesId("s1"), KomgaLibraryId("l1")))

        assertEquals(KomgaBookId("b1"), assertIs<BookScreen>(nav.lastItem).bookId)
    }

    @Test
    fun `the series open is deleted, its library opens`() = runTest {
        val main = main()
        val nav = navigator(SeriesScreen(KomgaSeriesId("s1")))
        main.initialize(nav)

        events.emit(KomgaEvent.SeriesDeleted(KomgaSeriesId("s1"), KomgaLibraryId("l1")))

        assertEquals(KomgaLibraryId("l1"), assertIs<LibraryScreen>(nav.lastItem).libraryId)
    }

    @Test
    fun `another series deleted leaves the series open alone`() = runTest {
        val main = main()
        val nav = navigator(SeriesScreen(KomgaSeriesId("s1")))
        main.initialize(nav)

        events.emit(KomgaEvent.SeriesDeleted(KomgaSeriesId("s2"), KomgaLibraryId("l1")))

        assertEquals(KomgaSeriesId("s1"), assertIs<SeriesScreen>(nav.lastItem).seriesId)
    }

    @Test
    fun `the library open is deleted, Home opens`() = runTest {
        val main = main()
        val nav = navigator(LibraryScreen(KomgaLibraryId("l1")))
        main.initialize(nav)

        events.emit(KomgaEvent.LibraryDeleted(KomgaLibraryId("l1")))

        assertIs<HomeScreen>(nav.lastItem)
    }

    @Test
    fun `a deletion before the page is ready doesn't stop the ones after it`() = runTest {
        val main = main()
        events.emit(KomgaEvent.BookDeleted(KomgaBookId("b9"), KomgaSeriesId("s9"), KomgaLibraryId("l1")))
        val nav = navigator(LibraryScreen(KomgaLibraryId("l1")))
        main.initialize(nav)

        events.emit(KomgaEvent.LibraryDeleted(KomgaLibraryId("l1")))

        assertIs<HomeScreen>(nav.lastItem)
    }

}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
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
import snd.komelia.homefilters.BooksHomeScreenFilter
import snd.komelia.homefilters.HomeScreenFilter
import snd.komelia.homefilters.HomeScreenFilterRepository
import snd.komelia.homefilters.SeriesHomeScreenFilter
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.LoadState
import snd.komelia.ui.fake
import snd.komelia.ui.home.BookFilterData
import snd.komelia.ui.home.HomeViewModel
import snd.komelia.ui.home.RememberedHomes
import snd.komelia.ui.home.edit.BookFilterEditState
import snd.komelia.ui.home.edit.FilterEditViewModel
import snd.komelia.ui.home.edit.SeriesFilterEditState
import snd.komelia.remembered.RememberedHero
import snd.komelia.remembered.RememberedHome
import snd.komelia.remembered.RememberedShelf
import snd.komelia.ui.suspending
import snd.komelia.ui.vm.TestData.book
import snd.komelia.ui.vm.TestData.page
import snd.komelia.ui.vm.TestData.series
import snd.komga.client.book.KomgaBookSearch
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
import kotlin.time.Duration.Companion.seconds

/** Home: the Continue reading card, the shelves, On this device, and reloading when Komga reports changes. */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    // the server: books being read (newest first, as Komga sorts them), unread ones, the series' books in order
    private var reading = listOf<KomeliaBook>()
    private var unread = listOf<KomeliaBook>()
    private var shelfBooks = listOf(book("deck1"))
    private var heroFails = false
    private var shelfFails = false
    private var seriesShelvesFail = false

    // fork: Home kept from the last time; the server's Keep reading waits for [shelfGate] when there is one
    private var kept: RememberedHome? = null
    private var shelfGate: CompletableDeferred<Unit>? = null

    // what was asked
    private val onDeckAsked = mutableListOf<List<KomgaLibraryId>?>()
    private val updatedAsked = mutableListOf<List<KomgaLibraryId>?>()
    private var newSeriesAsked = 0
    private val conditionsAsked = mutableListOf<String>()

    private val events = MutableSharedFlow<KomgaEvent>(extraBufferCapacity = 10)
    private val notifications = AppNotifications()
    private val downloaded = MutableStateFlow<Map<KomgaSeriesId, Int>>(emptyMap())

    private val filters = Store<HomeScreenFilterRepository>(
        mapOf(
            "Filters" to listOf<HomeScreenFilter>(
                BooksHomeScreenFilter.OnDeck(order = 1, label = "Keep reading", pageSize = 20),
                SeriesHomeScreenFilter.RecentlyAdded(order = 2, label = "Recently added", pageSize = 20, hidden = true),
                SeriesHomeScreenFilter.RecentlyUpdated(order = 3, label = "Recently updated", pageSize = 20),
            )
        )
    )

    private val bookApi = fake<KomgaBookApi> { method, args ->
        when (method.name) {
            "getBooksOnDeck" -> {
                @Suppress("UNCHECKED_CAST")
                onDeckAsked += args[0] as List<KomgaLibraryId>?
                suspending(args) {
                    shelfGate?.await()
                    if (shelfFails) error("server error") else page(shelfBooks)
                }
            }

            "getBookList" -> when (val first = args[0]) {
                // Up next: the books after the one read, in the same series
                is KomgaBookSearch -> suspending(args) {
                    val all = (reading + unread).filter { it.seriesId.value in first.condition.toString() }
                    page(all.sortedBy { it.metadata.numberSort })
                }
                // the Continue reading card's books being read, or On this device's unread ones
                else -> {
                    val condition = first!!.javaClass.getMethod("toBookCondition").invoke(first).toString()
                    conditionsAsked += condition
                    suspending(args) {
                        when {
                            heroFails -> error("server error")
                            "IN_PROGRESS" in condition -> page(reading)
                            else -> page(unread)
                        }
                    }
                }
            }

            else -> error("unexpected ${method.name}")
        }
    }

    private val seriesApi = fake<KomgaSeriesApi> { method, args ->
        when (method.name) {
            "getNewSeries" -> {
                newSeriesAsked++
                suspending(args) { page(listOf(series("new1"))) }
            }

            "getUpdatedSeries" -> {
                @Suppress("UNCHECKED_CAST")
                updatedAsked += args[0] as List<KomgaLibraryId>?
                suspending(args) { if (seriesShelvesFail) error("server error") else page(listOf(series("upd1"))) }
            }

            else -> error("unexpected ${method.name}")
        }
    }

    private var model: HomeViewModel? = null

    private fun TestScope.home(
        libraries: List<String> = emptyList(),
        remembers: Boolean = false,
    ): HomeViewModel {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        return fresh {
            HomeViewModel(
            libraries = libraries.map { KomgaLibraryId(it) },
            seriesApi = seriesApi,
            bookApi = bookApi,
            appNotifications = notifications,
            komgaEvents = events,
            filterRepository = filters.repo,
            taskEmitter = null,
            downloadedSeries = downloaded,
            cardWidthFlow = flowOf(150.dp),
            remembered = if (!remembers) {
                null
            } else {
                RememberedHomes(load = { kept }, keep = { kept = it }, atHand = { keptAtHand })
            },
            )
        }.also { model = it }
    }

    @AfterTest
    fun tearDown() {
        disposeTestModels()
        Dispatchers.resetMain()
    }

    @Test
    fun `the card shows the book read last and the next three of its series`() = runTest {
        reading = listOf(
            book("b2", number = 2f, progress = 5 to "2026-12-02T10:00:00Z"),
            book("x1", series = "s9", progress = 3 to "2026-12-01T10:00:00Z"),
        )
        unread = (3..6).map { book("b$it", number = it.toFloat()) }
        val home = home()

        home.initialize()

        assertIs<LoadState.Success<Unit>>(home.state.value)
        assertEquals("b2", home.hero.value?.book?.id?.value)
        assertEquals(listOf("b3", "b4", "b5"), home.hero.value?.upNext?.map { it.id.value })
    }

    @Test
    fun `shelves come in their order, and a hidden one isn't loaded`() = runTest {
        val home = home()

        home.initialize()

        assertEquals(listOf("Keep reading", "Recently updated"), home.currentFilters.value.map { it.filter.label })
        assertEquals(0, newSeriesAsked, "Recently added is turned off in Customize")
    }

    @Test
    fun `nothing being read leaves the card out`() = runTest {
        val home = home()

        home.initialize()

        assertNull(home.hero.value)
        assertIs<LoadState.Success<Unit>>(home.state.value)
    }

    @Test
    fun `a card that can't load leaves the shelves standing`() = runTest {
        heroFails = true
        val home = home()

        home.initialize()

        assertIs<LoadState.Success<Unit>>(home.state.value)
        assertNull(home.hero.value)
        assertEquals(2, home.currentFilters.value.size)
    }

    @Test
    fun `a shelf that can't load leaves the other shelves, and says so on its own`() = runTest {
        shelfFails = true
        val home = home()

        home.initialize()

        assertIs<LoadState.Success<Unit>>(home.state.value)
        val (deck, updated) = home.currentFilters.value
        assertEquals("Keep reading" to true, deck.filter.label to deck.failed)
        assertEquals("Recently updated" to false, updated.filter.label to updated.failed)
        assertEquals(emptyList(), notifications.getNotifications().first().toList(), "no notice: the shelf says it")
    }

    @Test
    fun `a shelf that can't be brought up to date keeps what it showed`() = runTest {
        val home = home()
        home.initialize()

        shelfFails = true
        home.reload()

        val deck = home.currentFilters.value.first() as BookFilterData
        assertTrue(deck.failed)
        assertEquals(listOf("deck1"), deck.books.map { it.id.value })
    }

    @Test
    fun `Try again on a shelf that loads now clears its problem`() = runTest {
        shelfFails = true
        val home = home()
        home.initialize()

        shelfFails = false
        home.reload()

        assertFalse(home.currentFilters.value.first().failed)
    }

    @Test
    fun `every shelf failing shows Home's error, with a notice`() = runTest {
        shelfFails = true
        seriesShelvesFail = true
        val home = home()

        home.initialize()

        assertIs<LoadState.Error>(home.state.value)
        assertEquals(1, notifications.getNotifications().first().size)
    }

    @Test
    fun `Home for some libraries asks for those only`() = runTest {
        reading = listOf(book("b1", library = "l2", progress = 1 to "2026-12-02T10:00:00Z"))
        val home = home(libraries = listOf("l2"))

        home.initialize()

        assertEquals<List<List<KomgaLibraryId>?>>(listOf(listOf(KomgaLibraryId("l2"))), onDeckAsked)
        assertEquals<List<List<KomgaLibraryId>?>>(listOf(listOf(KomgaLibraryId("l2"))), updatedAsked)
        assertTrue(conditionsAsked.all { "l2" in it }, "the card's books too: $conditionsAsked")
    }

    @Test
    fun `Home for all libraries names none`() = runTest {
        val home = home()

        home.initialize()

        assertEquals(listOf<List<KomgaLibraryId>?>(null), onDeckAsked)
        assertEquals(listOf<List<KomgaLibraryId>?>(null), updatedAsked)
    }

    @Test
    fun `On this device has its own card, from the books downloaded`() = runTest {
        reading = listOf(
            book("streamed", series = "s1", progress = 4 to "2026-12-02T10:00:00Z"),
            book("here", series = "s2", progress = 2 to "2026-12-01T10:00:00Z", downloaded = true),
        )
        val home = home()

        home.initialize()

        assertEquals("streamed", home.hero.value?.book?.id?.value)
        assertEquals("here", home.heroLocal.value?.book?.id?.value)
    }

    @Test
    fun `On this device lists the downloaded books not started yet`() = runTest {
        downloaded.value = mapOf(KomgaSeriesId("s2") to 1)
        unread = listOf(book("d1", series = "s2", downloaded = true), book("n1", series = "s2", number = 2f))
        val home = home()
        home.initialize()

        home.setLocalOnly(true)

        assertEquals(listOf("d1"), home.unstartedLocal.value.map { it.id.value })
    }

    @Test
    fun `nothing downloaded asks the server nothing for On this device`() = runTest {
        val home = home()
        home.initialize()
        val asked = conditionsAsked.size

        home.setLocalOnly(true)

        assertEquals(emptyList<KomeliaBook>(), home.unstartedLocal.value)
        assertEquals(asked, conditionsAsked.size)
    }

    @Test
    fun `changes on the server reload Home once they stop coming`() = runTest {
        val home = home()
        home.initialize()
        assertEquals(1, onDeckAsked.size)

        repeat(3) { events.emit(KomgaEvent.BookChanged(book("b$it").id, KomgaSeriesId("s1"), KomgaLibraryId("l1"))) }
        assertEquals(1, onDeckAsked.size, "not at each change")
        advanceTimeBy(5.seconds)

        assertEquals(2, onDeckAsked.size, "once for the burst")
    }

    @Test
    fun `while Home isn't shown, changes wait until it is`() = runTest {
        val home = home()
        home.initialize()
        home.stopKomgaEventsHandler()

        events.emit(KomgaEvent.BookChanged(book("b1").id, KomgaSeriesId("s1"), KomgaLibraryId("l1")))
        advanceTimeBy(5.seconds)
        assertEquals(1, onDeckAsked.size)

        home.startKomgaEventsHandler()
        advanceUntilIdle()
        assertEquals(2, onDeckAsked.size)
    }

    @Test
    fun `Customize saves the shelves in their new order, and Home follows`() = runTest {
        val home = home()
        home.initialize()
        val (deck, added, updated) = filters.value<List<HomeScreenFilter>>("Filters")

        home.saveCustomization(listOf(updated, deck, added.withHidden(false)))
        advanceUntilIdle()

        val saved = filters.value<List<HomeScreenFilter>>("Filters")
        assertEquals(listOf("Recently updated" to 1, "Keep reading" to 2, "Recently added" to 3),
            saved.map { it.label to it.order })
        assertEquals(listOf("Recently updated", "Keep reading", "Recently added"),
            home.currentFilters.value.map { it.filter.label })
    }

    // fork: Home as it was shown the last time, at once, brought up to date in place

    private val keepReading = BooksHomeScreenFilter.OnDeck(order = 1, label = "Keep reading", pageSize = 20)

    private fun keptHome(vararg books: String, hero: String? = null) = RememberedHome(
        shelves = listOf(RememberedShelf(keepReading, books = books.map { book(it) })),
        hero = hero?.let { RememberedHero(book(it), emptyList()) },
    )

    private fun HomeViewModel.keepReadingShown() =
        (currentFilters.value.first { it.filter.label == "Keep reading" } as BookFilterData).books.map { it.id.value }

    /** what the store has read already (the sign-in read it): Home shows it before initialize() */
    private var keptAtHand: RememberedHome? = null

    @Test
    fun `what was kept and is at hand is on Home's very first frame, before it starts`() = runTest {
        kept = keptHome("old1", "old2", hero = "read1")
        keptAtHand = kept
        shelfGate = CompletableDeferred()

        val home = home(remembers = true)

        assertIs<LoadState.Success<Unit>>(home.state.value, "no empty Home while the file is read")
        assertEquals(listOf("old1", "old2"), home.keepReadingShown())
        assertEquals("read1", home.hero.value?.book?.id?.value)

        home.initialize()
        assertEquals(listOf("old1", "old2"), home.keepReadingShown(), "still shown, matched to Home's rows")
        assertTrue(home.refreshing.value, "and the server is asked")
    }

    @Test
    fun `what Home showed the last time shows at once, before the server answers`() = runTest {
        kept = keptHome("old1", "old2", hero = "read1")
        shelfGate = CompletableDeferred()
        val home = home(remembers = true)

        home.initialize()

        assertIs<LoadState.Success<Unit>>(home.state.value, "no waiting for the server")
        assertEquals(listOf("old1", "old2"), home.keepReadingShown())
        assertEquals("read1", home.hero.value?.book?.id?.value)
        assertTrue(home.refreshing.value, "the bud breathes while the server is asked")
    }

    @Test
    fun `the server's answer replaces it in place and is kept for the next start`() = runTest {
        kept = keptHome("old1")
        shelfGate = CompletableDeferred()
        val home = home(remembers = true)
        home.initialize()

        shelfGate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("deck1"), home.keepReadingShown())
        assertFalse(home.refreshing.value)
        assertEquals(listOf("deck1"), kept?.shelves?.first()?.books?.map { it.id.value }, "kept for the next start")
    }

    @Test
    fun `a server that doesn't answer leaves it standing, with no error page and no notice`() = runTest {
        kept = keptHome("old1", hero = "read1")
        shelfFails = true
        seriesShelvesFail = true
        heroFails = true
        val home = home(remembers = true)

        home.initialize()
        advanceUntilIdle()

        assertIs<LoadState.Success<Unit>>(home.state.value)
        assertEquals(listOf("old1"), home.keepReadingShown())
        assertEquals("read1", home.hero.value?.book?.id?.value, "the card stays too")
        assertFalse(home.refreshing.value, "the bud stops; the server check says what's wrong")
        assertEquals(emptyList(), notifications.getNotifications().first().toList())
    }

    @Test
    fun `nothing kept, Home waits for the server as before, then keeps what it shows`() = runTest {
        val home = home(remembers = true)

        home.initialize()

        assertFalse(home.refreshing.value)
        assertEquals(listOf("deck1"), home.keepReadingShown())
        assertEquals(listOf("Keep reading", "Recently updated"), kept?.shelves?.map { it.filter.label })
    }

    @Test
    fun `a shelf kept that's no longer on Home isn't shown`() = runTest {
        kept = RememberedHome(
            shelves = listOf(
                RememberedShelf(keepReading, books = listOf(book("old1"))),
                RememberedShelf(BooksHomeScreenFilter.OnDeck(order = 9, label = "Gone", pageSize = 5)),
            ),
        )
        shelfGate = CompletableDeferred()
        val home = home(remembers = true)

        home.initialize()

        assertEquals(listOf("Keep reading"), home.currentFilters.value.map { it.filter.label })
    }

    // -------------------------------------------------------------------------------------------- the row editor
    private fun editor(home: HomeViewModel?) = fresh {
        FilterEditViewModel(
            initialFilters = home?.currentFilters?.value, appNotifications = notifications, bookApi = bookApi,
            seriesApi = seriesApi, readListApi = fake(), collectionApi = fake(), referentialApi = fake(),
            filterRepository = filters.repo, libraries = flowOf(emptyList()), cardWidthFlow = flowOf(150.dp),
        )
    }

    private suspend fun savedRows() = filters.repo.getFilters().first()

    @Test
    fun `leaving the row editor keeps every row, also those turned off`() = runTest {
        val home = home()
        home.initialize()
        val before = savedRows()

        val editor = editor(home)
        editor.initialize()
        assertEquals(listOf(false, true, false), editor.filters.value.map { it.hidden })
        editor.onEditEnd()
        assertEquals(before, savedRows())
    }

    @Test
    fun `the row editor opened before Home has loaded keeps the rows, and asks for what is in them`() = runTest {
        home()
        val before = savedRows()
        val editor = editor(null)
        editor.onEditEnd()
        assertEquals(before, savedRows(), "left before the rows were read")

        editor.initialize()
        advanceUntilIdle()
        val inThem = editor.filters.value.map { row ->
            when (row) {
                is BookFilterEditState -> row.books.value.map { it.id.value }
                is SeriesFilterEditState -> row.series.value.map { it.id.value }
            }
        }
        assertEquals(listOf(listOf("deck1"), listOf("new1"), listOf("upd1")), inThem)
        editor.onEditEnd()
        assertEquals(before, savedRows())
    }

    @Test
    fun `what is changed in the row editor is saved, and only that`() = runTest {
        val home = home()
        home.initialize()
        val before = savedRows()
        val editor = editor(home)
        editor.initialize()

        editor.filters.value[1].label.value = "New here"
        editor.onFilterReorder(2, 0)
        editor.onFilterAdd(FilterEditViewModel.FilterType.Series)
        editor.initialize() // the screen comes back: what was changed stays
        editor.onEditEnd()

        val after = savedRows()
        assertEquals(listOf("Recently updated", "Keep reading", "New here", "Series Filter"), after.map { it.label })
        assertEquals(listOf(1, 2, 3, 4), after.map { it.order })
        assertEquals(listOf(false, false, true, false), after.map { it.hidden }, "with another name still turned off")
        assertEquals(before[2].withOrder(1), after[0])

        val again = editor(home)
        again.initialize()
        again.onFilterRemove(again.filters.value[0])
        again.onEditEnd()
        assertEquals(listOf("Keep reading", "New here", "Series Filter"), savedRows().map { it.label })
    }
}

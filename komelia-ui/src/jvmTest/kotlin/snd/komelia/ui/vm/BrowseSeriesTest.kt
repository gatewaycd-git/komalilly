// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaReferentialApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.ui.LoadState
import snd.komelia.ui.fake
import snd.komelia.ui.library.LibrarySeriesTabState
import snd.komelia.ui.library.LibrarySeriesTabState.SeriesSort
import snd.komelia.ui.suspending
import snd.komelia.ui.vm.TestData.cut
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.user.KomgaUserId
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull

/** Browse › Series: page by page or without end, the A–Z strip, choosing several, and what Komga changes. */
@OptIn(ExperimentalCoroutinesApi::class)
class BrowseSeriesTest {
    private val events = MutableSharedFlow<KomgaEvent>(extraBufferCapacity = 10)
    private val libraries = MutableStateFlow(listOf(KomgaLibraryId("l1")))

    // the server: 60 series with A, one with C, 9 with Z
    private var series = List(60) { TestData.series("a$it", title = "A$it") } + TestData.series("c", title = "C") +
        List(9) { TestData.series("z$it", title = "Z$it") }
    private var counts: Map<String, Int>? = mapOf("a" to 60, "c" to 1, "z" to 9)
    private var fails = false
    private var gate: CompletableDeferred<Unit>? = null
    private val asked = mutableListOf<Pair<String?, KomgaPageRequest>>()
    private val beginsWith = Regex("""BeginsWith\(\w+=(\w)\)""")

    /** The condition a builder has gathered, in words. */
    private fun conditionOf(builder: Any?) =
        checkNotNull(builder).javaClass.getMethod("toSeriesCondition").invoke(builder).toString()

    private val seriesApi = fake<KomgaSeriesApi> { method, args ->
        when (method.name.substringBefore('-')) {
            "getSeriesList" -> suspending(args) {
                if (fails) throw IOException("no server")
                asked += args[1] as String? to args[2] as KomgaPageRequest
                val slow = gate
                gate = null
                slow?.await()
                val letter = beginsWith.find(conditionOf(args[0]))?.groupValues?.get(1)
                val start = letter ?: args[1] as String?
                cut(series.filter { it.metadata.title.startsWith(start.orEmpty()) }, args[2] as KomgaPageRequest)
            }

            "getFirstCharacterCounts" -> suspending(args) { counts }
            else -> error("unexpected ${method.name}")
        }
    }
    private val referentialApi = fake<KomgaReferentialApi> { _, args -> suspending(args) { emptyList<Any>() } }

    private fun TestScope.browse(endless: Boolean, strip: Boolean = false): LibrarySeriesTabState {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val settings = Store<CommonSettingsRepository>(
            mapOf("EndlessScroll" to endless, "AlphabetStrip" to strip, "SeriesPageLoadSize" to 20)
        )
        return fresh {
            LibrarySeriesTabState(
                seriesApi, referentialApi, AppNotifications(), events, settings.repo, libraries, null,
                MutableStateFlow(170.dp),
            )
        }.also { it.initialize() }
    }

    @AfterTest
    fun tearDown() {
        disposeTestModels()
        Dispatchers.resetMain()
    }

    private fun LibrarySeriesTabState.shown() = series.map { it.id.value }

    @Test
    fun `without end each part follows the one before, up to the last`() = runTest {
        val tab = browse(endless = true)
        advanceUntilIdle()
        assertEquals(20 to 70, tab.series.size to tab.totalSeriesCount)
        repeat(5) {
            tab.loadMore()
            advanceUntilIdle()
        }
        assertEquals(series.map { it.id.value }, tab.shown())
        assertEquals(4, asked.size, "nothing is asked for past the end")
    }

    @Test
    fun `a letter far down brings in all before it, and going on leaves no gap`() = runTest {
        val tab = browse(endless = true)
        advanceUntilIdle()
        assertEquals(mapOf('A' to 0, 'C' to 60, 'Z' to 61), tab.letters.value?.filter { it.second != null }?.toMap())
        assertEquals(27, tab.letters.value?.size, "the letters without a series are there, greyed")
        assertEquals(35, tab.loadUpTo(35))
        assertEquals(series.take(tab.series.size).map { it.id.value }, tab.shown())
        tab.loadMore()
        tab.loadMore()
        advanceUntilIdle()
        assertEquals(series.take(tab.series.size).map { it.id.value }, tab.shown(), "none missing, none twice")
        assertEquals(10, tab.loadUpTo(10), "loaded already")
    }

    @Test
    fun `what is chosen is only what is listed`() = runTest {
        val tab = browse(endless = true)
        advanceUntilIdle()
        tab.series.take(2).forEach { tab.onSeriesSelect(it) }
        series = series.drop(1)
        tab.reload()
        advanceUntilIdle()
        assertEquals(listOf("a1") to true, tab.selectedSeries.map { it.id.value } to tab.isInEditMode.value)
        tab.filterState.onSearchTermChange("Z")
        advanceUntilIdle()
        assertEquals(0 to false, tab.selectedSeries.size to tab.isInEditMode.value)
    }

    @Test
    fun `a slow answer to a change doesn't bring back the list from before a search`() = lateAnswer(parts = 1)

    @Test
    fun `nor does it with more of the list loaded`() = lateAnswer(parts = 2)

    private fun lateAnswer(parts: Int) = runTest {
        val tab = browse(endless = true)
        advanceUntilIdle()
        repeat(parts - 1) {
            tab.loadMore()
            advanceUntilIdle()
        }
        val slow = CompletableDeferred<Unit>()
        gate = slow
        events.emit(KomgaEvent.SeriesChanged(KomgaSeriesId("a1"), KomgaLibraryId("l1")))
        advanceTimeBy(1_500)
        tab.filterState.onSearchTermChange("Z")
        advanceUntilIdle()
        slow.complete(Unit)
        advanceUntilIdle()
        assertEquals(List(9) { "z$it" }, tab.shown())
    }

    @Test
    fun `with page numbers a letter opens its page`() = runTest {
        val tab = browse(endless = false)
        advanceUntilIdle()
        tab.onSeriesSelect(tab.series.first())
        tab.onPageChange(4)
        advanceUntilIdle()
        assertEquals(listOf("c") + List(9) { "z$it" }, tab.shown())
        assertFalse(tab.isInEditMode.value, "another page: nothing of it is selected")
        assertEquals(5, tab.loadUpTo(25))
        assertEquals("a25", tab.shown()[5])
        tab.onPageSizeChange(50)
        advanceUntilIdle()
        assertEquals(listOf(50, 2, 1), listOf(tab.series.size, tab.totalSeriesPages, tab.currentSeriesPage))
    }

    @Test
    fun `letters are counted one by one where all at once isn't possible, and turned round with the order`() = runTest {
        counts = null
        val tab = browse(endless = true)
        advanceUntilIdle()
        assertEquals(mapOf('A' to 0, 'C' to 60, 'Z' to 61), tab.letters.value?.filter { it.second != null }?.toMap())
        counts = mapOf("a" to 60, "c" to 1, "z" to 9, "1" to 2, "é" to 1)
        tab.filterState.onSortOrderChange(SeriesSort.TITLE_DESC)
        advanceUntilIdle()
        val used = tab.letters.value.orEmpty().filter { it.second != null }.map { it.first }
        assertEquals("ZC", used.take(2).joinToString(""))
        assertEquals('#', tab.letters.value?.last()?.first)
        tab.filterState.onSortOrderChange(SeriesSort.UPDATED_DESC)
        advanceUntilIdle()
        assertEquals(emptyList(), tab.letters.value, "only a list by title has letters")
    }

    @Test
    fun `with the strip on only orders by title are offered, and a search is passed on`() = runTest {
        val tab = browse(endless = true, strip = true)
        advanceUntilIdle()
        assertEquals(SeriesSort.TITLE_ASC, tab.filterState.state.value.sortOrder)
        tab.filterState.onSearchTermChange("tall")
        advanceUntilIdle()
        assertEquals("tall", asked.last().first)
        tab.filterState.onSearchTermChange(" ")
        advanceUntilIdle()
        assertNull(asked.last().first)
    }

    @Test
    fun `what Komga changes is loaded again, as much as was there, and only for these libraries`() = runTest {
        val tab = browse(endless = true)
        advanceUntilIdle()
        tab.loadMore()
        advanceUntilIdle()
        asked.clear()
        events.emit(KomgaEvent.SeriesChanged(KomgaSeriesId("a1"), KomgaLibraryId("another")))
        events.emit(KomgaEvent.ReadProgressSeriesChanged(KomgaSeriesId("z1"), KomgaUserId("u")))
        advanceUntilIdle()
        assertEquals(0, asked.size)
        series = series.drop(1)
        tab.stopKomgaEventHandler()
        events.emit(KomgaEvent.SeriesDeleted(KomgaSeriesId("a0"), KomgaLibraryId("l1")))
        advanceUntilIdle()
        assertEquals("a0", tab.shown().first(), "not while another page is open")
        tab.startKomgaEventHandler()
        advanceUntilIdle()
        assertEquals("a1" to 40, tab.shown().first() to tab.series.size)
    }

    @Test
    fun `a server that doesn't answer is said, and trying again shows the list`() = runTest {
        fails = true
        val tab = browse(endless = true)
        advanceUntilIdle()
        assertIs<LoadState.Error>(tab.state.value)
        fails = false
        tab.reload()
        advanceUntilIdle()
        assertIs<LoadState.Success<Unit>>(tab.state.value)
        assertEquals(20, tab.series.size)
    }

    @Test
    fun `a slow next part doesn't mix into the list of a search`() = runTest {
        val tab = browse(endless = true)
        advanceUntilIdle()
        val slow = CompletableDeferred<Unit>()
        gate = slow
        tab.loadMore()
        tab.filterState.onSearchTermChange("Z")
        advanceUntilIdle()
        slow.complete(Unit)
        advanceUntilIdle()
        assertEquals(List(9) { "z$it" }, tab.shown())
    }
}

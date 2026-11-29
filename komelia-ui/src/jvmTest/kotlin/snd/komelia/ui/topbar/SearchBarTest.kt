// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.topbar

import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.ui.fake
import snd.komelia.ui.suspending
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.common.Page
import snd.komga.client.common.Pageable
import snd.komga.client.common.Sort
import snd.komga.client.series.KomgaSeriesSearch
import java.util.Collections
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/** Typing on replaces a search that is still running: it waited for the old one's answer. */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchBarTest {
    private val asked: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val slowServer = CompletableDeferred<Unit>()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(Dispatchers.Default)

    @AfterTest
    fun cleanup() = Dispatchers.resetMain()

    private fun <T> emptyPage(): Page<T> {
        val sort = Sort(sorted = false, unsorted = true, empty = true)
        return Page(
            content = emptyList(),
            pageable = Pageable(sort, pageNumber = 0, pageSize = 10, offset = 0, paged = true, unpaged = false),
            totalElements = 0, totalPages = 0, last = true, number = 0, sort = sort, first = true,
            numberOfElements = 0, size = 10, empty = true,
        )
    }

    private suspend fun answer(kind: String, query: String?) {
        asked += "$kind $query"
        if (query == "bl") slowServer.await()
    }

    private val search = SearchBarState(
        seriesApi = fake<KomgaSeriesApi> { _, args ->
            suspending(args) {
                answer("series", (args[0] as KomgaSeriesSearch).fullTextSearch)
                emptyPage<Any>()
            }
        },
        bookApi = fake<KomgaBookApi> { _, args ->
            suspending(args) {
                answer("books", (args[0] as KomgaBookSearch).fullTextSearch)
                emptyPage<Any>()
            }
        },
        appNotifications = AppNotifications(),
        libraries = MutableStateFlow(emptyList()),
    )

    private fun type(text: String) {
        search.onQueryChange(text)
        Snapshot.sendApplyNotifications()
    }

    private suspend fun eventually(what: String, condition: () -> Boolean) {
        repeat(120) {
            if (condition()) return
            delay(25)
        }
        assertTrue(condition(), "$what; asked: $asked")
    }

    @Test
    fun `a new search doesn't wait for the old one`() = runBlocking {
        type("bl")
        eventually("the first search starts") { "series bl" in asked }
        type("black")
        eventually("the second search starts while the server still works on the first") { "series black" in asked }
    }

    @Test
    fun `series and books are asked for at once`() = runBlocking {
        type("bl")
        eventually("both asked while the server is slow") { "series bl" in asked && "books bl" in asked }
    }
}

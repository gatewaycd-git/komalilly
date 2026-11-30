// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import kotlinx.coroutines.runBlocking
import snd.komelia.komga.api.KomgaApi
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.search.KomgaSearchCondition
import snd.komga.client.search.KomgaSearchOperator
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.allOfSeries
import snd.komga.client.series.KomgaSeriesSearch
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/**
 * Libraries switched off in Settings > Accounts & libraries: lists across libraries leave them out, lists that name
 * their library, series, collection or read list are untouched, and nothing changes while none is hidden.
 */
class HiddenLibrariesTest {
    private class Captured(val method: String, val args: List<Any?>) : RuntimeException()

    private inline fun <reified T> recorder(): T {
        val handler = InvocationHandler { _, method, args ->
            if (method.name in setOf("toString", "hashCode", "equals")) return@InvocationHandler null
            throw Captured(method.name, args?.dropLast(1).orEmpty())
        }
        return Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java), handler) as T
    }

    private val comics = KomgaLibraryId("comics")
    private val snakes = KomgaLibraryId("snakes")
    private val local = KomgaLibraryId("local")

    private fun api(hidden: Set<KomgaLibraryId>): KomgaApi {
        val series = recorder<KomgaSeriesApi>()
        val books = recorder<KomgaBookApi>()
        val inner = Proxy.newProxyInstance(KomgaApi::class.java.classLoader, arrayOf(KomgaApi::class.java)) { _, m, _ ->
            when (m.name) {
                "getSeriesApi" -> series
                "getBookApi" -> books
                else -> null
            }
        } as KomgaApi
        return HiddenLibrariesKomgaApi(inner, { hidden }, { listOf(comics, local).filterNot { it in hidden } })
    }

    private fun capture(block: suspend () -> Unit): Captured =
        runCatching { runBlocking { block() } }.exceptionOrNull() as Captured

    private val notSnakes = KomgaSearchCondition.LibraryId(KomgaSearchOperator.IsNot(snakes))

    /** The A-Z strip counts what the list shows. */
    @Test
    fun theLettersLeaveHiddenLibrariesOutToo() {
        val search = KomgaSeriesSearch(null, "q")
        val asked = capture { api(setOf(snakes)).seriesApi.getFirstCharacterCounts(search) }
        assertEquals("getFirstCharacterCounts", asked.method)
        val sent = asked.args.single() as KomgaSeriesSearch
        assertEquals(KomgaSearchCondition.AllOfSeries(listOf(notSnakes)), sent.condition)
        assertEquals("q", sent.fullTextSearch)
        assertSame(search, capture { api(emptySet()).seriesApi.getFirstCharacterCounts(search) }.args.single())
    }

    @Test
    fun allLibrariesLeavesHiddenOnesOut() {
        val api = api(setOf(snakes))
        val series = capture { api.seriesApi.getSeriesList(KomgaSeriesSearch(null, "night")) }
        val search = series.args[0] as KomgaSeriesSearch
        assertEquals(KomgaSearchCondition.AllOfSeries(listOf(notSnakes)), search.condition)
        assertEquals("night", search.fullTextSearch)

        val read = allOfBooks { isNotDeleted() }.toBookCondition()
        val books = capture { api.bookApi.getBookList(KomgaBookSearch(read)) }
        assertEquals(
            KomgaSearchCondition.AllOfBook(listOf(read, notSnakes)),
            (books.args[0] as KomgaBookSearch).condition,
        )
    }

    @Test
    fun namedLibrariesAndSeriesAreLeftAlone() {
        val api = api(setOf(snakes))
        val inComics = allOfSeries { library { isEqualTo(comics) } }.toSeriesCondition()
        val search = KomgaSeriesSearch(inComics)
        val captured = capture { api.seriesApi.getSeriesList(search) }
        assertSame(search, captured.args[0])
    }

    @Test
    fun onDeckAndShelvesUseTheShownLibraries() {
        val api = api(setOf(snakes))
        assertEquals(listOf(comics, local), capture { api.bookApi.getBooksOnDeck(null) }.args[0])
        assertEquals(listOf(comics, local), capture { api.seriesApi.getNewSeries(null) }.args[0])
        assertEquals(listOf(snakes), capture { api.seriesApi.getUpdatedSeries(listOf(snakes)) }.args[0])
    }

    @Test
    fun nothingHiddenChangesNothing() {
        val api = api(emptySet())
        val search = KomgaSeriesSearch(null, "night")
        assertSame(search, capture { api.seriesApi.getSeriesList(search) }.args[0])
        assertEquals(null, capture { api.bookApi.getBooksOnDeck(null) }.args[0])
    }
}

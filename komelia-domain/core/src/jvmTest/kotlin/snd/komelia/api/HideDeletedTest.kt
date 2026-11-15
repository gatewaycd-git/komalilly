// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import snd.komelia.komga.api.KomgaApi
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaCollectionsApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.collection.KomgaCollectionQuery
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.readlist.KomgaReadListQuery
import snd.komga.client.search.KomgaSearchCondition
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.allOfSeries
import snd.komga.client.series.KomgaSeriesSearch
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * "Show unavailable books" off (the default) must ask Komga for non-deleted items only, on every list path;
 * on, requests must pass through untouched. A fake api records what SwitchingKomgaApi forwards.
 */
class HideDeletedTest {

    /** Thrown by the fake api with the arguments it received, so no real Page has to be built. */
    private class Captured(val method: String, val args: List<Any?>) : RuntimeException()

    private inline fun <reified T> recorder(): T {
        val handler = InvocationHandler { _, method, args ->
            if (method.name in setOf("toString", "hashCode", "equals")) return@InvocationHandler null
            throw Captured(method.name, args?.dropLast(1).orEmpty()) // last arg is the coroutine continuation
        }
        return Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java), handler) as T
    }

    private fun api(hide: Boolean): KomgaApi {
        val series = recorder<KomgaSeriesApi>()
        val books = recorder<KomgaBookApi>()
        val collections = recorder<KomgaCollectionsApi>()
        val readLists = recorder<KomgaReadListApi>()
        val inner = Proxy.newProxyInstance(KomgaApi::class.java.classLoader, arrayOf(KomgaApi::class.java)) { _, m, _ ->
            when (m.name) {
                "getSeriesApi" -> series
                "getBookApi" -> books
                "getCollectionsApi" -> collections
                "getReadListApi" -> readLists
                else -> null
            }
        } as KomgaApi
        return SwitchingKomgaApi(MutableStateFlow(inner)) { hide }
    }

    private fun capture(block: suspend () -> Unit): Captured = runBlocking {
        try {
            block(); error("the fake api was not called")
        } catch (c: Captured) {
            c
        }
    }

    private val notDeletedSeries = allOfSeries { isNotDeleted() }.toSeriesCondition()
    private val notDeletedBook = allOfBooks { isNotDeleted() }.toBookCondition()

    @Test
    fun seriesListsAskForNonDeletedOnly() {
        val sent = capture { api(hide = true).seriesApi.getSeriesList(allOfSeries { }, null, null) }
        val search = sent.args[0] as KomgaSeriesSearch
        val condition = search.condition as KomgaSearchCondition.AllOfSeries
        assertTrue(notDeletedSeries in condition.conditions, "series search must include 'not deleted': $condition")
    }

    @Test
    fun bookListsAskForNonDeletedOnly() {
        val sent = capture { api(hide = true).bookApi.getBookList(KomgaBookSearch(null, "x"), null) }
        val search = sent.args[0] as KomgaBookSearch
        assertEquals(notDeletedBook, search.condition, "book search without a condition must become 'not deleted'")
        assertEquals("x", search.fullTextSearch)
    }

    @Test
    fun browseBooksAsksForNonDeletedOnly() {
        // Browse > Books uses getDownloadedBookList; it used to skip the rule and list unavailable books
        val sent = capture { api(hide = true).bookApi.getDownloadedBookList(KomgaBookSearch(null, "x"), null) }
        val search = sent.args[0] as KomgaBookSearch
        assertEquals(notDeletedBook, search.condition)
        assertEquals("x", search.fullTextSearch)
    }

    @Test
    fun collectionsAndReadListsAskForNonDeletedOnly() {
        val c = capture { api(hide = true).collectionsApi.getSeriesForCollection(KomgaCollectionId("c"), null, null) }
        assertEquals(false, (c.args[1] as KomgaCollectionQuery).deleted)
        val r = capture { api(hide = true).readListApi.getBooksForReadList(KomgaReadListId("r"), null, null) }
        assertEquals(false, (r.args[1] as KomgaReadListQuery).deleted)
        val n = capture { api(hide = true).seriesApi.getNewSeries(null, null, null, null) }
        assertEquals(false, n.args[2])
    }

    @Test
    fun showingUnavailableLeavesRequestsAlone() {
        val sent = capture { api(hide = false).bookApi.getBookList(KomgaBookSearch(null, null), null) }
        assertNull((sent.args[0] as KomgaBookSearch).condition)
        val c = capture { api(hide = false).collectionsApi.getSeriesForCollection(KomgaCollectionId("c"), null, null) }
        assertNull(c.args[1])
    }
}

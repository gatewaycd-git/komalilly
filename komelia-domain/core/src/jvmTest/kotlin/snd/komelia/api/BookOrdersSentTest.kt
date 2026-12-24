// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import snd.komga.client.KomgaClientFactory
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort.KomgaBooksSort
import java.net.InetSocketAddress
import java.net.URLDecoder
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The orders Komga is asked for: one it doesn't know is ignored without a word (checked with a Komga, 24 Dec). */
class BookOrdersSentTest {
    private val sent = mutableListOf<String>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            val asked = exchange.requestURI.rawQuery.orEmpty().split('&').filter { it.startsWith("sort=") }
            sent += asked.map { URLDecoder.decode(it.removePrefix("sort="), Charsets.UTF_8) }
            val body = """{"content":[],"empty":true,"first":true,"last":true,"number":0,"numberOfElements":0,
                "size":20,"totalElements":0,"totalPages":0,"sort":{"empty":true,"sorted":false,"unsorted":true},
                "pageable":{"offset":0,"pageNumber":0,"pageSize":20,"paged":true,"unpaged":false,
                "sort":{"empty":true,"sorted":false,"unsorted":true}}}""".toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        start()
    }
    private val http = HttpClient(OkHttp)

    @AfterTest
    fun stop() {
        http.close()
        server.stop(0)
    }

    @Test
    fun `books by their pages`() = runBlocking {
        val clients = KomgaClientFactory.Builder().ktor(http).baseUrl { "http://127.0.0.1:${server.address.port}" }
        val api = RemoteBookApi(clients.build().bookClient(), null)
        api.getBookList(KomgaBookSearch(), KomgaPageRequest(sort = KomgaBooksSort.byPagesCountDesc()))
        api.getBookList(KomgaBookSearch(), KomgaPageRequest(sort = KomgaBooksSort.byTitleAsc()))
        assertEquals(listOf("media.pagesCount,desc", "metadata.title,asc"), sent)
    }
}

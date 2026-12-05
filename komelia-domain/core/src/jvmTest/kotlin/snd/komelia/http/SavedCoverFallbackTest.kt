// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsBytes
import kotlinx.coroutines.test.runTest
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.net.InetSocketAddress
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SavedCoverFallbackTest {
    private val cover = ByteArray(2000) { it.toByte() }
    private val cacheDir = Files.createTempDirectory("saved-cover-test").toFile()
    // the same interceptor as AndroidAppModule / DesktopAppModule
    private val okHttp = OkHttpClient.Builder().cache(Cache(cacheDir, 1024L * 1024L))
        .addNetworkInterceptor { chain ->
            val response = chain.proceed(chain.request())
            val path = chain.request().url.encodedPath
            val serverCacheControl = response.headers("Cache-Control").joinToString(", ").ifEmpty { null }
            when (val cacheControl = savedCoverCacheControl(path, serverCacheControl, response.code)) {
                null -> response
                else -> response.newBuilder().header("Cache-Control", cacheControl).build()
            }
        }
        .build()

    /** How many requests reached the fake server. */
    private var hits = 0
    private val client = HttpClient(OkHttp) {
        engine { preconfigured = okHttp }
        expectSuccess = true
        install(SavedCoverFallback)
    }

    /** What the fake Komga answers with: 200 + the cover, like Komga ("check before reusing"), or an error code. */
    private var status = 200
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            hits++
            if (exchange.requestHeaders.getFirst("If-None-Match") == "\"cover-1\"" && status == 200) {
                exchange.responseHeaders.add("Cache-Control", "max-age=0, must-revalidate, private")
                exchange.responseHeaders.add("ETag", "\"cover-1\"")
                exchange.sendResponseHeaders(304, -1)
                exchange.close()
                return@createContext
            }
            exchange.responseHeaders.add("Cache-Control", "max-age=0, must-revalidate, private")
            exchange.responseHeaders.add("ETag", "\"cover-1\"")
            val body = if (status == 200) cover else ByteArray(0)
            exchange.sendResponseHeaders(status, if (body.isEmpty()) -1 else body.size.toLong())
            if (body.isNotEmpty()) exchange.responseBody.use { it.write(body) }
            exchange.close()
        }
        start()
    }
    private val base = "http://127.0.0.1:${server.address.port}"
    private val coverUrl = "$base/api/v1/series/0QHRMSTQ92JFW/thumbnail"

    @AfterTest
    fun tearDown() {
        ServerAnswering.clear()
        server.stop(0)
        client.close()
        okHttp.cache?.delete()
        cacheDir.deleteRecursively()
    }

    @Test
    fun `a server not known to answer gets a saved cover at once, without being asked`() = runTest {
        client.get(coverUrl).bodyAsBytes()
        val asked = hits
        ServerAnswering.set(base, null)

        assertContentEquals(cover, client.get(coverUrl).bodyAsBytes())

        assertEquals(asked, hits, "the server isn't asked")
    }

    @Test
    fun `a server that stopped answering is not waited for either`() = runTest {
        client.get(coverUrl).bodyAsBytes()
        ServerAnswering.set(base, false)
        server.stop(0)

        assertContentEquals(cover, client.get(coverUrl).bodyAsBytes())
    }

    @Test
    fun `a server not known to answer is asked for a cover never saved`() = runTest {
        ServerAnswering.set(base, null)

        assertContentEquals(cover, client.get(coverUrl).bodyAsBytes())
        assertEquals(1, hits)
    }

    @Test
    fun `a server that answers is asked whether a saved cover changed`() = runTest {
        client.get(coverUrl).bodyAsBytes()
        ServerAnswering.set(base, true)

        client.get(coverUrl).bodyAsBytes()

        assertEquals(2, hits)
    }

    @Test
    fun `a saved cover is shown when the server is down`() = runTest {
        assertContentEquals(cover, client.get(coverUrl).bodyAsBytes())
        server.stop(0)
        assertContentEquals(cover, client.get(coverUrl).bodyAsBytes())
    }

    @Test
    fun `a saved cover is shown when the server answers with an error`() = runTest {
        client.get(coverUrl).bodyAsBytes()
        for (code in listOf(500, 502, 503)) {
            status = code
            assertContentEquals(cover, client.get(coverUrl).bodyAsBytes(), "on $code")
        }
    }

    @Test
    fun `a cover never saved still fails with the original error`() = runTest {
        server.stop(0)
        val e = runCatching { client.get(coverUrl) }.exceptionOrNull()
        assertTrue(e is java.io.IOException, "expected the connection error, got $e")
    }

    @Test
    fun `other requests are never answered from the cache`() = runTest {
        val listUrl = "$base/api/v1/series/0QHRMSTQ92JFW"
        client.get(listUrl)
        server.stop(0)
        assertFailsWith<java.io.IOException> { client.get(listUrl) }
    }

    @Test
    fun `an item gone from the server keeps its saved cover`() = runTest {
        // a downloaded book Komga deleted: still listed, its cover answered "not found"
        client.get(coverUrl).bodyAsBytes()
        status = 404
        assertContentEquals(cover, client.get(coverUrl).bodyAsBytes())
    }

    @Test
    fun `not found without a saved cover, and other client errors, are passed on`() = runTest {
        status = 404
        assertFailsWith<io.ktor.client.plugins.ClientRequestException> { client.get(coverUrl) }
        status = 200
        client.get(coverUrl).bodyAsBytes()
        status = 403
        assertFailsWith<io.ktor.client.plugins.ClientRequestException> { client.get(coverUrl) }
    }

    @Test
    fun `while the server answers, every cover is still checked with it`() = runTest {
        client.get(coverUrl).bodyAsBytes()
        client.get(coverUrl).bodyAsBytes()
        assertContentEquals(cover, client.get(coverUrl).bodyAsBytes())
        kotlin.test.assertEquals(3, hits)
    }

    @Test
    fun `covers are saved with max-age=0 and without must-revalidate, other answers untouched`() {
        val komga = "max-age=0, must-revalidate, private"
        kotlin.test.assertEquals("max-age=0, private", savedCoverCacheControl("/api/v1/series/A/thumbnail", komga))
        kotlin.test.assertEquals(null, savedCoverCacheControl("/api/v1/series/A", komga))
        kotlin.test.assertEquals(null, savedCoverCacheControl("/api/v1/series/A/thumbnail", "max-age=0, private"))
        kotlin.test.assertEquals(null, savedCoverCacheControl("/api/v1/series/A/thumbnail", null))
        // collection and read-list covers: Komga's two headers, the second "max-age=3600"
        kotlin.test.assertEquals(
            "max-age=0, private",
            savedCoverCacheControl("/api/v1/collections/C/thumbnail", "$komga, max-age=3600, private"),
        )
        kotlin.test.assertEquals(
            "max-age=0, private",
            savedCoverCacheControl("/api/v1/readlists/R/thumbnail", "max-age=3600, private"),
        )
    }

    @Test
    fun `cover addresses are recognised`() {
        fun isCover(path: String) = isCoverRequest(
            io.ktor.client.request.HttpRequestBuilder().apply { url("$base$path") }
        )
        for (p in listOf(
            "/api/v1/series/A/thumbnail", "/api/v1/books/B/thumbnail", "/api/v1/collections/C/thumbnail",
            "/api/v1/readlists/R/thumbnail", "/api/v1/books/B/pages/3/thumbnail", "/api/v1/series/A/thumbnails/T",
        )) assertTrue(isCover(p), p)
        for (p in listOf("/api/v1/series/A", "/api/v1/series/A/thumbnails", "/api/v1/books/B/pages/3"))
            assertTrue(!isCover(p), p)
    }
}

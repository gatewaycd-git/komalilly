// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import snd.komelia.heartbeat.ServerHeartbeat
import snd.komelia.offline.isSignInPageInFront
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** A sign-in service's session that ran out is renewed without its page, with real servers on this computer. */
class FrontRenewalTest {
    private class Asked(val method: String, val path: String, val cookies: String, val key: String?, val body: String)

    private val atKomga = CopyOnWriteArrayList<Asked>()
    private val atPortal = CopyOnWriteArrayList<Asked>()

    /** The session the service takes now, and what it does with someone it knows. */
    @Volatile private var goodSession = "2"
    @Volatile private var portalStatus = 302
    @Volatile private var portalKnows = "yes"

    @Volatile private var isOn = true
    @Volatile private var whilePortalIsAsked: () -> Unit = {}

    private val threads = Executors.newCachedThreadPool()
    private val portal = serve { exchange ->
        val asked = exchange.asked().also { atPortal += it }
        whilePortalIsAsked()
        when {
            portalStatus != 302 -> exchange.answer(portalStatus, "trouble")
            "portal=$portalKnows" in asked.cookies ->
                exchange.sendTo("$home/callback", "portal=$portalKnows; Path=/; HttpOnly", "seen=1; Path=/")

            else -> exchange.answer(200, "<html>Who are you?</html>", "text/html")
        }
    }
    private val komga: HttpServer = serve { exchange ->
        val asked = exchange.asked()
        when {
            asked.path == "/callback" -> exchange.sendTo("/", "gate=$goodSession; Path=/")
            "gate=$goodSession" !in asked.cookies -> exchange.sendTo("$sso/login?rd=here")
            asked.path == "/" -> exchange.answer(200, "<html>Komga</html>", "text/html")
            else -> exchange.answer(200, """{"path":"${asked.path}"}""").also { atKomga += asked }
        }
    }

    // two names of this computer: a cookie of one host isn't sent to the other
    private val home get() = "http://localhost:${komga.address.port}"
    private val sso get() = "http://127.0.0.1:${portal.address.port}"

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val sessions = ServerSessions(SecretsInMemory())
    private val http = HttpClient(OkHttp) { expectSuccess = true }
    private val client = http.withSignIns(sessions, FrontRenewal(http, sessions, scope) { isOn }).config {
        install(HttpCookies) { storage = sessions.cookiesOf(home) }
    }

    @AfterTest
    fun stop() {
        scope.cancel()
        listOf(komga, portal).forEach { it.stop(0) }
        threads.shutdownNow()
    }

    private suspend fun signedInBefore() = sessions.load(home).setFront(
        FrontAccess(cookies = mapOf("gate" to "1"), portalCookies = mapOf(sso to mapOf("portal" to "yes")))
    )

    @Test
    fun `a request turned away is sent again with a new session`() = runBlocking {
        signedInBefore()
        assertEquals("""{"path":"/api/v1/books"}""", client.get("$home/api/v1/books").bodyAsText())

        val front = sessions.session(home).front
        assertEquals(mapOf("gate" to "2"), front?.cookies)
        assertEquals(mapOf(sso to mapOf("portal" to "yes", "seen" to "1")), front?.portalCookies)
        client.get("$home/api/v1/books")
        assertEquals(1, atPortal.size, "the new session is used from then on")
    }

    @Test
    fun `something written gets to the server once, with what it said`() = runBlocking {
        signedInBefore()
        client.post("$home/api/v1/books/1/read-progress") { setBody("page 7") }
        assertEquals(listOf("page 7"), atKomga.filter { it.method == "POST" }.map { it.body })
    }

    @Test
    fun `requests turned away together wait for one renewal`() = runBlocking {
        signedInBefore()
        val answers = List(12) {
            async(Dispatchers.IO) { client.get("$home/api/v1/books/$it").bodyAsText() }
        }.awaitAll()
        assertEquals(List(12) { """{"path":"/api/v1/books/$it"}""" }, answers)
        assertEquals(1, atPortal.size)
    }

    @Test
    fun `the service hears nothing of Komga's sign-in, and Komga nothing of the service's own`() = runBlocking {
        signedInBefore()
        sessions.session(home).setApiKey("the-key")
        client.get("$home/api/v1/books") { header("X-API-Key", "the-key") }
        assertEquals(listOf<String?>(null), atPortal.map { it.key })
        assertEquals(listOf("portal=yes"), atPortal.map { it.cookies })
        assertEquals(setOf<String?>("the-key"), atKomga.filter { it.path == "/api/v1/books" }.map { it.key }.toSet())
        assertFalse(atKomga.any { "portal=" in it.cookies })
    }

    @Test
    fun `when the service wants its page used, that is said, and it isn't asked at every request`() = runBlocking {
        signedInBefore()
        portalKnows = "someone else"
        repeat(3) {
            val e = assertFailsWith<Exception> { client.get("$home/api/v1/books").bodyAsJson() }
            assertTrue(isSignInPageInFront(e), "$e")
        }
        // each request is sent on to the page by itself as before; the renewal asked once
        assertEquals(1, atPortal.count { "portal=yes" in it.cookies })
        assertEquals(mapOf("gate" to "1"), sessions.session(home).front?.cookies, "left as it was")
    }

    @Test
    fun `signed in on the page again, it is renewed again, also when the service's own cookies are the same`() =
        runBlocking {
            signedInBefore()
            portalKnows = "someone else"
            assertFailsWith<Exception> { client.get("$home/api/v1/books").bodyAsJson() }
            portalKnows = "yes"
            sessions.session(home).setFront(
                FrontAccess(cookies = mapOf("gate" to "2"), portalCookies = mapOf(sso to mapOf("portal" to "yes")))
            )
            goodSession = "3"
            assertEquals("""{"path":"/api/v1/books"}""", client.get("$home/api/v1/books").bodyAsText())
        }

    @Test
    fun `signed out while it is renewed stays signed out`() = runBlocking {
        signedInBefore()
        whilePortalIsAsked = { runBlocking { sessions.session(home).setFront(null) } }
        runCatching { client.get("$home/api/v1/books") }
        assertEquals(1, atPortal.count { "portal=yes" in it.cookies }, "it was asked")
        assertNull(sessions.session(home).front)
    }

    @Test
    fun `switched off it isn't renewed, and switched on again it is`() = runBlocking {
        signedInBefore()
        isOn = false
        val e = assertFailsWith<Exception> { client.get("$home/api/v1/books").bodyAsJson() }
        assertTrue(isSignInPageInFront(e), "$e")
        assertEquals(0, atPortal.count { "portal=yes" in it.cookies })
        isOn = true
        assertEquals("""{"path":"/api/v1/books"}""", client.get("$home/api/v1/books").bodyAsText())
    }

    @Test
    fun `trouble at the service is tried again later`() = runBlocking {
        signedInBefore()
        portalStatus = 503
        assertFailsWith<Exception> { client.get("$home/api/v1/books") }
        portalStatus = 302
        assertEquals("""{"path":"/api/v1/books"}""", client.get("$home/api/v1/books").bodyAsText())
    }

    @Test
    fun `without the service's own cookies nothing is tried`() = runBlocking {
        sessions.load(home).setFront(FrontAccess(cookies = mapOf("gate" to "1")))
        assertFailsWith<Exception> { client.get("$home/api/v1/books").bodyAsJson() }
        assertEquals("1", sessions.session(home).front?.cookies?.get("gate"))
    }

    @Test
    fun `the server check asks to sign in again only when the renewal can't help`() = runBlocking {
        signedInBefore()
        val heartbeat = ServerHeartbeat(
            ping = { client.get("$home/api/v2/users/me").bodyAsJson() },
            isLoggedIn = MutableStateFlow(true),
            isOffline = MutableStateFlow(false),
            unreachableTimeoutSeconds = MutableStateFlow(5),
            scope = scope,
            canSignInOnPage = { sessions.canBeSignInService(home) },
        )
        assertTrue(heartbeat.checkNow())
        assertFalse(heartbeat.state.value.signInNeeded, "renewed by itself")

        goodSession = "3"
        portalKnows = "nobody"
        heartbeat.start()
        withTimeout(20.seconds) { heartbeat.state.first { it.signInNeeded } }
        assertFalse(heartbeat.state.value.serverDown)
    }

    @Test
    fun `a page is only taken for a sign-in service's where one can be`() = runBlocking {
        assertFalse(sessions.canBeSignInService("http://nas.example"), "a Wi-Fi's own page comes there too")
        assertTrue(sessions.canBeSignInService("https://nas.example"))
        signedInBefore()
        assertTrue(sessions.canBeSignInService(home))
    }

    @Test
    fun `cookies go only where they belong`() {
        val jar = CookieJar(mapOf("https://sso.example" to mapOf("kept" to "1")))
        val from = io.ktor.http.Url("https://sso.example/login")
        jar.take(
            from,
            listOf(
                "own=a=b==; Path=/", "shared=2; Domain=.example; Secure", "foreign=3; Domain=other.test",
                "gone=; Max-Age=0", "old=5; Expires=Wed, 21 Oct 2015 07:28:00 GMT", "nothing",
            ),
        )
        assertEquals(mapOf("kept" to "1", "own" to "a=b==", "shared" to "2"), jar.cookiesFor(from))
        assertEquals(mapOf("shared" to "2"), jar.cookiesFor(io.ktor.http.Url("https://books.example/")))
        assertEquals(emptyMap(), jar.cookiesFor(io.ktor.http.Url("http://books.example/")), "secure only")
        assertEquals(emptyMap(), jar.cookiesFor(io.ktor.http.Url("https://notexample/")))
        jar.take(from, listOf("own=; Expires=Thu, 01-Jan-1970 00:00:00 GMT", "kept=2"))
        assertEquals(mapOf("kept" to "2", "shared" to "2"), jar.cookiesFor(from))
        assertNull(jar.cookiesFor(from)["own"])
    }

    /** As the app reads it: a page isn't JSON. */
    private suspend fun io.ktor.client.statement.HttpResponse.bodyAsJson(): Map<String, String> {
        val type = headers["Content-Type"].orEmpty()
        if ("json" in type) return emptyMap()
        throw io.ktor.client.call.NoTransformationFoundException(this, String::class, Map::class)
    }

    private fun serve(answer: (HttpExchange) -> Unit): HttpServer =
        HttpServer.create(InetSocketAddress("0.0.0.0", 0), 0).apply {
            executor = threads
            createContext("/") { it.use(answer) }
            start()
        }

    private fun HttpExchange.asked() = Asked(
        requestMethod, requestURI.path, requestHeaders.getFirst("Cookie").orEmpty(),
        requestHeaders.getFirst("X-API-Key"), requestBody.readBytes().decodeToString(),
    )

    private fun HttpExchange.sendTo(address: String, vararg cookies: String) {
        cookies.forEach { responseHeaders.add("Set-Cookie", it) }
        responseHeaders.add("Location", address)
        sendResponseHeaders(302, -1)
    }

    private fun HttpExchange.answer(status: Int, body: String, type: String = "application/json") {
        responseHeaders.add("Content-Type", type)
        body.encodeToByteArray().let { sendResponseHeaders(status, it.size.toLong()); responseBody.write(it) }
    }
}

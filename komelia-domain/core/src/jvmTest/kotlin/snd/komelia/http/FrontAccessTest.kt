// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.get
import io.ktor.client.request.header
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import snd.komelia.settings.SecretsRepository
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse

/** Over real HTTP: what is a server's own never goes along to the sign-in service it sends the app to. */
class FrontAccessTest {
    private class Asked(val path: String, val headers: Map<String, List<String>>) {
        operator fun get(name: String) = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
    }

    private val atServer = CopyOnWriteArrayList<Asked>()
    private val atPortal = CopyOnWriteArrayList<Asked>()
    private val portal = serve(atPortal) { null }
    private val server = serve(atServer) { path -> if (path == "/api/away") "${urlOf(portal)}/login" else null }
    private val home = urlOf(server)
    private val secrets = MemorySecrets()
    private val sessions = ServerSessions(secrets)
    private val client = HttpClient(OkHttp) {
        install(ServerSignIns) { sessions = this@FrontAccessTest.sessions }
        install(HttpCookies) { storage = sessions.cookiesOf(home) }
    }

    private fun urlOf(server: HttpServer) = "http://127.0.0.1:${server.address.port}"

    private fun serve(asked: MutableList<Asked>, redirect: (String) -> String?): HttpServer =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                asked += Asked(exchange.requestURI.path, exchange.requestHeaders.toMap())
                val target = redirect(exchange.requestURI.path)
                target?.let { exchange.responseHeaders.add("Location", it) }
                // as Authelia and Authentik do: whoever isn't signed in gets a new, empty session
                exchange.responseHeaders.add("Set-Cookie", "gate=empty; Path=/")
                exchange.sendResponseHeaders(if (target != null) 302 else 204, -1)
                exchange.close()
            }
            start()
        }

    @AfterTest
    fun stop() {
        client.close()
        server.stop(0)
        portal.stop(0)
    }

    private val access = FrontAccess(
        cookies = mapOf("gate" to "a+b/c=="),
        portalCookies = mapOf("https://portal.example" to mapOf("portal" to "secret-portal")),
        headers = mapOf("CF-Access-Client-Id" to "id", "CF-Access-Client-Secret" to "secret"),
    )

    @Test
    fun theApiKeyStaysWithItsServer() = runBlocking {
        sessions.session(home).setApiKey("komga-key")
        client.get("$home/api/away") { header("X-API-Key", "komga-key") }

        assertEquals(listOf("komga-key"), atServer.single()["X-API-Key"])
        assertEquals(null, atPortal.single()["X-API-Key"])
    }

    @Test
    fun whatOpensTheServerIsSentToItAlone() = runBlocking {
        sessions.session(home).setFront(access)
        client.get("$home/api/away")

        assertEquals(listOf("id"), atServer.single()["CF-Access-Client-Id"])
        assertEquals(listOf("secret"), atServer.single()["CF-Access-Client-Secret"])
        assertEquals(listOf("gate=a+b/c=="), atServer.single()["Cookie"], "as the browser had it, not encoded again")
        assertEquals(null, atPortal.single()["CF-Access-Client-Id"])
        assertEquals(null, atPortal.single()["CF-Access-Client-Secret"])
        assertEquals(null, atPortal.single()["Cookie"])
    }

    @Test
    fun aServerWithAnApiKeyGetsTheServicesCookieToo() = runBlocking {
        sessions.session(home).setApiKey("komga-key")
        sessions.session(home).setFront(access)
        client.get("$home/api/v1/libraries")
        // the empty session a refused request brings never takes the good one's place
        client.get("$home/api/v1/libraries")

        assertEquals(List(2) { listOf("gate=a+b/c==") }, atServer.map { it["Cookie"] })
    }

    @Test
    fun anEmptySessionFromBeforeIsntSentBesideTheGoodOne() = runBlocking {
        client.get("$home/api/v1/libraries")
        sessions.session(home).setFront(access)
        client.get("$home/api/v1/libraries")

        assertEquals(listOf("gate=a+b/c=="), atServer.last()["Cookie"])
    }

    @Test
    fun itIsKeptOnlyWhenAgreedToAndGoneAfterSigningOut() = runBlocking {
        sessions.session(home).setFront(access)
        assertEquals(emptyMap(), secrets.others, "nobody agreed")

        val store = ApiKeyStore(MutableStateFlow(home), sessions)
        sessions.session(home).keep(true)
        store.keepFront(home)
        assertEquals(access, ServerSessions(secrets).load(home).front, "kept with the sign-in")

        sessions.session(home).keep(false)
        store.keepFront(home)
        assertEquals(emptyMap(), secrets.others)
        assertEquals(access, sessions.session(home).front, "still good until the app is closed")

        sessions.session(home).keep(true)
        sessions.session(home).setFront(access)
        sessions.forget(home)
        assertEquals(emptyMap(), secrets.others)
        assertEquals(null, sessions.session(home).front)
    }

    /** A mistyped token must not cost the one that works, nor be tried at the next start. */
    @Test
    fun typedHeadersThatDidntWorkLeaveEverythingAsItWas() = runBlocking {
        val store = ApiKeyStore(MutableStateFlow(home), sessions)
        sessions.session(home).keep(true)
        sessions.session(home).setFront(access)
        val keptBefore = secrets.others.toMap()

        val before = store.tryFrontHeaders(home, mapOf("X-Token" to "mistyped"))
        sessions.session(home).setApiKey("komga-key")
        assertEquals(mapOf("X-Token" to "mistyped"), store.frontHeaders(home))
        assertEquals(access.cookies, sessions.session(home).front?.cookies, "the page's session goes on beside them")

        store.putFrontBack(home, before)
        assertEquals(access, sessions.session(home).front)
        assertEquals(keptBefore, secrets.others.toMap())
    }

    /** What the page left is only used when Komga itself answers with it, also when that is "nobody is signed in". */
    @Test
    fun thePagesCookiesAreUsedOnceTheyLeadToKomga() = runBlocking {
        var answer = 200
        val komga = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                val past = "gate=good" in exchange.requestHeaders.getFirst("Cookie").orEmpty()
                val (status, type) = if (past) answer to "application/json" else 401 to "text/html"
                exchange.responseHeaders.add("Content-Type", type)
                exchange.sendResponseHeaders(status, -1)
                exchange.close()
            }
            start()
        }
        try {
            val address = urlOf(komga)
            val asking = HttpClient(OkHttp) {
                expectSuccess = true
                install(HttpCookies) { storage = sessions.cookiesOf(address) }
            }
            val store = ApiKeyStore(MutableStateFlow(address), sessions) { asking.get("$it/api/v2/users/me") }
            val portals = mapOf("https://portal.example" to mapOf("portal" to "p"))

            assertFalse(store.passFront(address, mapOf("gate" to "empty"), portals))
            assertEquals(null, sessions.session(address).front, "one of the service's own pages under that address")

            answer = 503
            assertFalse(store.passFront(address, mapOf("gate" to "good"), portals))
            answer = 401
            assertTrue(store.passFront(address, mapOf("gate" to "good"), portals), "Komga's own refusal")
            answer = 200
            assertTrue(store.passFront(address, mapOf("gate" to "good"), portals))
            assertEquals(portals, store.portalCookies(address))

            assertFalse(store.passFront(address, emptyMap(), emptyMap()))
            assertEquals(mapOf("gate" to "good"), sessions.session(address).front?.cookies, "the one that works stays")
        } finally {
            komga.stop(0)
        }
    }

    @Test
    fun oneThatCantBeReadIsNone() = runBlocking {
        secrets.others["front:$home"] = "{not json"
        assertEquals(null, sessions.load(home).front)
    }

    @Test
    fun itsTextGivesNothingAway() {
        val text = "$access"
        listOf("a+b", "secret").forEach { assertEquals(false, it in text, text) }
    }

    private class MemorySecrets : SecretsRepository {
        val others = mutableMapOf<String, String>()
        private val signIns = mutableMapOf<String, String>()
        override suspend fun getCookie(url: String) = signIns["cookie:$url"]
        override suspend fun setCookie(url: String, cookie: String) { signIns["cookie:$url"] = cookie }
        override suspend fun deleteCookie(url: String) { signIns.remove("cookie:$url") }
        override suspend fun getApiKey(url: String) = signIns["key:$url"]
        override suspend fun setApiKey(url: String, apiKey: String) { signIns["key:$url"] = apiKey }
        override suspend fun deleteApiKey(url: String) { signIns.remove("key:$url") }
        override suspend fun getSecret(name: String) = others[name]
        override suspend fun setSecret(name: String, value: String) { others[name] = value }
        override suspend fun deleteSecret(name: String) { others.remove(name) }
    }
}

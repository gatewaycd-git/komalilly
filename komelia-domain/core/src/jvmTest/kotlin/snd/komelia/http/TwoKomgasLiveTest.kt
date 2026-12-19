// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import snd.komelia.settings.SecretsRepository
import snd.komga.client.KomgaClientFactory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * fork (19 Dec, the user: integration tests against a real Komga): two real Komgas on one machine, on two ports, as on
 * a NAS. Cookies ignore the port (both Komgas name theirs alike), so one sign-in could take the other's place; the app
 * keeps each server's by its whole address ([belongsTo]). Each is signed in by password with "keep me signed in", and
 * each must stay its own: in use, after a restart, and when the other is signed out. Runs only with both given:
 * KOMGA_LIVE_HOST, _USER, _PASSWORD and KOMGA_LIVE2_HOST, _USER, _PASSWORD, on one host and different accounts.
 */
class TwoKomgasLiveTest {
    private class Server(val host: String, val user: String, val password: String)

    private fun server(prefix: String): Server? {
        val host = System.getenv("${prefix}_HOST")?.trimEnd('/') ?: return null
        val user = System.getenv("${prefix}_USER") ?: return null
        return Server(host, user, System.getenv("${prefix}_PASSWORD") ?: return null)
    }

    private val one = server("KOMGA_LIVE")
    private val two = server("KOMGA_LIVE2")
    private val given = (one != null && two != null)
        .also { if (!it) println("TwoKomgasLiveTest: two test servers not given (KOMGA_LIVE2_HOST), nothing asked") }

    /** One HTTP client for both, as in the app. */
    private val http = HttpClient(OkHttp) { expectSuccess = true }
    private val secrets = MemorySecrets()

    @AfterTest
    fun close() = http.close()

    /** The app's client for [server], as it makes them for the servers not shown (AppModule's clientsOf). */
    private fun clientOf(sessions: ServerSessions, server: Server) = KomgaClientFactory.Builder()
        .ktor(http)
        .baseUrl { server.host }
        .cookieStorage(sessions.cookiesOf(server.host))
        .apiKey { sessions.session(server.host).apiKey }
        .build()
        .userClient()

    /** The client of the server shown, whose cookies go by the address asked (AppModule's cookiesByAddress). */
    private fun shownClientOf(sessions: ServerSessions, shown: Server) = KomgaClientFactory.Builder()
        .ktor(http)
        .baseUrl { shown.host }
        .cookieStorage(sessions.cookiesByAddress { shown.host })
        .build()
        .userClient()

    private suspend fun signIn(sessions: ServerSessions, server: Server) {
        sessions.session(server.host).keep(true)
        clientOf(sessions, server).getMe(server.user, server.password, true)
    }

    @Test
    fun twoKomgasOnOneHostKeepTheirOwnSignIns() = runBlocking {
        if (!given) return@runBlocking
        val one = one!!
        val two = two!!
        val sessions = ServerSessions(secrets)
        signIn(sessions, one)
        signIn(sessions, two)

        repeat(3) {
            assertEquals(one.user, clientOf(sessions, one).getMe().email, "the first server's sign-in")
            assertEquals(two.user, clientOf(sessions, two).getMe().email, "the second server's sign-in")
            assertEquals(one.user, shownClientOf(sessions, one).getMe().email, "the first, shown")
        }
    }

    @Test
    fun bothAreStillSignedInAfterARestart() = runBlocking {
        if (!given) return@runBlocking
        signIn(ServerSessions(secrets), one!!)
        signIn(ServerSessions(secrets).also { it.load(one.host) }, two!!)

        // the app started again: only what was kept
        val restarted = ServerSessions(secrets).apply {
            load(one.host)
            load(two.host)
        }
        assertEquals(two.user, clientOf(restarted, two).getMe().email)
        assertEquals(one.user, clientOf(restarted, one).getMe().email)
    }

    @Test
    fun signingOutOfOneLeavesTheOther() = runBlocking {
        if (!given) return@runBlocking
        val sessions = ServerSessions(secrets)
        signIn(sessions, one!!)
        signIn(sessions, two!!)

        sessions.forget(one.host)

        val refused = assertFailsWith<ClientRequestException> { clientOf(sessions, one).getMe() }
        assertEquals(HttpStatusCode.Unauthorized, refused.response.status)
        assertEquals(two.user, clientOf(sessions, two).getMe().email, "the other server is still signed in")
    }

    private class MemorySecrets : SecretsRepository {
        private val cookies = mutableMapOf<String, String>()
        private val keys = mutableMapOf<String, String>()
        override suspend fun getCookie(url: String) = cookies[url]
        override suspend fun setCookie(url: String, cookie: String) { cookies[url] = cookie }
        override suspend fun deleteCookie(url: String) { cookies.remove(url) }
        override suspend fun getApiKey(url: String) = keys[url]
        override suspend fun setApiKey(url: String, apiKey: String) { keys[url] = apiKey }
        override suspend fun deleteApiKey(url: String) { keys.remove(url) }
        override suspend fun getSecret(name: String): String? = null
        override suspend fun setSecret(name: String, value: String) = Unit
        override suspend fun deleteSecret(name: String) = Unit
    }
}

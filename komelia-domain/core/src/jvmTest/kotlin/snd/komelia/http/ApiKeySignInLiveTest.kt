// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.request.basicAuth
import io.ktor.client.request.delete
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import snd.komelia.settings.SecretsRepository
import snd.komga.client.KomgaClientFactory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * Signing in with an API key, against a real Komga (19 Dec): the app's own Komga client and sign-in keeping, as the app
 * puts them together. Run only with a throwaway test server given, never one somebody reads with:
 * KOMGA_LIVE_HOST (such as http://127.0.0.1:25601), KOMGA_LIVE_USER and KOMGA_LIVE_PASSWORD. The keys it makes are
 * deleted again, also when a check fails.
 */
class ApiKeySignInLiveTest {
    private val host = System.getenv("KOMGA_LIVE_HOST")?.trimEnd('/')
    private val user = System.getenv("KOMGA_LIVE_USER")
    private val password = System.getenv("KOMGA_LIVE_PASSWORD")
    private val http = HttpClient(OkHttp) { expectSuccess = true }
    private val made = mutableListOf<String>()

    private fun given() = (host != null && user != null && password != null)
        .also { if (!it) println("ApiKeySignInLiveTest: no test server given (KOMGA_LIVE_HOST), nothing asked") }

    /** A new key, by the user's password, as made in Komga's web page. */
    private suspend fun makeKey(): String {
        val answer = http.post("$host/api/v2/users/me/api-keys") {
            basicAuth(checkNotNull(user), checkNotNull(password))
            contentType(ContentType.Application.Json)
            setBody("""{"comment":"Komalilly test ${System.currentTimeMillis()}"}""")
        }
        val made = Json.parseToJsonElement(answer.bodyAsText()).jsonObject
        this.made += made.getValue("id").jsonPrimitive.content
        return made.getValue("key").jsonPrimitive.content
    }

    private suspend fun deleteKey(id: String) {
        http.delete("$host/api/v2/users/me/api-keys/$id") { basicAuth(checkNotNull(user), checkNotNull(password)) }
    }

    /** The app's client for [host], with the sign-in [sessions] keeps for it. */
    private fun client(sessions: ServerSessions) = KomgaClientFactory.Builder()
        .ktor(HttpClient(OkHttp))
        .baseUrl { checkNotNull(host) }
        .cookieStorage(sessions.cookiesOf(checkNotNull(host)))
        .apiKey { sessions.session(checkNotNull(host)).apiKey }
        .build()
        .userClient()

    @AfterTest
    fun deleteWhatWasMade() = runBlocking {
        made.forEach { runCatching { deleteKey(it) } }
        http.close()
    }

    @Test
    fun aKeyAloneSignsInAsItsUserAndIsKeptForTheNextStart() = runBlocking {
        if (!given()) return@runBlocking
        val secrets = MemorySecrets()
        val sessions = ServerSessions(secrets)
        sessions.session(host!!).keep(true)
        sessions.session(host).setApiKey(makeKey())

        assertEquals(user, client(sessions).getMe().email, "no username or password sent: the key says who")

        // the next start: only what was kept
        val restarted = ServerSessions(secrets)
        restarted.load(host)
        assertEquals(user, client(restarted).getMe().email)
    }

    @Test
    fun aDeletedOrWrongKeyIsRefused() = runBlocking {
        if (!given()) return@runBlocking
        val sessions = ServerSessions(MemorySecrets())
        sessions.session(host!!).setApiKey(makeKey())
        deleteKey(made.removeLast())

        val deleted = assertFailsWith<ClientRequestException> { client(sessions).getMe() }
        assertEquals(HttpStatusCode.Unauthorized, deleted.response.status)

        sessions.session(host).setApiKey("not-a-key-komga-made")
        val wrong = assertFailsWith<ClientRequestException> { client(sessions).getMe() }
        assertEquals(HttpStatusCode.Unauthorized, wrong.response.status)
    }

    @Test
    fun aKeyDeletedInKomgaSignsTheAppOutAtOnce() = runBlocking {
        if (!given()) return@runBlocking
        val sessions = ServerSessions(MemorySecrets())
        sessions.session(host!!).setApiKey(makeKey())
        assertEquals(user, client(sessions).getMe().email)

        deleteKey(made.removeLast())

        // Komga gives a key's sign-in a session cookie too, and goes on answering to it: it isn't kept or sent
        val after = assertFailsWith<ClientRequestException> { client(sessions).getMe() }
        assertEquals(HttpStatusCode.Unauthorized, after.response.status)
    }

    @Test
    fun aClearedKeyIsNotSentAnyMore() = runBlocking {
        if (!given()) return@runBlocking
        val sessions = ServerSessions(MemorySecrets())
        sessions.session(host!!).setApiKey(makeKey())
        assertEquals(user, client(sessions).getMe().email)

        sessions.session(host).clearApiKey()

        assertNull(sessions.session(host).apiKey)
        val after = assertFailsWith<ClientRequestException> { client(sessions).getMe() }
        assertEquals(HttpStatusCode.Unauthorized, after.response.status, "no key and no cookie: not signed in")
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

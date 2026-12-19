// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.ktor.http.Cookie
import io.ktor.http.Url
import kotlinx.coroutines.runBlocking
import snd.komelia.settings.SecretsRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Each server's sign-in stays with that server (several servers, step 2). */
class ServerSessionsTest {
    private val home = "http://nas.example:25600"
    private val other = "http://nas.example:25601"
    private val secrets = FakeSecrets()
    private val sessions = ServerSessions(secrets)

    private fun rememberMe(value: String, path: String = "/", domain: String = "nas.example") =
        Cookie("komga-remember-me", value, path = path, domain = domain)

    private suspend fun signIn(url: String, value: String, keep: Boolean = true) {
        sessions.session(url).keep(keep)
        sessions.cookiesOf(url).addCookie(Url("$url/api/v2/users/me"), rememberMe(value))
    }

    @Test
    fun serversOnOneMachineNeverGetEachOthersCookies() = runBlocking {
        signIn(home, "home-cookie")
        signIn(other, "other-cookie")

        val shown = sessions.cookiesByAddress { home }
        assertEquals(listOf("home-cookie"), shown.get(Url("$home/api/v1/libraries")).map { it.value })
        // a request still on its way to the other server while the shown one changed
        assertEquals(listOf("other-cookie"), shown.get(Url("$other/api/v1/libraries")).map { it.value })
        assertEquals("other-cookie", secrets.cookies.getValue(other).substringAfter('=').substringBefore(';'))
        assertEquals("home-cookie", secrets.cookies.getValue(home).substringAfter('=').substringBefore(';'))
    }

    @Test
    fun aServersOwnClientSendsNothingElsewhere() = runBlocking {
        signIn(home, "home-cookie")

        // e.g. followed there by a redirect
        assertEquals(emptyList(), sessions.cookiesOf(home).get(Url("$other/api/v1/libraries")))
        assertEquals(emptyList(), sessions.cookiesOf(home).get(Url("http://elsewhere.example/")))
    }

    @Test
    fun serversUnderDifferentPathsOfOneAddressAreKeptApart() = runBlocking {
        val comics = "https://books.example/comics"
        val manga = "https://books.example/manga"
        sessions.cookiesOf(comics).addCookie(Url("$comics/api"), rememberMe("comics", "/comics", "books.example"))
        sessions.cookiesOf(manga).addCookie(Url("$manga/api"), rememberMe("manga", "/manga", "books.example"))

        val shown = sessions.cookiesByAddress { comics }
        assertEquals(listOf("manga"), shown.get(Url("$manga/api")).map { it.value })
        // "/comics2" is not under "/comics"
        assertEquals(emptyList(), shown.get(Url("https://books.example/comics2/api")))
    }

    /** A first try with https fails, the same address with http works: the sign-in belongs to http. */
    @Test
    fun aFailedTryWithHttpsDoesNotTakeTheSignInOfHttp() = runBlocking {
        val secure = "https://nas.example:25600"
        sessions.load(secure)

        sessions.session(home).keep(true)
        sessions.cookiesByAddress { home }.addCookie(Url("$home/api/v2/users/me"), rememberMe("home-cookie"))

        assertEquals(setOf(home), secrets.cookies.keys)
        assertEquals(listOf("home-cookie"), sessions.cookiesOf(home).get(Url("$home/api")).map { it.value })
        val restarted = ServerSessions(secrets).cookiesOf(home)
        assertEquals(listOf("home-cookie"), restarted.get(Url("$home/api")).map { it.value })
        // nor is the cookie of an https address ever sent without encryption
        signIn(secure, "secure-cookie")
        assertEquals(emptyList(), sessions.cookiesOf(secure).get(Url("$home/api")))
    }

    @Test
    fun theKeptSignInIsLoadedAfterARestart() = runBlocking {
        signIn(home, "home-cookie")
        sessions.session(other).keep(true)
        sessions.session(other).setApiKey("other-key")

        val restarted = ServerSessions(secrets)

        assertEquals(listOf("home-cookie"), restarted.cookiesOf(home).get(Url("$home/api")).map { it.value })
        assertEquals("other-key", restarted.load(other).apiKey)
        assertNull(restarted.load(home).apiKey)
    }

    @Test
    fun aSignInNobodyAgreedToKeepLastsUntilTheAppIsClosed() = runBlocking {
        signIn(home, "kept before")
        // one that fails takes nothing away: no cookie comes back
        sessions.session(home).keep(false)
        assertEquals(setOf(home), secrets.cookies.keys)

        signIn(home, "now", keep = false)
        sessions.session(other).setApiKey("other-key")

        assertEquals("now", sessions.cookiesOf(home).get(Url("$home/api")).last().value)
        assertEquals("other-key", sessions.session(other).apiKey)
        assertEquals(emptyMap<String, String>(), secrets.cookies + secrets.keys)
        // and the next one can be agreed to again
        signIn(home, "new")
        assertEquals(setOf(home), secrets.cookies.keys)
    }

    @Test
    fun loggingOutIsFinalEvenForAnswersStillOnTheirWay() = runBlocking {
        signIn(home, "home-cookie")
        signIn(other, "other-cookie")
        val answering = sessions.session(home)

        sessions.forget(home)
        answering.addCookie(Url("$home/api"), rememberMe("late"))

        assertNull(secrets.cookies[home])
        assertEquals(emptyList(), sessions.cookiesOf(home).get(Url("$home/api")))
        assertEquals(listOf("other-cookie"), sessions.cookiesOf(other).get(Url("$other/api")).map { it.value })
        // signing in again works
        signIn(home, "new")
        assertEquals(listOf("new"), sessions.cookiesOf(home).get(Url("$home/api")).map { it.value })
    }

    @Test
    fun aClearedKeyIsGoneHereAndWhereItWasKept() = runBlocking {
        sessions.session(home).keep(true)
        sessions.session(home).setApiKey("home-key")
        sessions.session(other).keep(true)
        sessions.session(other).setApiKey("other-key")

        sessions.session(home).clearApiKey()

        assertNull(sessions.session(home).apiKey)
        assertNull(ServerSessions(secrets).load(home).apiKey, "not back after a restart")
        assertEquals("other-key", sessions.session(other).apiKey, "the other server keeps its own")
        // clearing where there is none is no error
        sessions.session(home).clearApiKey()
    }

    @Test
    fun aKeptCookieThatCantBeReadIsNoSignIn() = runBlocking {
        secrets.cookies[home] = ";;;"

        assertEquals(emptyList(), sessions.cookiesOf(home).get(Url("$home/api")))
    }

    private class FakeSecrets : SecretsRepository {
        val cookies = mutableMapOf<String, String>()
        val keys = mutableMapOf<String, String>()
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

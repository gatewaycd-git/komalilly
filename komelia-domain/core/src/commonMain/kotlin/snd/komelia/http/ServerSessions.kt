// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.ktor.client.plugins.cookies.AcceptAllCookiesStorage
import io.ktor.client.plugins.cookies.CookiesStorage
import io.ktor.http.Cookie
import io.ktor.http.CookieEncoding
import io.ktor.http.HeadersBuilder
import io.ktor.http.Url
import io.ktor.http.encodedPath
import io.ktor.http.parseServerSetCookieHeader
import io.ktor.http.renderSetCookieHeader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import snd.komelia.settings.SecretsRepository

private const val REMEMBER_ME_COOKIE = "komga-remember-me"
private const val SESSION_COOKIE = "KOMGA-SESSION"
private const val API_KEY_HEADER = "X-API-Key"
private const val FRONT_PREFIX = "front:"

/**
 * The sign-ins in use, one [ServerSession] per server address (several servers, step 2), so a server's cookies and API
 * key are only ever sent to it. Cookies alone don't tell two servers on one machine (two ports) apart.
 */
class ServerSessions(private val secrets: SecretsRepository) {
    private val sessions = MutableStateFlow<Map<String, ServerSession>>(emptyMap())

    /** The session of the server at [url] (a new one the first time, and after [forget]). */
    fun session(url: String): ServerSession {
        sessions.value[url]?.let { return it }
        val created = ServerSession(url, secrets)
        sessions.update { if (url in it) it else it + (url to created) }
        return sessions.value.getValue(url)
    }

    /** Loads the sign-in kept for [url], if any (the API key is needed before the first request). */
    suspend fun load(url: String): ServerSession = session(url).also { it.load() }

    /**
     * Logged out of [url]: its cookies and API key are dropped, here and where they're kept. Anything the server still
     * answers to a request already on its way is ignored, so it can't bring the sign-in back.
     *
     * fork (23 Dec): throws, after all of it was tried, when what is kept couldn't be dropped.
     */
    suspend fun forget(url: String) {
        val session = session(url)
        sessions.update { it - url }
        session.end()
        val written = Url(url).toString()
        val tried = listOf(
            runCatching { secrets.deleteCookie(url) },
            runCatching { secrets.deleteApiKey(url) },
            runCatching { if (written != url) secrets.deleteCookie(written) },
            runCatching { secrets.deleteSecret(FRONT_PREFIX + url) },
        )
        tried.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { throw it }
    }

    /** Cookies for a client that only talks to [url]. */
    fun cookiesOf(url: String): CookiesStorage = object : CookiesStorage {
        override suspend fun addCookie(requestUrl: Url, cookie: Cookie) = session(url).addCookie(requestUrl, cookie)
        override suspend fun get(requestUrl: Url): List<Cookie> =
            if (belongsTo(requestUrl, url)) session(url).get(requestUrl) else emptyList()

        override fun close() = Unit
    }

    /**
     * Cookies for a client whose server changes ([current] is the one it talks to now): each request gets the cookies
     * of the server it goes to, also one still on its way while [current] changes.
     */
    fun cookiesByAddress(current: () -> String): CookiesStorage = object : CookiesStorage {
        override suspend fun addCookie(requestUrl: Url, cookie: Cookie) {
            sessionFor(requestUrl)?.addCookie(requestUrl, cookie)
        }

        override suspend fun get(requestUrl: Url): List<Cookie> =
            sessionFor(requestUrl)?.get(requestUrl) ?: emptyList()

        override fun close() = Unit

        private fun sessionFor(requestUrl: Url): ServerSession? {
            return ownerOf(requestUrl, sessions.value.keys + current())?.let { session(it) }
        }
    }

    /** On a request to [requestUrl]: other servers' own [headers] are taken off, its [FrontAccess] put on. */
    internal suspend fun onlyOwnHeaders(requestUrl: Url, headers: HeadersBuilder) {
        val known = sessions.value
        val owner = ownerOf(requestUrl, known.keys)?.let { known[it] }
        owner?.load()
        val own = owner?.ownHeaders().orEmpty()
        for (session in known.values) {
            for ((name, value) in session.ownHeaders()) if (own[name] != value) headers.takeOff(name, value)
        }
        owner?.front?.headers?.forEach { (name, value) -> headers[name] = value }
    }

    /** The server [requestUrl] goes to, of those in use. */
    internal suspend fun sessionAt(requestUrl: Url): ServerSession? {
        val known = sessions.value
        return ownerOf(requestUrl, known.keys)?.let { known[it] }?.also { it.load() }
    }

    /**
     * Whether a page that isn't Komga's, answering for [url], is one to sign in on: a service is known to stand in
     * front of it, or the address is secure (a Wi-Fi's own page can only come between where it isn't).
     */
    suspend fun canBeSignInService(url: String): Boolean =
        url.startsWith("https://", ignoreCase = true) || runCatching { load(url).front }.getOrNull() != null

    /** Without its last value a header would still be sent, empty. */
    private fun HeadersBuilder.takeOff(name: String, value: String) {
        remove(name, value)
        if (getAll(name).isNullOrEmpty()) remove(name)
    }

    /** The longest address wins: two servers can share a host and port, under different paths. */
    private fun ownerOf(requestUrl: Url, addresses: Set<String>): String? =
        addresses.filter { belongsTo(requestUrl, it) }.maxByOrNull { it.length }
}

/**
 * One server's sign-in: its cookies and API key. They are kept in the [SecretsRepository] only when that was agreed
 * to, see [keep]; otherwise they last until the app is closed.
 */
class ServerSession(internal val url: String, private val secrets: SecretsRepository) {
    private val cookies = AcceptAllCookiesStorage()
    private val loading = Mutex()
    private var loaded = false

    @kotlin.concurrent.Volatile
    private var ended = false

    /** One that is kept already was agreed to. */
    @kotlin.concurrent.Volatile
    private var isKept = false

    @kotlin.concurrent.Volatile
    var apiKey: String? = null
        private set

    /** What gets past a sign-in service in front of this server; null when there is none, or none is known. */
    @kotlin.concurrent.Volatile
    var front: FrontAccess? = null
        private set

    /** The kept sign-in, read once. */
    suspend fun load() = loading.withLock {
        if (loaded) return@withLock
        val kept = secrets.getCookie(url) ?: secrets.getCookie(Url(url).toString())
        // one that can't be read is no sign-in, not an error in every request
        kept?.let { runCatching { parseServerSetCookieHeader(it) }.getOrNull() }
            ?.let { cookies.addCookie(Url(url), it) }
        val keptKey = secrets.getApiKey(url)
        if (apiKey == null) apiKey = keptKey
        isKept = kept != null || keptKey != null
        if (front == null) front = keptFront()
        loaded = true
    }

    /** Whether the next sign-in by hand is kept for the next start. Until it works, one kept before stays. */
    suspend fun keep(agreed: Boolean) {
        load()
        isKept = agreed
    }

    /** [access] is used from now on; it is kept once the sign-in it is typed with works. */
    suspend fun tryFront(access: FrontAccess?) {
        load()
        if (!ended) front = access
    }

    /** [access] is used from now on, and kept as the sign-in is, see [keep]. */
    suspend fun setFront(access: FrontAccess?) {
        load()
        if (ended) return
        front = access
        storeFront()
    }

    private suspend fun keptFront(): FrontAccess? = runCatching {
        // one that can't be read is none: the service's page then comes up again
        secrets.getSecret(FRONT_PREFIX + url)?.let { Json.decodeFromString<FrontAccess>(it) }
    }.getOrNull()

    /** Not kept is no reason to fail what it came with: it is good until the app is closed. */
    private suspend fun storeFront() {
        val access = front
        runCatching {
            if (isKept && access != null) secrets.setSecret(FRONT_PREFIX + url, Json.encodeToString(access))
            else secrets.deleteSecret(FRONT_PREFIX + url)
        }
    }

    /** The headers that are this server's alone. */
    internal fun ownHeaders(): Map<String, String> =
        front?.headers.orEmpty() + listOfNotNull(apiKey?.let { API_KEY_HEADER to it })

    suspend fun setApiKey(key: String) {
        apiKey = key
        // one kept before that can't be dropped is no reason not to sign in
        if (isKept) secrets.setApiKey(url, key) else runCatching { secrets.deleteApiKey(url) }
    }

    /**
     * fork (19 Dec): no API key for this server any more, here and where it was kept: a sign-in with a password
     * after one with a key would otherwise still be sent the key (and be the key's user), and a key Komga refused
     * isn't tried again at the next start.
     */
    suspend fun clearApiKey() {
        apiKey = null
        // nothing kept is no error (the desktop keyring throws then)
        runCatching { secrets.deleteApiKey(url) }
    }

    internal fun end() {
        ended = true
        apiKey = null
        front = null
        cookies.close()
    }

    internal suspend fun get(requestUrl: Url): List<Cookie> {
        if (ended) return emptyList()
        load()
        // fork (19 Dec): signed in with a key, the key alone is sent: Komga would otherwise go on answering to the
        // session cookie it gave the key's sign-in, also once the key is deleted there
        val inFront = front?.cookies.orEmpty()
        // as the browser had them: encoded once more, the service wouldn't know them
        val opening = inFront.map { (name, value) -> Cookie(name, value, CookieEncoding.RAW) }
        if (apiKey != null) return opening
        return opening + cookies.get(requestUrl).filter { it.name !in inFront }
    }

    /**
     *
     * if cookie manually added as part of request then it'll be updated with request's path
     * SSE reconnection will reuse the request with cookie headers
     * which will in turn override cookie with new path, breaking all other requests
     * as a workaround, skip cookie if its path doesn't equal to '/'
     * see [io.ktor.client.plugins.cookies.HttpCookies.captureHeaderCookies]
     */
    internal suspend fun addCookie(requestUrl: Url, cookie: Cookie) {
        if (ended || !belongsTo(requestUrl, url)) return
        // the service gives whoever it refuses a new, empty session: it never takes the place of the one from its page
        if (cookie.name in front?.cookies.orEmpty()) return
        // fork (19 Dec): nor is one taken from a key's sign-in (see [get])
        if (apiKey != null) return
        val isLoginCookie = cookie.name == REMEMBER_ME_COOKIE || cookie.name == SESSION_COOKIE
        val komgaPath = Url(url).encodedPath.ifBlank { "/" }
        if (isLoginCookie && cookie.path != komgaPath) return

        cookies.addCookie(requestUrl, cookie)
        if (cookie.name == REMEMBER_ME_COOKIE && cookie.value.isNotBlank()) {
            if (isKept) secrets.setCookie(url, renderSetCookieHeader(cookie))
            else for (address in setOf(url, Url(url).toString())) {
                // nothing kept there is no error (the desktop keyring throws then)
                runCatching { secrets.deleteCookie(address) }
            }
        }
    }
}

/** Whether [request] goes to the server at [serverUrl]: same http or https, host and port, at or under its path. */
internal fun belongsTo(request: Url, serverUrl: String): Boolean {
    val server = runCatching { Url(serverUrl) }.getOrNull() ?: return false
    val path = server.encodedPath.trimEnd('/')
    val inPath = path.isEmpty() || request.encodedPath == path || request.encodedPath.startsWith("$path/")
    return request.protocol == server.protocol && request.host.equals(server.host, ignoreCase = true) &&
        request.port == server.port && inPath
}

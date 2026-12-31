// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.protocolWithAuthority
import io.ktor.http.takeFrom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import snd.komelia.offline.isSignInPagesAnswer
import kotlin.time.Duration.Companion.seconds

private val logger = KotlinLogging.logger("snd.komelia.http.FrontRenewal")
private const val MOST_REDIRECTS = 20
private val RENEWED_WITHIN = 30.seconds

/**
 * Renews the session of a sign-in service in front of a server, without its page: the service's own cookies often last
 * much longer than the session it gives for one server (Cloudflare Access: a day against 15 minutes), and with them it
 * sends whoever comes straight back, with a new session. A browser would do the same, unseen.
 */
class FrontRenewal(
    http: HttpClient,
    private val sessions: ServerSessions,
    private val scope: CoroutineScope,
    /** Switched off in Settings, only signing in on the service's page helps. */
    private val isOn: suspend () -> Boolean = { true },
) {
    private val http = http.config {
        followRedirects = false
        expectSuccess = false
    }
    private val lock = Mutex()
    private val running = mutableMapOf<String, Deferred<FrontAccess?>>()

    /** With what the service last showed its page, by server: it isn't asked with that again. */
    private val spent = mutableMapOf<String, FrontAccess>()

    /**
     * The service turned a request to [requestUrl] away, sent with [used]. Returns what to send it with again; null
     * when only its page helps, or it can't be reached now. Requests turned away together wait for one renewal, which
     * goes on when they are given up.
     */
    suspend fun renew(requestUrl: Url, used: FrontAccess?): FrontAccess? {
        val session = sessions.sessionAt(requestUrl) ?: return null
        val renewal = lock.withLock {
            val now = session.front ?: return null
            if (used != null && now.cookies != used.cookies) return now // renewed meanwhile
            if (!isOn() || now.portalCookies.isEmpty() || spent[session.url] == now) return null
            running[session.url]?.takeIf { it.isActive } ?: scope.async { renewed(session, now) }
                .also { running[session.url] = it }
        }
        return renewal.await()
    }

    private suspend fun renewed(session: ServerSession, before: FrontAccess): FrontAccess? = try {
        val after = withTimeout(RENEWED_WITHIN) { ask(Url(session.url), before) }
        when {
            // signed out, or signed in on the page, while the service was asked: that is what counts
            session.front != before -> session.front
            after == null -> {
                logger.info { "The sign-in service of ${session.url} wants to be signed in to again" }
                lock.withLock { spent[session.url] = before }
                null
            }

            else -> {
                logger.info { "The session of the sign-in service of ${session.url} was renewed" }
                session.setFront(after)
                after
            }
        }
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        // out of reach, too slow, or trouble of its own: the next request tries again
        logger.info { "The sign-in service of ${session.url} couldn't be asked: ${e::class.simpleName}: ${e.message}" }
        null
    }

    /** Goes where the service sends a browser that opens [server]; null: it stops at a page. */
    private suspend fun ask(server: Url, before: FrontAccess): FrontAccess? {
        val jar = CookieJar(before.portalCookies)
        val portals = before.portalCookies.keys.toMutableSet()
        var at = server
        var sentOn = 0
        while (true) {
            val headers = before.headers.takeIf { at.isOf(server) }
            val response = open(at, jar.cookiesFor(at), ContentType.Text.Html, headers)
            jar.take(at, response.headers.getAll(HttpHeaders.SetCookie).orEmpty())
            if (!at.isOf(server)) portals += at.protocolWithAuthority
            check(response.status.value < SERVER_TROUBLE) { "${at.host} answered ${response.status}" }
            val next = response.sendsTo(at) ?: break
            // never from a secure address to one that isn't
            if (server.protocol == URLProtocol.HTTPS && next.protocol != URLProtocol.HTTPS) return null
            check(++sentOn <= MOST_REDIRECTS) { "sent on more than $MOST_REDIRECTS times" }
            at = next
        }
        if (!at.isOf(server)) return null
        val after = before.copy(
            cookies = jar.cookiesFor(server),
            portalCookies = portals.associateWith { jar.cookiesFor(Url(it)) }.filterValues { it.isNotEmpty() },
        )
        return after.takeIf { leadsToKomga(server, it) }
    }

    /** Komga itself answers, be it that nobody is signed in there. */
    private suspend fun leadsToKomga(server: Url, access: FrontAccess): Boolean {
        val api = Url("${server.toString().trimEnd('/')}/api/v2/users/me")
        val answer = open(api, access.cookies, ContentType.Application.Json, access.headers)
        val type = answer.contentType()
        return when (answer.status) {
            HttpStatusCode.OK -> type?.match(ContentType.Application.Json) == true
            HttpStatusCode.Unauthorized ->
                !answer.isSignInPagesAnswer() && (type == null || type.match(ContentType.Application.Json))

            else -> false
        }
    }

    private suspend fun open(
        address: Url,
        cookies: Map<String, String>,
        accept: ContentType,
        headers: Map<String, String>?,
    ): HttpResponse = http.get(address) {
        header(HttpHeaders.Accept, accept)
        if (cookies.isNotEmpty()) header(HttpHeaders.Cookie, cookies.asCookieHeader())
        headers?.forEach { (name, value) -> header(name, value) }
    }

    private fun HttpResponse.sendsTo(from: Url): Url? {
        if (status.value !in REDIRECTS) return null
        val location = headers[HttpHeaders.Location] ?: return null
        return URLBuilder(from).apply {
            parameters.clear()
            fragment = ""
            takeFrom(location)
        }.build()
    }

    private fun Url.isOf(server: Url) = protocolWithAuthority.equals(server.protocolWithAuthority, ignoreCase = true)

    private companion object {
        const val SERVER_TROUBLE = 500
        val REDIRECTS = 300..399
    }
}

internal fun Map<String, String>.asCookieHeader(): String = entries.joinToString("; ") { "${it.key}=${it.value}" }

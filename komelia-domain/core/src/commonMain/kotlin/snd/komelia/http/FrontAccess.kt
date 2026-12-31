// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.ktor.client.HttpClient
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.SendingRequest
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HeadersBuilder
import io.ktor.http.HttpHeaders
import kotlinx.serialization.Serializable
import snd.komelia.offline.isSignInPagesAnswer

/**
 * What gets the app past a sign-in service that stands in front of a server (Cloudflare Access, Authelia, Authentik):
 * the session its page gave, or the headers of a token. Apart from Komga's own sign-in, which comes after it.
 */
@Serializable
data class FrontAccess(
    /** By name; sent to the server with every request, as the browser had them. */
    val cookies: Map<String, String> = emptyMap(),
    /** The service's own cookies, by its address: they renew a session that ran out. Only sent back to it. */
    val portalCookies: Map<String, Map<String, String>> = emptyMap(),
    val headers: Map<String, String> = emptyMap(),
) {
    /** Names only: this ends up in logs. */
    override fun toString() =
        "FrontAccess(cookies=${cookies.keys}, portals=${portalCookies.keys}, headers=${headers.keys})"
}

class ServerSignInsConfig {
    lateinit var sessions: ServerSessions

    /** Asked when a service turns a request away; null: the answer is passed on as it is. */
    var renewal: FrontRenewal? = null
}

/**
 * Sends the headers of [FrontAccess] to the server they are for, and takes them, and Komga's API key, off a request
 * that goes elsewhere: a redirect to the service's page takes a request's headers along. This runs for every request
 * that leaves, also for each one a redirect leads to.
 */
val ServerSignIns = createClientPlugin("ServerSignIns", ::ServerSignInsConfig) {
    val sessions = pluginConfig.sessions
    val renewal = pluginConfig.renewal
    // inside of what follows redirects: the first one away from the server is seen here
    if (renewal != null) on(Send) { request ->
        val address = request.url.build()
        val used = sessions.sessionAt(address)?.front
        val call = proceed(request)
        if (used == null || !call.response.isSignInPagesAnswer()) return@on call
        val renewed = renewal.renew(address, used) ?: return@on call
        // what was turned away never reached the server: sending it again does nothing twice
        call.response.bodyAsChannel().cancel(null)
        request.headers.replaceCookies(used.cookies.keys, renewed.cookies)
        proceed(request)
    }
    on(SendingRequest) { request, _ -> sessions.onlyOwnHeaders(request.url.build(), request.headers) }
}

/** The Cookie header was written before the request was sent the first time. */
private fun HeadersBuilder.replaceCookies(old: Set<String>, new: Map<String, String>) {
    val others = getAll(HttpHeaders.Cookie).orEmpty().flatMap { it.split(';') }.map { it.trim() }
        .filter { it.isNotEmpty() && it.substringBefore('=') !in old + new.keys }
    remove(HttpHeaders.Cookie)
    val all = others + new.map { (name, value) -> "$name=$value" }
    if (all.isNotEmpty()) append(HttpHeaders.Cookie, all.joinToString("; "))
}

fun HttpClient.withSignIns(sessions: ServerSessions, renewal: FrontRenewal? = null): HttpClient =
    config {
        install(ServerSignIns) {
            this.sessions = sessions
            this.renewal = renewal
        }
    }

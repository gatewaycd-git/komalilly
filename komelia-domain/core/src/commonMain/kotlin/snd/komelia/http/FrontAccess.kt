// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.ktor.client.HttpClient
import io.ktor.client.plugins.api.SendingRequest
import io.ktor.client.plugins.api.createClientPlugin
import kotlinx.serialization.Serializable

/**
 * What gets the app past a sign-in service that stands in front of a server (Cloudflare Access, Authelia, Authentik):
 * the session its page gave, or the headers of a token. Apart from Komga's own sign-in, which comes after it.
 */
@Serializable
data class FrontAccess(
    /** By name; sent to the server with every request, as the browser had them. */
    val cookies: Map<String, String> = emptyMap(),
    /** The service's own cookies, by its address: they renew a session that ran out. Only for its page, never sent. */
    val portalCookies: Map<String, Map<String, String>> = emptyMap(),
    val headers: Map<String, String> = emptyMap(),
) {
    /** Names only: this ends up in logs. */
    override fun toString() =
        "FrontAccess(cookies=${cookies.keys}, portals=${portalCookies.keys}, headers=${headers.keys})"
}

class ServerSignInsConfig {
    lateinit var sessions: ServerSessions
}

/**
 * Sends the headers of [FrontAccess] to the server they are for, and takes them, and Komga's API key, off a request
 * that goes elsewhere: a redirect to the service's page takes a request's headers along. This runs for every request
 * that leaves, also for each one a redirect leads to.
 */
val ServerSignIns = createClientPlugin("ServerSignIns", ::ServerSignInsConfig) {
    val sessions = pluginConfig.sessions
    on(SendingRequest) { request, _ -> sessions.onlyOwnHeaders(request.url.build(), request.headers) }
}

fun HttpClient.withSignIns(sessions: ServerSessions): HttpClient =
    config { install(ServerSignIns) { this.sessions = sessions } }

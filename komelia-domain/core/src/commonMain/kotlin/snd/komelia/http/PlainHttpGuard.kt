// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import kotlinx.io.IOException

/**
 * Plain (unencrypted) HTTP is off by default: passwords, cookies and books would cross the network readable by
 * anyone on it. The "Allow plain HTTP" switch (login screen, Settings > Account) turns it on. Loopback addresses
 * (this device) are always allowed, since nothing leaves the device.
 */
class PlainHttpNotAllowedException(val url: String) :
    IOException("Plain HTTP is turned off; $url isn't an https:// address")

class PlainHttpGuardConfig {
    var isAllowed: (Url) -> Boolean = { false }
}

/** Refuses every http:// request (except to this device) while [PlainHttpGuardConfig.isAllowed] is false. */
val PlainHttpGuard = createClientPlugin("PlainHttpGuard", ::PlainHttpGuardConfig) {
    val isAllowed = pluginConfig.isAllowed
    onRequest { request, _ ->
        val url = request.url
        if (url.protocol == URLProtocol.HTTP && !isLoopback(url.host) && !isAllowed(url.build())) {
            throw PlainHttpNotAllowedException(url.buildString())
        }
    }
}

/**
 * Plain HTTP per server (several servers, step 6): for a server known here its own choice counts, [others] for an
 * address being signed in to for the first time, and for servers it was never chosen for.
 */
class PlainHttpChoices(
    private val servers: () -> Map<String, Boolean?>,
    private val others: () -> Boolean,
) {
    fun isAllowed(url: Url): Boolean {
        val origin = originOf(url)
        val chosen = servers().entries.firstOrNull { (address, _) -> originOf(address) == origin }?.value
        return chosen ?: others()
    }

    private fun originOf(address: String) = runCatching { originOf(Url(address)) }.getOrNull()
    private fun originOf(url: Url) = "${url.protocol.name}://${url.host.lowercase()}:${url.port}"
}

/** An address that is http:// and not this device, i.e. one the guard would refuse while plain HTTP is off. */
fun needsPlainHttp(address: String): Boolean {
    val url = runCatching { Url(address) }.getOrNull() ?: return false
    return url.protocol == URLProtocol.HTTP && address.startsWith("http://", ignoreCase = true) &&
        !isLoopback(url.host)
}

internal fun isLoopback(host: String): Boolean {
    val h = host.lowercase().removePrefix("[").removeSuffix("]")
    return h == "localhost" || h.endsWith(".localhost") || h == "::1" || h.startsWith("127.")
}

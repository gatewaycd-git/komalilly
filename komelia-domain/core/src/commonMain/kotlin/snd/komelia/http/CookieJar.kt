// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.fromHttpToGmtDate
import io.ktor.http.protocolWithAuthority
import io.ktor.util.date.GMTDate

/**
 * The cookies of the sites one renewal goes through, as they were set (Ktor's own storage changes some values), each
 * sent only to where it belongs. [kept]: those from before, by address; they go to that address alone.
 */
internal class CookieJar(kept: Map<String, Map<String, String>>) {
    private class Kept(
        val name: String,
        val value: String,
        /** Where it was set. */
        val origin: Url,
        /** It goes to this host and those under it; null: only to the one it was set by. */
        val domain: String?,
        val isSecure: Boolean,
    )

    private var cookies: List<Kept> = kept.flatMap { (address, cookies) ->
        cookies.map { (name, value) -> Kept(name, value, Url(address), domain = null, isSecure = false) }
    }

    fun cookiesFor(address: Url): Map<String, String> =
        cookies.filter { it.goesTo(address) }.associate { it.name to it.value }

    /** [setCookies]: the headers of an answer from [from]. */
    fun take(from: Url, setCookies: List<String>) = setCookies.forEach { take(from, it) }

    private fun take(from: Url, setCookie: String) {
        val parts = setCookie.split(';')
        val name = parts.first().substringBefore('=').trim()
        if (name.isEmpty() || '=' !in parts.first()) return
        val attributes = parts.drop(1).associate {
            it.substringBefore('=').trim().lowercase() to it.substringAfter('=', "").trim()
        }
        val domain = attributes["domain"]?.trimStart('.')?.lowercase()?.takeIf { it.isNotEmpty() }
        // a site can't set one for another
        if (domain != null && !from.host.isUnder(domain)) return
        cookies = cookies.filterNot { it.name == name && it.goesTo(from) }
        if (isOver(attributes)) return
        cookies = cookies + Kept(name, parts.first().substringAfter('=').trim(), from, domain, "secure" in attributes)
    }

    /** Set only to take it away. */
    private fun isOver(attributes: Map<String, String>): Boolean {
        attributes["max-age"]?.toLongOrNull()?.let { return it <= 0 }
        val expires = attributes["expires"] ?: return false
        // a date that can't be read is none
        return runCatching { expires.replace('-', ' ').fromHttpToGmtDate() < GMTDate() }.getOrDefault(false)
    }

    private fun Kept.goesTo(address: Url): Boolean = when {
        isSecure && address.protocol != URLProtocol.HTTPS && address.host != origin.host -> false
        domain != null -> address.host.isUnder(domain)
        else -> address.protocolWithAuthority.equals(origin.protocolWithAuthority, ignoreCase = true)
    }

    private fun String.isUnder(domain: String) = lowercase().let { it == domain || it.endsWith(".$domain") }
}

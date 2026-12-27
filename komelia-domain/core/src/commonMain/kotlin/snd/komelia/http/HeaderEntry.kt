// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.ktor.client.plugins.ResponseException
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType

/** One header as it's typed on the sign-in form, for a sign-in service's token. */
data class HeaderEntry(val name: String = "", val value: String = "") {
    override fun toString() = "HeaderEntry($name)"
}

/** What the typed headers come to. */
sealed interface TypedHeaders {
    data class Fine(val headers: Map<String, String>) : TypedHeaders {
        override fun toString() = "Fine(${headers.keys})"
    }

    /** The header [name] (may be empty) has only one of its two parts, or signs no header can have. */
    data class Incomplete(val name: String) : TypedHeaders

    /** The app sets [name] itself. */
    data class Taken(val name: String) : TypedHeaders
}

/** Services show their headers as "Name: value": a whole line pasted as the name fills in both; not one typed. */
fun HeaderEntry.withName(typed: String): HeaderEntry {
    if (typed.length <= name.length + 1) return copy(name = typed)
    val line = typed.trim()
    val colon = line.indexOf(':')
    if (colon <= 0 || colon == line.lastIndex) return copy(name = typed)
    return HeaderEntry(line.take(colon).trim(), line.drop(colon + 1).trim())
}

/** The same line pasted as the value: Cloudflare's page copies "CF-Access-Client-Id: …" in one go. */
fun HeaderEntry.withValue(typed: String): HeaderEntry {
    val line = typed.trim()
    val prefix = "$name:"
    return copy(value = if (line.startsWith(prefix, ignoreCase = true)) line.drop(prefix.length).trim() else typed)
}

fun checkHeaders(entries: List<HeaderEntry>): TypedHeaders {
    val typed = entries.map { HeaderEntry(it.name.trim().trimEnd(':'), it.value.trim()) }
        .filter { it.name.isNotEmpty() || it.value.isNotEmpty() }
    typed.firstOrNull { !it.name.isHeaderName() || !it.value.isHeaderValue() }
        ?.let { return TypedHeaders.Incomplete(it.name) }
    typed.firstOrNull { entry -> SET_BY_THE_APP.any { it.equals(entry.name, ignoreCase = true) } }
        ?.let { return TypedHeaders.Taken(it.name) }
    return TypedHeaders.Fine(typed.associate { it.name to it.value })
}

/** Komga reads this header too, as its own sign-in: a password can't go beside it. */
fun Map<String, String>.takePasswordsPlace(): Boolean =
    keys.any { it.equals(HttpHeaders.Authorization, ignoreCase = true) }

/**
 * Whether a password meant for Komga was refused by a service in front of it (Authelia takes every password for its
 * own, also from someone signed in on its page): Komga answers in JSON, a sign-in page is HTML; this is neither.
 */
fun isPasswordTakenInFront(e: Throwable): Boolean {
    if (e !is ResponseException || e.response.status != HttpStatusCode.Unauthorized) return false
    val type = e.response.contentType() ?: return false
    return !type.match(ContentType.Application.Json) && !type.match(ContentType.Text.Html)
}

private fun String.isHeaderName() = isNotEmpty() && all { it in '!'..'~' && it !in "\"(),/:;<=>?@[\\]{}" }
private fun String.isHeaderValue() = isNotEmpty() && all { it in ' '..'~' }

private val SET_BY_THE_APP = listOf(
    "X-API-Key", HttpHeaders.Cookie, HttpHeaders.Host, HttpHeaders.Connection, HttpHeaders.ContentLength,
    HttpHeaders.ContentType, HttpHeaders.TransferEncoding, HttpHeaders.Accept, HttpHeaders.AcceptEncoding,
)

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.ktor.client.plugins.RedirectResponseException
import io.ktor.http.HttpHeaders

/**
 * The sign-in services the form knows the token's headers of, so only the values are typed. Not here: Authelia and
 * Authentik. They read an account in Authorization, which goes on to Komga: that refuses the API key beside it.
 */
enum class FrontService(val headerNames: List<String>) {
    NONE(emptyList()),
    CLOUDFLARE(listOf("CF-Access-Client-Id", "CF-Access-Client-Secret")),
    PANGOLIN(listOf("P-Access-Token-Id", "P-Access-Token")),
    OTHER(emptyList());

    /** Its headers with nothing filled in. */
    fun emptyHeaders(): List<HeaderEntry> =
        if (this == OTHER) listOf(HeaderEntry()) else headerNames.map { HeaderEntry(it) }

    companion object {
        fun of(entries: List<HeaderEntry>): FrontService {
            if (entries.isEmpty()) return NONE
            val names = entries.map { it.name.trim().lowercase() }.sorted()
            return listOf(CLOUDFLARE, PANGOLIN).firstOrNull { it.headerNames.map(String::lowercase).sorted() == names }
                ?: OTHER
        }

        /** Which one sent the app away with the error [e]; null: not one that is known by its address. */
        fun thatAnswered(e: Throwable): FrontService? {
            val sentTo = (e as? RedirectResponseException)?.response?.headers?.get(HttpHeaders.Location)
            return CLOUDFLARE.takeIf { CLOUDFLARES_PAGE.containsMatchIn(sentTo ?: e.message.orEmpty()) }
        }

        private val CLOUDFLARES_PAGE = Regex("""https://[\w-]+\.cloudflareaccess\.com/""")
    }
}

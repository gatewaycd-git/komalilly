// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.ktor.http.Url
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * fork: whether the servers the server check watches answer right now, for [SavedCoverFallback]: a cover of a server
 * not known to answer (at start, before the first check, or once it stopped answering) comes from the cache first,
 * at once. Asking first, a server that doesn't answer at all kept the cards blank until the connection gave up (about
 * a minute), and by then the app had switched to the downloads. Servers not watched here are asked first, as before.
 */
object ServerAnswering {
    private val watched = MutableStateFlow<Map<String, Boolean?>>(emptyMap())

    /** [url]'s server answers ([answers] true), doesn't (false), or isn't known yet (null). */
    fun set(url: String, answers: Boolean?) {
        val origin = originOf(url) ?: return
        watched.update { it + (origin to answers) }
    }

    /** [url]'s server is no longer watched (another one is in use). */
    fun forget(url: String) {
        val origin = originOf(url) ?: return
        watched.update { it - origin }
    }

    /** Covers from [url]'s server come from the cache first: it is watched and not known to answer. */
    fun cacheFirst(url: String): Boolean {
        val origin = originOf(url) ?: return false
        val known = watched.value
        return origin in known && known[origin] != true
    }

    internal fun clear() = watched.update { emptyMap() }

    private fun originOf(url: String): String? = runCatching {
        val parsed = Url(url)
        if (parsed.host.isEmpty()) null else "${parsed.protocol.name}://${parsed.host.lowercase()}:${parsed.port}"
    }.getOrNull()
}

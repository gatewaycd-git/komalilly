// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline

import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode

/**
 * The cover Komga has [chosen] for a book or series, as [load] brings it. Komga makes a new cover when it reads a file
 * again, and the one it named a moment ago is gone then (404), which ended the whole download: it is asked once more,
 * and a book without a cover is better than none.
 */
internal suspend fun <T : Any, R> chosenCover(chosen: suspend () -> T?, load: suspend (T) -> R): R? {
    repeat(2) {
        val cover = chosen() ?: return null
        try {
            return load(cover)
        } catch (e: ClientRequestException) {
            if (e.response.status != HttpStatusCode.NotFound) throw e
        }
    }
    return null
}

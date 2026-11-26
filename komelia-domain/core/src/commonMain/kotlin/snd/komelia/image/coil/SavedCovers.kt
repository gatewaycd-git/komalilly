// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image.coil

import kotlinx.coroutines.CancellationException
import snd.komga.client.book.KomgaBookId
import snd.komga.client.series.KomgaSeriesId

/**
 * Komga covers saved in the HTTP client's disk cache, read without going to the network. Offline (or with the
 * server down, which switches to offline) a Komga series or book that isn't downloaded has no cover of its own;
 * when it was shown online before, its saved cover is used instead of a blank card. Nothing is sent anywhere: the
 * client behind these asks the cache only ("only-if-cached"), so a cover never saved is simply null.
 */
class SavedCovers(
    private val seriesCover: suspend (KomgaSeriesId) -> ByteArray?,
    private val bookCover: suspend (KomgaBookId) -> ByteArray?,
) {
    suspend fun series(seriesId: KomgaSeriesId): ByteArray? = orNull { seriesCover(seriesId) }
    suspend fun book(bookId: KomgaBookId): ByteArray? = orNull { bookCover(bookId) }

    private suspend fun orNull(read: suspend () -> ByteArray?): ByteArray? = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null // not in the cache (or no Komga server set up): no cover, as before
    }
}

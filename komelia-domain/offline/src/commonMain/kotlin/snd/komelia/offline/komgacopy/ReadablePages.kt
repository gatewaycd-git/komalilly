// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.komgacopy

import io.github.oshai.kotlinlogging.KotlinLogging
import snd.komelia.offline.isUnreadableAnswer
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.Page

private val logger = KotlinLogging.logger("snd.komelia.offline.komgacopy.ReadablePages")

/**
 * Pages of Komga's lists with what can't be read left out. One item this app doesn't understand (a newer Komga's, say)
 * makes its whole page unreadable: the page is then asked for in smaller parts, down to the item, which is skipped.
 * One for each time the lists are read.
 */
internal class ReadablePages {
    /** How many items were left out so far. */
    var skipped = 0
        private set

    class Part<T>(val content: List<T>, val total: Int, val last: Boolean, val skipped: Int) {
        val isEmpty get() = content.isEmpty() && skipped == 0
    }

    suspend fun <T> read(request: KomgaPageRequest, fetch: suspend (KomgaPageRequest) -> Page<T>): Part<T> {
        val page = try {
            fetch(request)
        } catch (e: Exception) {
            if (!isUnreadableAnswer(e)) throw e
            return inParts(request, e, fetch)
        }
        return Part(page.content, page.totalElements, page.last, skipped = 0)
    }

    private suspend fun <T> inParts(
        whole: KomgaPageRequest,
        error: Exception,
        fetch: suspend (KomgaPageRequest) -> Page<T>,
    ): Part<T> {
        val size = whole.size ?: throw error
        val index = whole.pageIndex ?: 0
        val content = mutableListOf<T>()
        var total: Int? = null
        var left = 0
        val parts = smallestDivisor(size)
        val partSize = size / parts
        for (part in 0 until parts) {
            val partIndex = index * parts + part
            if (total != null && partIndex * partSize >= total) break
            val request = KomgaPageRequest(pageIndex = partIndex, size = partSize, sort = whole.sort)
            val read = if (partSize > 1) read(request, fetch) else readOne(request, error, fetch)
            if (read == null) {
                left++
                continue
            }
            content += read.content
            left += read.skipped
            total = read.total
        }
        // nothing at all could be read: that's the server, not an item
        val known = total ?: throw error
        return Part(content, known, last = (index + 1) * size >= known, skipped = left)
    }

    /** The one item of [request], or null when it's the one that can't be read. */
    private suspend fun <T> readOne(
        request: KomgaPageRequest,
        error: Exception,
        fetch: suspend (KomgaPageRequest) -> Page<T>,
    ): Part<T>? = try {
        val page = fetch(request)
        Part(page.content, page.totalElements, page.last, skipped = 0)
    } catch (e: Exception) {
        if (!isUnreadableAnswer(e)) throw e
        if (++skipped > SKIP_AT_MOST) throw error
        logger.warn(e) { "Komga copy: item ${request.pageIndex} of the list can't be read, left out" }
        null
    }

    private fun smallestDivisor(size: Int): Int = (2..size).firstOrNull { size % it == 0 } ?: 1

    private companion object {
        /** With more, the server is at fault and not a few items. */
        const val SKIP_AT_MOST = 20
    }
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.readprogress

import snd.komga.client.book.KomgaBookReadProgressUpdateRequest

/**
 * What Komga is told of [page], reached in a downloaded copy with more pages than the [serverPages] of the file that
 * Komga has now. As it is, the number would mean something else there: the new file's last page marks the book as read,
 * and a page after it is refused. So the place goes as far as the new file has pages, short of its last one, and the
 * book is read once the copy was read to its end ([isFinished]). Null when there is no page to tell of.
 */
fun placeForServer(page: Int, isFinished: Boolean, serverPages: Int): KomgaBookReadProgressUpdateRequest? = when {
    isFinished -> KomgaBookReadProgressUpdateRequest(completed = true)
    // no pages: Komga is still reading the file, or can't
    serverPages <= 0 || page < serverPages -> KomgaBookReadProgressUpdateRequest(page = page)
    serverPages > 1 -> KomgaBookReadProgressUpdateRequest(page = serverPages - 1)
    else -> null
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.book.R2Progression

/**
 * Keeps the device's own copy of a book's reading progress in step while reading online (upstream #124). Online,
 * progress went to Komga only, so going offline showed the device's older progress until Komga's own news of the
 * change arrived (it doesn't with the Komga copy switched off, or when the connection drops right after reading).
 * Called after Komga accepted the change, for books kept on the device; written as the signed-in user.
 *
 * `isOnKomga`: whether Komga did take it. It isn't told of a book it no longer has, or of a page its file doesn't have.
 */
interface ProgressMirror {
    suspend fun marked(bookId: KomgaBookId, request: KomgaBookReadProgressUpdateRequest, isOnKomga: Boolean)
    suspend fun progression(bookId: KomgaBookId, progression: R2Progression, isOnKomga: Boolean)
    suspend fun deleted(bookId: KomgaBookId)
}

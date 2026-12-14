// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.media.repository

import snd.komelia.offline.media.model.OfflineMedia
import snd.komga.client.book.KomgaBookId

interface OfflineMediaRepository {
    suspend fun save(media: OfflineMedia)
    suspend fun find(id: KomgaBookId): OfflineMedia?
    suspend fun findAll(ids: List<KomgaBookId>): List<OfflineMedia>
    suspend fun get(id: KomgaBookId): OfflineMedia
    suspend fun delete(id: KomgaBookId)
    suspend fun delete(bookIds: List<KomgaBookId>)

    /**
     * fork: the books opened with a password that was only to last until the app is closed need it again. How many.
     */
    suspend fun lockAgain(): Int
}
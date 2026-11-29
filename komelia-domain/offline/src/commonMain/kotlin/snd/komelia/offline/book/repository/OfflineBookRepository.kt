// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.book.repository

import snd.komelia.offline.book.model.OfflineBook
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.user.KomgaUserId

interface OfflineBookRepository {
    suspend fun save(book: OfflineBook)

    /**
     * fork: keeps [hash] for [book]'s file, unless the file was replaced since [book] was read; whether it was kept.
     * Nothing else of the book changes: saving the whole book again could undo a scan's change made meanwhile.
     */
    suspend fun saveFileHash(book: OfflineBook, hash: String): Boolean
    suspend fun find(id: KomgaBookId): OfflineBook?
    suspend fun exists(id: KomgaBookId): Boolean
    suspend fun findIn(ids: Collection<KomgaBookId>): List<OfflineBook>


    suspend fun findFirstIdInSeriesOrNull(seriesId: KomgaSeriesId): KomgaBookId?

    suspend fun findLastIdInSeriesOrNull(seriesId: KomgaSeriesId): KomgaBookId?

    suspend fun findFirstUnreadIdInSeriesOrNull(
        seriesId: KomgaSeriesId,
        userId: KomgaUserId,
    ): KomgaBookId?

    suspend fun findAllBySeriesIds(seriesIds: List<KomgaSeriesId>): List<OfflineBook>
    suspend fun findAllIdsBySeriesId(seriesId: KomgaSeriesId): List<KomgaBookId>
    suspend fun findAllIdsByLibraryId(libraryId: KomgaLibraryId): List<KomgaBookId>
    suspend fun get(id: KomgaBookId): OfflineBook
    suspend fun findAll(id: KomgaSeriesId): List<OfflineBook>
    suspend fun findAllNotDeleted(id: KomgaSeriesId): List<OfflineBook>

    /** fork: every book whose file is on the device and not deleted, in one query (download counts, Storage). */
    suspend fun findAllDownloaded(): List<OfflineBook>

    /** fork: the libraries with at least one of those. */
    suspend fun findLibrariesWithDownloads(): Set<KomgaLibraryId>

    /** fork: how many of those each series has, leaving out those in [exceptLibraries]. */
    suspend fun countDownloadedBySeries(exceptLibraries: Collection<KomgaLibraryId>): Map<KomgaSeriesId, Int>
    suspend fun delete(id: KomgaBookId)

    suspend fun delete(ids: Collection<KomgaBookId>)
}
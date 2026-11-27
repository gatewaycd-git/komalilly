// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komga.client.series.KomgaSeriesId

/** Where a series' book undo copy is kept: next to the books (local libraries) or on this device (Komga). */
interface BookCopyStore {
    /** Local library: failures are files that can't be written, not a server that doesn't answer. */
    val isLocal: Boolean

    suspend fun read(seriesId: KomgaSeriesId): String?
    suspend fun write(seriesId: KomgaSeriesId, copy: String)
    suspend fun delete(seriesId: KomgaSeriesId)
}

/**
 * A local series' book undo copy, as `Series/.komalilly/find-details-books-undo.json`, so Undo still works after a
 * restart or a reinstall. A folder that can't be reached or written throws, and the save stops before any change.
 */
class LocalBookCopyStore(
    private val access: LocalFolderAccess,
    private val series: OfflineSeriesRepository,
    private val io: CoroutineDispatcher = localIoDispatcher,
) : BookCopyStore {
    override val isLocal = true

    override suspend fun read(seriesId: KomgaSeriesId): String? {
        val folder = series.find(seriesId)?.url ?: return null
        return withContext(io) {
            val meta = access.childFolder(folder, LocalSidecars.FOLDER, create = false) ?: return@withContext null
            val file = access.list(meta).firstOrNull { !it.isDirectory && it.name == FILE } ?: return@withContext null
            access.readBytes(file.key).decodeToString()
        }
    }

    override suspend fun write(seriesId: KomgaSeriesId, copy: String) {
        val folder = checkNotNull(series.find(seriesId)?.url) { "No series $seriesId" }
        withContext(io) {
            val meta = checkNotNull(access.childFolder(folder, LocalSidecars.FOLDER, create = true)) {
                "Can't make the .komalilly folder"
            }
            access.writeFile(meta, FILE, copy.encodeToByteArray())
        }
    }

    override suspend fun delete(seriesId: KomgaSeriesId) {
        val folder = series.find(seriesId)?.url ?: return
        withContext(io) {
            access.childFolder(folder, LocalSidecars.FOLDER, create = false)?.let { access.deleteFile(it, FILE) }
        }
    }

    private companion object {
        const val FILE = "find-details-books-undo.json"
    }
}

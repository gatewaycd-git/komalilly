// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local.repository

import snd.komelia.offline.local.model.LocalLibrary
import snd.komelia.offline.local.model.LocalLibraryGroup
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komga.client.library.KomgaLibraryId
import kotlin.time.Instant

interface LocalLibraryRepository {
    /**
     * Saves everything but the colour, which only [setColour] changes (a scan saving at the same time can't undo it).
     */
    suspend fun save(library: LocalLibrary)
    suspend fun setColour(libraryId: KomgaLibraryId, colour: Long?)

    /**
     * fork (23 Dec): how a scan of [folder] stands. Nothing is saved when the library is gone, or has another folder
     * by now: the scan is of the old one then, and saving all it began with put the old folder back. [scannedAt]:
     * null keeps the last scan's time.
     */
    suspend fun saveScan(
        libraryId: KomgaLibraryId,
        folder: String,
        status: LocalLibraryStatus,
        scannedAt: Instant? = null,
    )
    suspend fun find(libraryId: KomgaLibraryId): LocalLibrary?
    suspend fun findByFolder(folder: String): LocalLibrary?
    suspend fun findAll(): List<LocalLibrary>
    suspend fun delete(libraryId: KomgaLibraryId)

    // folders of libraries
    /** Saves everything but the name and colour, which only [setGroupLook] changes. */
    suspend fun saveGroup(group: LocalLibraryGroup)
    suspend fun setGroupLook(id: String, name: String?, colour: Long?)

    /** fork (23 Dec): as [saveScan], for a folder of libraries; [status] null keeps the one it has. */
    suspend fun saveGroupScan(id: String, folder: String, status: LocalLibraryStatus?, scannedAt: Instant? = null)
    suspend fun findGroup(id: String): LocalLibraryGroup?
    suspend fun findAllGroups(): List<LocalLibraryGroup>
    suspend fun deleteGroup(id: String)
}

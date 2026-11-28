// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local.repository

import snd.komelia.offline.local.model.LocalLibrary
import snd.komelia.offline.local.model.LocalLibraryGroup
import snd.komga.client.library.KomgaLibraryId

interface LocalLibraryRepository {
    /**
     * Saves everything but the colour, which only [setColour] changes (a scan saving at the same time can't undo it).
     */
    suspend fun save(library: LocalLibrary)
    suspend fun setColour(libraryId: KomgaLibraryId, colour: Long?)
    suspend fun find(libraryId: KomgaLibraryId): LocalLibrary?
    suspend fun findByFolder(folder: String): LocalLibrary?
    suspend fun findAll(): List<LocalLibrary>
    suspend fun delete(libraryId: KomgaLibraryId)

    // folders of libraries
    /** Saves everything but the name and colour, which only [setGroupLook] changes. */
    suspend fun saveGroup(group: LocalLibraryGroup)
    suspend fun setGroupLook(id: String, name: String?, colour: Long?)
    suspend fun findGroup(id: String): LocalLibraryGroup?
    suspend fun findAllGroups(): List<LocalLibraryGroup>
    suspend fun deleteGroup(id: String)
}

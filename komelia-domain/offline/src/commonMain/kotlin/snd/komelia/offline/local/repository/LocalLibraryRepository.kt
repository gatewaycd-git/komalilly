// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local.repository

import snd.komelia.offline.local.model.LocalLibrary
import snd.komga.client.library.KomgaLibraryId

interface LocalLibraryRepository {
    suspend fun save(library: LocalLibrary)
    suspend fun find(libraryId: KomgaLibraryId): LocalLibrary?
    suspend fun findByFolder(folder: String): LocalLibrary?
    suspend fun findAll(): List<LocalLibrary>
    suspend fun delete(libraryId: KomgaLibraryId)
}

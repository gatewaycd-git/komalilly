// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.local.LocalLibraries.AddResult
import snd.komelia.offline.local.model.LocalLibraryGroup
import snd.komelia.offline.local.repository.LocalLibraryRepository
import snd.komga.client.library.KomgaLibraryId

private val logger = KotlinLogging.logger("snd.komelia.offline.local.LibraryFolderCheck")

/** Which folders can be a local library's, or a folder of libraries': not the downloads', nor one in use already. */
internal class LibraryFolderCheck(
    private val access: LocalFolderAccess,
    private val localLibraries: LocalLibraryRepository,
    private val libraries: OfflineLibraryRepository,
    private val markers: FolderMarkers,
    private val downloadsDirectory: Flow<PlatformFile>,
    private val groupName: suspend (LocalLibraryGroup) -> String,
) {
    /**
     * Why a folder can't be a library's, or null when it can. fork (23 Dec): also asked when a folder is chosen for a
     * library or folder of libraries that is there already ([forLibrary], [forGroup]): the downloads were taken then.
     */
    suspend fun refusal(
        key: String,
        forLibrary: KomgaLibraryId? = null,
        forGroup: String? = null,
    ): AddResult? {
        val path = access.comparablePath(key)
        overlapping(key, forLibrary, forGroup)?.let { return AddResult.Overlaps(it) }
        val downloadsKey = access.locationKey(downloadsDirectory.first())
        val downloads = access.comparablePath(downloadsKey)
        val isInDownloads = LocalFolderGuard.isInside(path, downloads)
        if (!isInDownloads && !LocalFolderGuard.isInside(downloads, path)) return null
        // a removed server's kept downloads lie there: their folder can be chosen again
        val isThereAlready = forLibrary != null || forGroup != null
        return if (isThereAlready && isInDownloads && isInKeptFolder(path, downloadsKey)) null else AddResult.Downloads
    }

    /** Whether [path] is a removed server's kept folder in the downloads, or in one. */
    private suspend fun isInKeptFolder(path: String, downloadsKey: String): Boolean = try {
        val folder = withContext(localIoDispatcher) { access.list(downloadsKey) }
            .firstOrNull { it.isDirectory && LocalFolderGuard.isInside(path, access.comparablePath(it.key)) }
        folder != null && (markers.server(folder.key)?.kept ?: KeptFolders.isKept(folder.name))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.warn(e) { "Can't look into the downloads" }
        false
    }

    /** The name of what the folder [key] overlaps with, other than the library or folder it is chosen for. */
    suspend fun overlapping(
        key: String,
        forLibrary: KomgaLibraryId? = null,
        forGroup: String? = null,
    ): String? {
        val path = access.comparablePath(key)
        fun clashes(other: String): Boolean {
            val otherPath = access.comparablePath(other)
            return LocalFolderGuard.isInside(path, otherPath) || LocalFolderGuard.isInside(otherPath, path)
        }
        localLibraries.findAllGroups().firstOrNull { it.id != forGroup && clashes(it.folder) }
            ?.let { return groupName(it) }
        val other = localLibraries.findAll()
            .filterNot { it.libraryId == forLibrary || (forGroup != null && it.groupId == forGroup) }
            .firstOrNull { clashes(it.folder) } ?: return null
        return libraries.find(other.libraryId)?.name ?: access.folderName(other.folder)
    }
}

/** The last part of a folder's path: its name, also for an old key that can't be read any more. */
internal fun LocalFolderAccess.folderName(key: String): String =
    comparablePath(key).trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\')

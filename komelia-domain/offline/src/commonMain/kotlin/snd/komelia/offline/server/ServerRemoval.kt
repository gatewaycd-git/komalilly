// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.server

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.library.model.OfflineLibrary
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.local.LocalFolderAccess
import snd.komelia.offline.local.LocalLibraries
import snd.komelia.offline.local.localIoDispatcher
import snd.komelia.offline.server.actions.MediaServerDeleteAction
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komelia.offline.server.repository.OfflineMediaServerRepository
import snd.komelia.offline.sync.safeFileName

private val logger = KotlinLogging.logger { }

/**
 * Removing a server logged out of (the user, 6 Dec): its card goes from Accounts & libraries, and its downloads are
 * either deleted with it ([removeWithDownloads]) or kept as local libraries ([removeKeepingDownloads]): each Komga
 * library's download folder becomes a local library of the same name, read in place.
 */
class ServerRemoval(
    private val servers: OfflineMediaServerRepository,
    private val libraries: OfflineLibraryRepository,
    private val books: OfflineBookRepository,
    private val deleteServer: MediaServerDeleteAction,
    private val localLibraries: LocalLibraries,
    private val access: LocalFolderAccess,
    private val savedServers: SavedServers,
) {
    /** What keeping the downloads came to: the local libraries made, and where the books are. */
    data class Kept(val libraries: Int, val folder: String?)

    /** Whether anything of the server is downloaded (with nothing, Remove doesn't ask). */
    suspend fun hasDownloads(serverId: OfflineMediaServerId): Boolean = downloadsByLibrary(serverId).isNotEmpty()

    /**
     * Whether any of its downloads is in the app's own storage, which goes with the app: kept as local libraries, they
     * would stay there (local libraries are never moved), so the dialog says so while choosing another folder can
     * still move them.
     */
    suspend fun downloadsGoWithTheApp(serverId: OfflineMediaServerId): Boolean =
        downloadsByLibrary(serverId).values.flatten()
            .any { access.goesWithTheApp(access.locationKey(it.fileDownloadPath)) }

    /** Whether the server is no longer known here (removed, even if keeping its downloads then went wrong). */
    suspend fun isGone(serverId: OfflineMediaServerId): Boolean = servers.find(serverId) == null

    /** Removes the server and everything of it on this device, downloaded files included. */
    suspend fun removeWithDownloads(serverId: OfflineMediaServerId) {
        refuseSignedIn(serverId)
        deleteServer.execute(serverId)
        savedServers.refresh()
    }

    /**
     * Removes the server; its download folder is renamed "<its name> (kept)", so a later sign-in there downloads into
     * a folder of its own, and each library's folder in it becomes a local library. Nothing changes when the folder
     * can't be found or renamed ([KeepingDownloadsException]). Once renamed, the server goes even if a library can't be
     * added; the books then stay in that folder, which the exception names.
     */
    suspend fun removeKeepingDownloads(serverId: OfflineMediaServerId): Kept {
        val server = refuseSignedIn(serverId) ?: return Kept(0, null)
        val downloads = downloadsByLibrary(serverId)
        if (downloads.isEmpty()) {
            removeWithDownloads(serverId)
            return Kept(0, null)
        }
        // a book's file is in its series' folder, in its library's, in the server's
        val libraryFolders = downloads.mapValues { (_, books) -> books.map { folderAbove(it, levels = 2) }.distinct() }
        val serverFolders = libraryFolders.values.flatten().map { it?.let(access::parentOf) }.distinct()
        val serverFolder = serverFolders.singleOrNull()
        if (serverFolder == null || libraryFolders.values.any { it.size != 1 || it.single() == null }) {
            throw KeepingDownloadsException(NOT_IN_ONE_FOLDER)
        }
        val folderNames = libraryFolders.mapValues { (_, folders) -> access.displayName(folders.single()!!) }
        val renamed = rename(serverFolder, keptName(serverFolder, server.name ?: hostOf(server.url)))

        // the rows point at the old place now: they go without their files, which stay where they are
        downloads.values.flatten().forEach { books.save(it.toMetadataOnly()) }
        deleteServer.execute(serverId)
        savedServers.refresh()

        val children = withContext(localIoDispatcher) { access.list(renamed) }.filter { it.isDirectory }
        var added = 0
        val failed = mutableListOf<String>()
        for ((library, folderName) in folderNames) {
            val folder = children.firstOrNull { it.name == folderName }
            val result = folder?.let { runCatching { localLibraries.addKept(it.key, library.name) } }
            if (result?.getOrNull() is LocalLibraries.AddResult.Added) added++
            else {
                result?.exceptionOrNull()?.let { if (it is CancellationException) throw it }
                logger.warn(result?.exceptionOrNull()) { "Couldn't keep ${library.name} as a local library: $result" }
                failed += library.name
            }
        }
        val where = access.displayPath(renamed)
        if (failed.isNotEmpty()) throw KeepingDownloadsException(notAdded(failed, where))
        return Kept(added, where)
    }

    private suspend fun refuseSignedIn(serverId: OfflineMediaServerId) =
        servers.find(serverId)?.also { check(!it.signedIn) { "Sign out of ${it.url} before removing it" } }

    private suspend fun downloadsByLibrary(serverId: OfflineMediaServerId): Map<OfflineLibrary, List<OfflineBook>> =
        libraries.findAllByMediaServer(serverId)
            .associateWith { library ->
                books.findIn(books.findAllIdsByLibraryId(library.id)).filter { it.fileDownloaded }
            }
            .filterValues { it.isNotEmpty() }

    private fun folderAbove(book: OfflineBook, levels: Int): String? {
        var key: String? = access.locationKey(book.fileDownloadPath)
        repeat(levels) { key = key?.let(access::parentOf) }
        return key
    }

    /** "<name> (kept)", or "(kept 2)" and on when that is taken. */
    private suspend fun keptName(serverFolder: String, name: String): String {
        val parent = access.parentOf(serverFolder) ?: return "${safeFileName(name)} (kept)"
        val taken = withContext(localIoDispatcher) { access.list(parent) }.map { it.name }.toSet()
        val first = "${safeFileName(name)} (kept)"
        return generateSequence(1) { it + 1 }
            .map { if (it == 1) first else "${safeFileName(name)} (kept $it)" }
            .first { it !in taken }
    }

    private suspend fun rename(folder: String, name: String): String = try {
        withContext(localIoDispatcher) { access.renameFolder(folder, name) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.warn(e) { "Couldn't rename $folder to $name" }
        throw KeepingDownloadsException(CANT_RENAME, e)
    }

    private fun hostOf(url: String) = url.substringAfter("://").substringBefore('/').substringBefore(':')

    private companion object {
        const val NOT_IN_ONE_FOLDER = "Its downloads aren't all in its own folder, so they can't be kept as local " +
            "libraries. Nothing was changed."
        const val CANT_RENAME = "Its download folder couldn't be renamed, so its downloads can't be kept as local " +
            "libraries. Nothing was changed."

        fun notAdded(libraries: List<String>, where: String) =
            "The server was removed, but ${libraries.joinToString()} couldn't be made a local library. " +
                "The books are in $where: add that folder as a local library to read them."
    }
}

/** fork: keeping a removed server's downloads didn't work; its message says what happened, in plain words. */
class KeepingDownloadsException(message: String, cause: Throwable? = null) : Exception(message, cause)

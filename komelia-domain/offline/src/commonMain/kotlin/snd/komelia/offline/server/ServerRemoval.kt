// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.server

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.library.model.OfflineLibrary
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.local.FolderMarkers
import snd.komelia.offline.local.KeptFolders
import snd.komelia.offline.local.LibrarySidecar
import snd.komelia.offline.local.LocalFolderAccess
import snd.komelia.offline.local.LocalLibraries
import snd.komelia.offline.local.ServerSidecar
import snd.komelia.offline.local.SidecarLibrarySource
import snd.komelia.offline.local.localIoDispatcher
import snd.komelia.offline.server.actions.MediaServerDeleteAction
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komelia.offline.server.repository.OfflineMediaServerRepository

private val logger = KotlinLogging.logger("snd.komelia.offline.server.ServerRemoval")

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
    private val markers = FolderMarkers(access)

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
     * a folder of its own, and becomes a folder of libraries: each library's folder in it is a local library. Nothing
     * changes when the folder can't be found or renamed ([KeepingDownloadsException]). Once renamed, the server goes
     * even if the folder can't be added; the books then stay in that folder, which the exception names.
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
        markKept(renamed, server)
        nameLibraries(renamed, folderNames, server)

        // the rows point at the old place now: they go without their files, which stay where they are
        downloads.values.flatten().forEach { books.save(it.toMetadataOnly()) }
        deleteServer.execute(serverId)
        savedServers.refresh()

        // the kept folder is a folder of libraries, with the server's name and colour (the user, 6 Dec): as when the
        // server's folder is picked in Add, each library's folder in it is a library
        val name = server.name ?: hostOf(server.url)
        val result = runCatching { localLibraries.addKeptGroup(renamed, name, server.colour) }
        result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
        val where = access.displayPath(renamed)
        if (result.getOrNull() !is LocalLibraries.AddResult.GroupAdded) {
            logger.warn(result.exceptionOrNull()) { "Couldn't keep $renamed as a folder of libraries: $result" }
            throw KeepingDownloadsException(notAdded(downloads.keys.map { it.name }, where))
        }
        return Kept(downloads.size, where)
    }
    /**
     * fork (6 Dec): the folder's own file says it was kept, so it is known as kept by that, not only by its name (it
     * still is if renamed), and comes back with the server's name and colour when it is added again.
     */
    private suspend fun markKept(folder: String, server: OfflineMediaServer) {
        runCatching {
            val marker = markers.server(folder)
                ?: ServerSidecar(url = server.url, name = server.name, colour = server.colour)
            markers.writeServer(folder, marker.copy(kept = true))
        }.onFailure { e ->
            if (e is CancellationException) throw e
            // its "(kept)" name still says it
            logger.warn(e) { "Couldn't mark $folder as kept" }
        }
    }

    /**
     * fork (6 Dec): each library's folder in the kept folder says its library's name, so the folder of libraries
     * names its libraries as Komga did. Downloads made before folders had files have none; one there stays as it is.
     */
    private suspend fun nameLibraries(
        kept: String,
        folderNames: Map<OfflineLibrary, String?>,
        server: OfflineMediaServer,
    ) {
        val children = runCatching { withContext(localIoDispatcher) { access.list(kept) } }.getOrElse { e ->
            if (e is CancellationException) throw e
            logger.warn(e) { "Couldn't list $kept to name its libraries" }
            return
        }
        for ((library, folderName) in folderNames) {
            val folder = children.firstOrNull { it.isDirectory && it.name == folderName } ?: continue
            runCatching {
                if (markers.library(folder.key) == null) {
                    val source = SidecarLibrarySource(server.url, library.id.value, server.name, server.colour)
                    markers.writeLibrary(folder.key, LibrarySidecar(name = library.name, komga = source))
                }
            }.onFailure { e ->
                if (e is CancellationException) throw e
                // the library is then named after its folder
                logger.warn(e) { "Couldn't write ${library.name}'s folder file" }
            }
        }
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
        val parent = access.parentOf(serverFolder) ?: return KeptFolders.freeName(name, emptySet())
        val taken = withContext(localIoDispatcher) { access.list(parent) }.map { it.name }.toSet()
        return KeptFolders.freeName(name, taken)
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

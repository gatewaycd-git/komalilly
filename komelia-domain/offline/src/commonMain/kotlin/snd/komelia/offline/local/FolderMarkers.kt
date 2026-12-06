// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

private val logger = KotlinLogging.logger("snd.komelia.offline.local.FolderMarkers")

/**
 * fork (the user, 6 Dec): reads and writes the files that say what a download folder, a server's folder and a
 * library's folder are ([DownloadsSidecar], [ServerSidecar], [LibrarySidecar]), each in that folder's `.komalilly`
 * folder. A file that can't be read counts as no file: the folder is then taken for an ordinary one.
 */
class FolderMarkers(private val access: LocalFolderAccess) {

    suspend fun downloads(folderKey: String): DownloadsSidecar? =
        read(folderKey, LocalSidecars.DOWNLOADS_FILE)?.let(LocalSidecars::parseDownloads)

    suspend fun server(folderKey: String): ServerSidecar? =
        read(folderKey, LocalSidecars.SERVER_FILE)?.let(LocalSidecars::parseServer)

    suspend fun library(folderKey: String): LibrarySidecar? =
        read(folderKey, LocalSidecars.LIBRARY_FILE)?.let(LocalSidecars::parseLibrary)

    suspend fun folder(folderKey: String): FolderSidecar? =
        read(folderKey, LocalSidecars.GROUP_FILE)?.let(LocalSidecars::parseFolder)

    /** What a folder picked to add says it is: Komalilly's download folder, a server's folder or a library's. */
    sealed interface Marked {
        /** The download folder: [servers] are the servers' folders in it (other folders aren't downloads). */
        data class Downloads(val servers: List<ServerFolder>) : Marked

        data class Server(val folder: ServerFolder) : Marked

        /**
         * A library's folder: its name, the server it came from (name and colour then) when it was downloaded, and
         * the colour it was given in the app.
         */
        data class Library(
            val name: String,
            val serverName: String?,
            val serverColour: Long?,
            val colour: Long? = null,
            val downloaded: Boolean = serverName != null,
        ) : Marked

        /** fork (6 Dec): a folder of libraries added before: the name and colour it was given. */
        data class Group(val name: String?, val colour: Long?) : Marked
    }

    /** A server's download folder, as its file has it ([kept]: removed, its downloads kept). */
    data class ServerFolder(val key: String, val name: String, val colour: Long?, val kept: Boolean)

    /** What [folderKey]'s own file says it is; null for an ordinary folder. */
    suspend fun whatIs(folderKey: String): Marked? =
        library(folderKey)?.let {
            Marked.Library(it.name, it.komga?.serverName, it.komga?.serverColour, it.colour, it.komga != null)
        }
            ?: serverFolder(folderKey, folderName = null)?.let { Marked.Server(it) }
            ?: folder(folderKey)?.let { Marked.Group(it.name, it.colour) }
            ?: downloadsIn(folderKey)

    /** The download folder's servers' folders, when [folderKey] is Komalilly's download folder. */
    private suspend fun downloadsIn(folderKey: String): Marked.Downloads? {
        if (downloads(folderKey) == null) return null
        val folders = withContext(localIoDispatcher) { access.list(folderKey) }
            .filter { it.isDirectory && !LocalNames.isHidden(it.name) }
        return Marked.Downloads(folders.mapNotNull { serverFolder(it.key, it.name) })
    }

    /**
     * A server's folder: by its file, or (no file, [folderName] given) by a "(kept)" name, which kept folders had
     * before they got files.
     */
    private suspend fun serverFolder(key: String, folderName: String?): ServerFolder? {
        val marker = server(key)
        return when {
            marker != null -> ServerFolder(key, marker.name ?: hostOf(marker.url), marker.colour, marker.kept)
            folderName != null && KeptFolders.isKept(folderName) ->
                ServerFolder(key, KeptFolders.baseName(folderName), colour = null, kept = true)

            else -> null
        }
    }

    private fun hostOf(url: String) = url.substringAfter("://").substringBefore('/').substringBefore(':')

    suspend fun writeDownloads(folderKey: String) =
        write(folderKey, LocalSidecars.DOWNLOADS_FILE, LocalSidecars.toJson(DownloadsSidecar()))

    suspend fun writeServer(folderKey: String, marker: ServerSidecar) =
        write(folderKey, LocalSidecars.SERVER_FILE, LocalSidecars.toJson(marker))

    suspend fun writeLibrary(folderKey: String, marker: LibrarySidecar) =
        write(folderKey, LocalSidecars.LIBRARY_FILE, LocalSidecars.toJson(marker))

    suspend fun writeFolder(folderKey: String, marker: FolderSidecar) =
        write(folderKey, LocalSidecars.GROUP_FILE, LocalSidecars.toJson(marker))

    private suspend fun read(folderKey: String, name: String): String? = withContext(localIoDispatcher) {
        try {
            val folder = access.childFolder(folderKey, LocalSidecars.FOLDER, create = false)
            val file = folder?.let { access.list(it).firstOrNull { entry -> !entry.isDirectory && entry.name == name } }
            file?.let { access.readBytes(it.key).decodeToString() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Couldn't read $name in $folderKey: taken for an ordinary folder" }
            null
        }
    }

    /** Into the folder's .komalilly folder, only when the content differs from what's there. */
    private suspend fun write(folderKey: String, name: String, text: String) = withContext(localIoDispatcher) {
        val bytes = text.encodeToByteArray()
        val folder = access.childFolder(folderKey, LocalSidecars.FOLDER, create = true) ?: return@withContext
        val existing = access.list(folder).firstOrNull { !it.isDirectory && it.name == name }
        val current = existing?.let { runCatching { access.readBytes(it.key) }.getOrNull() }
        if (current?.contentEquals(bytes) != true) access.writeFile(folder, name, bytes)
    }
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import snd.komelia.offline.server.model.OfflineMediaServerId
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.book.repository.OfflineBookMetadataRepository
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.readprogress.OfflineReadProgressRepository
import snd.komelia.offline.series.repository.OfflineSeriesMetadataRepository
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komelia.offline.server.repository.OfflineMediaServerRepository
import snd.komelia.offline.sync.serverDirectoryName
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.user.KomgaUserId
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val logger = KotlinLogging.logger("snd.komelia.offline.local.DownloadSidecars")

/**
 * Writes the same metadata files local libraries use ([LocalSidecars]) next to downloaded Komga books, so a download
 * folder added as a local library (after a reinstall, say) gets Komga's titles, summaries, authors and the reading
 * progress back instead of names made from file names. Every field is written and marked as set, so the files win
 * over the file names; the Komga ids are noted too. Files are only rewritten when their content changes.
 *
 * fork (6 Dec): above the series, the library's, the server's and the download folder's own files too
 * ([FolderMarkers]), so any piece of the download folder added as a local library comes back right.
 */
class DownloadSidecarWriter(
    private val access: LocalFolderAccess,
    private val libraries: OfflineLibraryRepository,
    private val servers: OfflineMediaServerRepository,
    private val books: OfflineBookRepository,
    private val bookMetadata: OfflineBookMetadataRepository,
    private val series: OfflineSeriesRepository,
    private val seriesMetadata: OfflineSeriesMetadataRepository,
    private val progress: OfflineReadProgressRepository,
    /** whose reading progress goes into the files: the account on the book's own server */
    private val userOf: suspend (OfflineMediaServerId) -> KomgaUserId?,
    private val io: CoroutineDispatcher = localIoDispatcher,
) {
    private val mutex = Mutex()
    private val markers = FolderMarkers(access)

    // the folder files written since start-up, by folder and file: a pass over every book writes each once
    private val markersWritten = mutableMapOf<String, String>()

    /**
     * A downloaded book's file, and its series' file. Nothing for local library books or books not downloaded.
     * [justDownloaded]: the folder files above it are checked again too (deleting the last download in a folder
     * removes them along with the folder, so "written since start-up" doesn't mean they are still there).
     */
    suspend fun writeBook(bookId: KomgaBookId, justDownloaded: Boolean = false) = mutex.withLock {
        val book = books.find(bookId) ?: return@withLock
        if (justDownloaded) markersWritten.clear()
        writeBookUnlocked(book)
    }

    /** The series' file, next to its downloaded books. */
    suspend fun writeSeries(seriesId: KomgaSeriesId) = mutex.withLock {
        val downloaded = books.findAll(seriesId).firstOrNull { it.fileDownloaded } ?: return@withLock
        val folder = seriesFolderOf(downloaded) ?: return@withLock
        writeSeriesUnlocked(seriesId, folder)
    }

    /** Every downloaded book: catches up on changes made while the app wasn't watching, and on older downloads. */
    suspend fun writeAll() = mutex.withLock {
        for (library in libraries.findAll()) {
            if (LocalDevice.isLocal(library.mediaServerId)) continue
            for (found in series.findAllByLibraryId(library.id)) {
                books.findAll(found.id).filter { it.fileDownloaded }.forEach { book ->
                    runCatching { writeBookUnlocked(book) }.onFailure { e ->
                        if (e is CancellationException) throw e
                        logger.warn(e) { "Can't write the metadata file of ${book.url}" }
                    }
                }
            }
        }
    }

    private suspend fun writeBookUnlocked(book: OfflineBook) {
        val source = sourceOf(book.libraryId, book.seriesId.value, book.id.value)
        val folder = seriesFolderOf(book)
        if (!book.fileDownloaded || source == null || folder == null) return
        val sidecar = BookSidecar(
            metadata = bookMetadata.find(book.id)?.toSidecar(everything = true),
            progress = accountOf(book.libraryId)?.let { progress.find(book.id, it) }?.toSidecar(),
            komga = source,
        )
        write(folder, LocalSidecars.bookFileName(Path(book.url).name), LocalSidecars.toJson(sidecar))
        writeSeriesUnlocked(book.seriesId, folder)
        // the folder files are a help when the folder is added back: a failure leaves the book's own file written
        runCatching { writeFolderMarkers(book.libraryId, folder) }.onFailure { e ->
            if (e is CancellationException) throw e
            logger.warn(e) { "Can't write the folder files above $folder" }
        }
    }

    /**
     * The library's, the server's and the download folder's files, above [seriesFolder]. The server's and the
     * download folder's only when the folder two levels up is named after the book's server, as downloads are: a
     * download made in another layout gets no file in a folder that isn't what it would say.
     */
    private suspend fun writeFolderMarkers(libraryId: KomgaLibraryId, seriesFolder: String) {
        val library = libraries.find(libraryId) ?: return
        val server = servers.find(library.mediaServerId) ?: return
        val libraryFolder = access.parentOf(seriesFolder) ?: return
        once(libraryFolder, LocalSidecars.LIBRARY_FILE, "${library.name}|${server.name}|${server.colour}") {
            markers.writeLibrary(
                libraryFolder,
                LibrarySidecar(
                    name = library.name,
                    komga = SidecarLibrarySource(server.url, library.id.value, server.name, server.colour),
                ),
            )
        }
        val serverFolder = access.parentOf(libraryFolder) ?: return
        if (folderName(serverFolder) != serverDirectoryName(server.url)) return
        once(serverFolder, LocalSidecars.SERVER_FILE, "${server.url}|${server.name}|${server.colour}") {
            val marker = ServerSidecar(url = server.url, name = server.name, colour = server.colour)
            markers.writeServer(serverFolder, marker)
        }
        val root = access.parentOf(serverFolder) ?: return
        once(root, LocalSidecars.DOWNLOADS_FILE, "") { markers.writeDownloads(root) }
    }

    /** Writes a folder file unless the same [content] was written there since start-up. */
    private suspend fun once(folder: String, file: String, content: String, write: suspend () -> Unit) {
        val key = "$folder/$file"
        if (markersWritten[key] == content) return
        write()
        markersWritten[key] = content
    }

    private fun folderName(key: String) =
        access.comparablePath(key).trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\')

    private suspend fun accountOf(library: KomgaLibraryId): KomgaUserId? =
        libraries.find(library)?.mediaServerId?.let { userOf(it) }

    private suspend fun writeSeriesUnlocked(seriesId: KomgaSeriesId, seriesFolder: String) {
        val found = series.find(seriesId) ?: return
        val source = sourceOf(found.libraryId, seriesId.value, null)
        val metadata = seriesMetadata.find(seriesId)?.toSidecar(everything = true)
        if (source == null || metadata == null) return
        val text = LocalSidecars.toJson(SeriesSidecar(metadata = metadata, komga = source))
        write(seriesFolder, LocalSidecars.SERIES_FILE, text)
    }

    /** Where a Komga library's item came from; null for local libraries (they keep their own files). */
    private suspend fun sourceOf(
        libraryId: KomgaLibraryId,
        seriesId: String,
        bookId: String?,
    ): SidecarKomgaSource? {
        val library = libraries.find(libraryId)?.takeUnless { LocalDevice.isLocal(it.mediaServerId) }
        val server = library?.let { servers.find(it.mediaServerId) }
        return server?.let { SidecarKomgaSource(it.url, libraryId.value, seriesId, bookId) }
    }

    private fun seriesFolderOf(book: OfflineBook): String? =
        if (!isWholePath(book.fileDownloadPath.toString())) null
        else runCatching { access.parentOf(access.locationKey(book.fileDownloadPath)) }.getOrNull()

    /** Into the series' .komalilly folder, only when the content differs from what's there. */
    private suspend fun write(seriesFolder: String, name: String, text: String) = withContext(io) {
        val bytes = text.encodeToByteArray()
        val folder = access.childFolder(seriesFolder, LocalSidecars.FOLDER, create = true) ?: return@withContext
        val existing = access.list(folder).firstOrNull { !it.isDirectory && it.name == name }
        val current = existing?.let { runCatching { access.readBytes(it.key) }.getOrNull() }
        val same = current?.contentEquals(bytes) == true
        if (!same) access.writeFile(folder, name, bytes)
    }
}

/**
 * Keeps downloaded books' metadata files current: after a download, when the app's data or Komga's live events
 * report a change (a few seconds later, so the change has reached the device's copy first, and once per burst),
 * and with a full pass [startupDelay] after start-up for anything changed while the app was closed.
 */
class DownloadSidecarSync(
    private val writer: DownloadSidecarWriter,
    private val scope: CoroutineScope,
    private val settle: Duration = 5.seconds,
    private val startupDelay: Duration = 30.seconds,
) {
    private val waiting = mutableMapOf<Any, Job>()
    private val lock = Mutex()

    fun start(events: List<Flow<KomgaEvent>>, downloaded: Flow<KomgaBookId>) {
        events.forEach { flow ->
            scope.launch {
                flow.collect { event ->
                    when (event) {
                        is KomgaEvent.BookChanged -> later(event.bookId) { writer.writeBook(event.bookId) }
                        is KomgaEvent.ReadProgressChanged -> later(event.bookId) { writer.writeBook(event.bookId) }
                        is KomgaEvent.ReadProgressDeleted -> later(event.bookId) { writer.writeBook(event.bookId) }
                        is KomgaEvent.SeriesChanged -> later(event.seriesId) { writer.writeSeries(event.seriesId) }
                        else -> Unit
                    }
                }
            }
        }
        scope.launch { downloaded.collect { bookId -> safely { writer.writeBook(bookId, justDownloaded = true) } } }
        scope.launch {
            delay(startupDelay)
            safely { writer.writeAll() }
        }
    }

    /** One write per item per burst of changes, [settle] after the last one. */
    private suspend fun later(key: Any, write: suspend () -> Unit) {
        lock.withLock {
            waiting.remove(key)?.cancel()
            waiting[key] = scope.launch {
                delay(settle)
                lock.withLock { waiting.remove(key) }
                safely(write)
            }
        }
    }

    private suspend fun safely(write: suspend () -> Unit) {
        runCatching { write() }.onFailure { e ->
            if (e is CancellationException) throw e
            logger.warn(e) { "Can't write a downloaded book's metadata file" }
        }
    }
}

/**
 * Whether a book's place says where it is. A book that was never downloaded has only its file's name there: files
 * written "beside" it would end up in whatever folder the app was started from.
 */
internal fun isWholePath(place: String): Boolean =
    "://" in place || place.startsWith("/") || place.startsWith("\\\\") || place.drop(1).startsWith(":")

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import snd.komelia.offline.book.repository.OfflineThumbnailBookRepository
import snd.komelia.offline.book.model.OfflineThumbnailBook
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
import snd.komelia.offline.book.repository.OfflineBookMetadataRepository
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.local.repository.LocalLibraryRepository
import snd.komelia.offline.readprogress.OfflineReadProgressRepository
import snd.komelia.offline.series.repository.OfflineSeriesMetadataRepository
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komga.client.book.KomgaBookId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val logger = KotlinLogging.logger("snd.komelia.offline.local.LocalSidecarWriter")

/**
 * Writes a local library's metadata files (see [LocalSidecars]) when its books and series change. Only ever writes
 * inside a series' `.komalilly` folder and Mylar's `series.json`; book files are never touched.
 */
class LocalSidecarWriter(
    private val access: LocalFolderAccess,
    private val localLibraries: LocalLibraryRepository,
    private val books: OfflineBookRepository,
    private val bookMetadata: OfflineBookMetadataRepository,
    private val series: OfflineSeriesRepository,
    private val seriesMetadata: OfflineSeriesMetadataRepository,
    private val progress: OfflineReadProgressRepository,
    /** A book's chosen cover is kept next to it too (Find details); null leaves cover files alone. */
    private val thumbnails: OfflineThumbnailBookRepository? = null,
    private val io: CoroutineDispatcher = localIoDispatcher,
) {
    private val mutex = Mutex()

    /**
     * A book's edited fields and reading progress, to `Series/.komalilly/<book>.json`. Local books are always read as
     * this device's user ([LocalDevice.USER_ID]), whoever is signed in to Komga.
     */
    suspend fun writeBook(bookId: KomgaBookId) = mutex.withLock {
        val book = books.find(bookId) ?: return@withLock
        if (localLibraries.find(book.libraryId) == null) return@withLock
        val seriesFolder = series.find(book.seriesId)?.url ?: return@withLock
        val sidecar = BookSidecar(
            metadata = bookMetadata.find(bookId)?.toSidecar()?.takeIf { it.locked.isNotEmpty() },
            progress = progress.find(bookId, LocalDevice.USER_ID)?.toSidecar(),
            file = book.fileHash.ifBlank { null }?.let {
                SidecarFile(it, book.sizeBytes, book.localFileLastModified.toString())
            },
        )
        val name = access.displayName(book.url) ?: return@withLock
        val fileName = LocalSidecars.bookFileName(name)
        val hasContent = sidecar.metadata != null || sidecar.progress != null || sidecar.file != null
        withContext(io) {
            // nothing edited and nothing read: no file, unless one is there to bring up to date
            if (!hasContent && !exists(seriesFolder, fileName)) return@withContext
            val folder = access.childFolder(seriesFolder, LocalSidecars.FOLDER, create = true) ?: return@withContext
            writeIfDifferent(folder, fileName, LocalSidecars.toJson(sidecar).encodeToByteArray())
        }
        writeBookCover(bookId, seriesFolder, name)
    }

    /**
     * A cover chosen for the book (uploaded, as Find details does) as `<book>.cover.jpg` next to its metadata file,
     * so it comes back after a reinstall; none chosen, any such file goes.
     */
    private suspend fun writeBookCover(bookId: KomgaBookId, seriesFolder: String, bookFile: String) {
        val repository = thumbnails ?: return
        val chosen = repository.findSelectedByBookId(bookId)
            ?.takeIf { it.type == OfflineThumbnailBook.Type.USER_UPLOADED }
            ?.thumbnail
        withContext(io) {
            val folder = access.childFolder(seriesFolder, LocalSidecars.FOLDER, create = chosen != null)
                ?: return@withContext
            val name = chosen?.let { LocalCoverFile.forBook(bookFile, LocalSeriesDetails.imageExtension(it)) }
            val present = access.list(folder).filter { !it.isDirectory }.map { it.name }.toSet()
            LocalCoverFile.allForBook(bookFile).filter { it != name && it in present }
                .forEach { access.deleteFile(folder, it) }
            if (chosen != null && name != null) writeIfDifferent(folder, name, chosen)
        }
    }

    /**
     * fork (11 Dec): leaves a file alone that says the same already. A check of the folders reads files newer than
     * the last one; writing them again each time a change is announced would keep the two going for ever.
     */
    private suspend fun writeIfDifferent(folder: String, name: String, bytes: ByteArray) {
        val present = access.list(folder).firstOrNull { !it.isDirectory && it.name == name }
        val same = present != null && present.size == bytes.size.toLong() &&
            runCatching { access.readBytes(present.key) }.getOrNull()?.contentEquals(bytes) == true
        if (!same) access.writeFile(folder, name, bytes)
    }

    private suspend fun exists(seriesFolder: String, fileName: String): Boolean {
        val folder = access.childFolder(seriesFolder, LocalSidecars.FOLDER, create = false) ?: return false
        return access.list(folder).any { !it.isDirectory && it.name == fileName }
    }

    /** A series' edited fields, to `Series/.komalilly/series.json`, and what Mylar can hold to `Series/series.json`. */
    suspend fun writeSeries(seriesId: KomgaSeriesId) = mutex.withLock {
        val found = series.find(seriesId) ?: return@withLock
        if (localLibraries.find(found.libraryId) == null) return@withLock
        val edits = seriesMetadata.find(seriesId)?.toSidecar() ?: return@withLock
        withContext(io) {
            if (edits.locked.isEmpty() && !exists(found.url, LocalSidecars.SERIES_FILE)) return@withContext
            val folder = access.childFolder(found.url, LocalSidecars.FOLDER, create = true) ?: return@withContext
            val text = LocalSidecars.toJson(SeriesSidecar(metadata = edits))
            writeIfDifferent(folder, LocalSidecars.SERIES_FILE, text.encodeToByteArray())

            writeMylar(found.url, edits)
        }
    }

    /**
     * fork (23 Dec): the edits into Mylar's file. One that is there but can't be read whole (not now, or not as the
     * text it should be) is left as it is: writing it anew would lose what else is in it.
     */
    private suspend fun writeMylar(seriesFolder: String, edits: SeriesSidecarMetadata) {
        val file = access.list(seriesFolder).firstOrNull { !it.isDirectory && it.name == LocalSidecars.MYLAR_FILE }
        val existing = file?.let {
            try {
                access.readBytes(it.key).decodeToString(throwOnInvalidSequence = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn(e) { "Can't read ${it.key}: it stays as it is" }
                return
            }
        }
        val merged = LocalSidecars.mergeMylar(existing, edits) ?: return
        writeIfDifferent(seriesFolder, LocalSidecars.MYLAR_FILE, merged.encodeToByteArray())
    }
}

/**
 * Follows the app's change events and keeps the metadata files current. Edits are written straight away; reading
 * progress at most once per [progressInterval] per book (the last change in a burst is always written), so turning
 * pages quickly doesn't write a file per page.
 */
class LocalSidecarSync(
    private val writer: LocalSidecarWriter,
    private val scope: CoroutineScope,
    private val progressInterval: Duration = 2.seconds,
) {
    private val pending = mutableSetOf<KomgaBookId>()
    private val cooling = mutableMapOf<KomgaBookId, Job>()
    private val lock = Mutex()

    fun start(events: Flow<KomgaEvent>): Job = scope.launch {
        events.collect { event ->
            when (event) {
                is KomgaEvent.ReadProgressChanged -> progressChanged(event.bookId)
                is KomgaEvent.ReadProgressDeleted -> progressChanged(event.bookId)
                is KomgaEvent.BookChanged -> safely { writer.writeBook(event.bookId) }
                is KomgaEvent.SeriesChanged -> safely { writer.writeSeries(event.seriesId) }
                else -> Unit
            }
        }
    }

    private suspend fun progressChanged(bookId: KomgaBookId) {
        val writeNow = lock.withLock {
            if (cooling.containsKey(bookId)) {
                pending += bookId
                false
            } else {
                cooling[bookId] = scope.launch { coolDown(bookId) }
                true
            }
        }
        if (writeNow) safely { writer.writeBook(bookId) }
    }

    private suspend fun coolDown(bookId: KomgaBookId) {
        delay(progressInterval)
        val again = lock.withLock {
            cooling.remove(bookId)
            pending.remove(bookId)
        }
        if (again) progressChanged(bookId)
    }

    private suspend fun safely(write: suspend () -> Unit) {
        runCatching { write() }.onFailure { e ->
            if (e is CancellationException) throw e
            logger.warn(e) { "Can't write a local library metadata file" }
        }
    }
}

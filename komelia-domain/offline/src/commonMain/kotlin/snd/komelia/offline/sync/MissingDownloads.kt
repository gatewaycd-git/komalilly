// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.local.LocalFolderAccess
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * fork (the user, 11 Dec): downloaded books whose file isn't on the device any more: deleted or moved with another
 * app. The bud tells of them, and they can be downloaded again or taken off the list; nothing is done by itself.
 *
 * The folders the downloads are in are listed, one query each, rather than every file asked for. All of them are gone
 * through only every [every], and less often where that takes long; the ones missing are looked for each time.
 */
class MissingDownloads(
    private val downloaded: suspend () -> List<OfflineBook>,
    /** Libraries added from the device: their files are the scanner's to keep up with. */
    private val localLibraries: suspend () -> Set<KomgaLibraryId>,
    private val files: Files,
    /** Takes the download off the list without touching any file. */
    private val forget: suspend (KomgaBookId) -> Unit,
    private val every: Duration = 1.minutes,
    private val time: TimeSource = TimeSource.Monotonic,
) {
    /** What is asked of the storage. */
    interface Files {
        fun keyOf(book: OfflineBook): String
        fun folderOf(key: String): String?

        /** The files directly in [folder]; fails when it can't be read. */
        suspend fun filesIn(folder: String): Set<String>
        suspend fun isFile(key: String): Boolean

        /** fork (23 Dec): gives the copy an ended app left aside its name back (see [putInPlace]); whether it did. */
        suspend fun putBack(key: String): Boolean
    }

    private val mutex = Mutex()
    private var missing: Set<KomgaBookId> = emptySet()
    private var nextFullLook: TimeMark? = null

    /** The downloads that can't be found now. */
    suspend fun look(): List<OfflineBook> = mutex.withLock {
        val local = localLibraries()
        val books = downloaded().filter { it.libraryId !in local }
        val isFullLook = nextFullLook?.hasPassedNow() != false
        val looked = if (isFullLook) books else books.filter { it.id in missing }
        val started = time.markNow()
        val notFound = notFound(looked)
        if (isFullLook) nextFullLook = time.markNow() + maxOf(every, started.elapsedNow() * REST_PER_LOOK)
        missing = notFound.map { it.id }.toSet()
        notFound
    }

    /** Takes those of [books] off the list that still can't be found; one that is back stays a download. */
    suspend fun takeOffTheList(books: List<OfflineBook>) = mutex.withLock {
        for (book in books) if (!files.isFile(files.keyOf(book))) forget(book.id)
    }

    private suspend fun notFound(books: List<OfflineBook>): List<OfflineBook> {
        val byFolder = books.groupBy { files.folderOf(files.keyOf(it)) }
        return byFolder.flatMap { (folder, inIt) ->
            currentCoroutineContext().ensureActive()
            val there = folder?.let { filesIn(it) }.orEmpty()
            inIt.filter { book ->
                val key = files.keyOf(book)
                // not listed: asked for by itself too, in case the folder couldn't be read or names it another way
                key !in there && !files.isFile(key) && !files.putBack(key)
            }
        }
    }

    private suspend fun filesIn(folder: String): Set<String> = try {
        files.filesIn(folder)
    } catch (_: Exception) {
        currentCoroutineContext().ensureActive()
        emptySet()
    }

    private companion object {
        /** A full look is followed by this many times its own length without one. */
        const val REST_PER_LOOK = 50
    }
}

/** The downloads' files through [access]. */
class DownloadFiles(private val access: LocalFolderAccess) : MissingDownloads.Files {
    override fun keyOf(book: OfflineBook) = access.locationKey(book.fileDownloadPath)
    override fun folderOf(key: String) = access.parentOf(key)
    override suspend fun filesIn(folder: String) =
        access.list(folder).filterNot { it.isDirectory }.map { it.key }.toSet()

    override suspend fun isFile(key: String) = access.isFile(key)
    override suspend fun putBack(key: String) = access.putBackDownload(key)
}

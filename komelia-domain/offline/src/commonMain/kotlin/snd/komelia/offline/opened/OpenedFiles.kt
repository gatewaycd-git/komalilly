// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.opened

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.offline.OfflineRepositories
import snd.komelia.offline.local.ArchivePasswords
import snd.komelia.offline.local.LocalBookKind
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.local.LocalEntry
import snd.komelia.offline.local.LocalLibraryScanner
import snd.komelia.offline.local.localIoDispatcher
import snd.komelia.offline.local.model.LocalLibrary
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import kotlin.time.Clock

private val logger = KotlinLogging.logger { }

/** A file another app gave to be read. [fingerprint]: tells files apart by what is in them, whatever their name. */
data class IncomingFile(val file: LocalEntry, val kind: LocalBookKind, val fingerprint: String)

/**
 * Books opened from another app ("Open with"). They are read where they are, and the place in them is remembered, but
 * they belong to no library: they are kept in a database of their own, so that no list, count or scan of the app ever
 * has them, and nothing here can touch what is in the app's libraries. The files are only ever read.
 */
class OpenedFiles(
    private val repositories: OfflineRepositories,
    private val scanner: LocalLibraryScanner,
    private val passwords: ArchivePasswords,
    val bookApi: KomgaBookApi,
    val seriesApi: KomgaSeriesApi,
) {
    private val lock = Mutex()
    private var isLocked = false

    /** Makes a book of it, or finds the one it was the last time. What can't be read is a book that says why. */
    suspend fun open(incoming: IncomingFile): KomgaBookId = lock.withLock {
        val id = KomgaBookId(ID_START + incoming.fingerprint)
        passwords.load()
        // those of an earlier start whose password was only to last until the app was closed
        if (!isLocked) repositories.mediaRepository.lockAgain()
        isLocked = true
        withContext(localIoDispatcher) {
            scanner.readSingle(library(), id, incoming.file, incoming.kind)
        }
        logger.info { "Opened a file from another app: ${incoming.kind}, ${incoming.file.size} bytes" }
        id
    }

    /** As [snd.komelia.offline.local.LocalLibraries.unlock]. */
    suspend fun unlock(bookId: KomgaBookId, password: String, kept: Boolean): Boolean = lock.withLock {
        val book = repositories.bookRepository.get(bookId)
        val kind = checkNotNull(kindOf(bookId)) { "Nothing is known of this file" }
        if (!withContext(localIoDispatcher) { scanner.opensWith(book.url, kind, password) }) return@withLock false
        passwords.remember(password, kept)
        val modified = book.localFileLastModified.toEpochMilliseconds()
        // its title is taken from the file's name, less what is behind the last dot
        val name = "${book.name}.${kind.name.lowercase()}"
        val file = LocalEntry(book.url, name, isDirectory = false, size = book.sizeBytes, lastModified = modified)
        withContext(localIoDispatcher) { scanner.readSingle(library(), bookId, file, kind, again = true) }
        true
    }

    private suspend fun kindOf(bookId: KomgaBookId): LocalBookKind? {
        val type = repositories.mediaRepository.find(bookId)?.mediaType
        return LocalBookKind.entries.firstOrNull { it.mediaType == type }
    }

    private suspend fun library(): LocalLibrary {
        val known = repositories.libraryRepository.find(LIBRARY_ID)
        if (known == null) {
            repositories.libraryRepository.save(LocalDevice.newLibrary("Opened files", "opened").copy(id = LIBRARY_ID))
        }
        return LocalLibrary(libraryId = LIBRARY_ID, folder = "opened", addedDate = Clock.System.now())
    }

    companion object {
        private const val ID_START = "opened-"
        val LIBRARY_ID = KomgaLibraryId("opened-files")

        /** Whether this is one of those: its id says so, without a look into any database. */
        fun isOne(bookId: KomgaBookId): Boolean = bookId.value.startsWith(ID_START)
        fun isOne(seriesId: KomgaSeriesId): Boolean = seriesId.value.startsWith(ID_START)
    }
}

/** Sets the opened files up when the first one is: most people never open any, and theirs is a database of its own. */
class OpenedFilesSource(private val create: suspend () -> OpenedFiles) {
    private val lock = Mutex()
    private var made: OpenedFiles? = null

    suspend fun get(): OpenedFiles = lock.withLock { made ?: create().also { made = it } }
}

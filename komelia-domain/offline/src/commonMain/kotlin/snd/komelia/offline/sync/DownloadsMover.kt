// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import snd.komga.client.book.KomgaBookId
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import snd.komelia.offline.local.KeptLibraries
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.local.LocalFolderAccess
import snd.komelia.offline.local.LocalFolderGuard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.flowOf
import kotlinx.io.RawSource
import kotlinx.io.buffered
import kotlinx.io.files.Path
import snd.komelia.offline.book.actions.BookDeleteFilesAction
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komelia.offline.server.repository.OfflineMediaServerRepository

private val logger = KotlinLogging.logger("snd.komelia.offline.sync.DownloadsMover")

/**
 * Moves downloaded books to a new storage location, into the same server / library / series folders a download
 * would use there. Each book is copied, committed, saved with its new path, and only then removed from the old
 * place, so a failure leaves that book readable where it was.
 *
 * fork (6 Dec): then the removed servers' downloads kept as local libraries ([KeptLibraries]) move too: they are
 * still part of the downloads, and in the app's own storage would go with the app.
 */
class DownloadsMover(
    private val libraryRepository: OfflineLibraryRepository,
    private val seriesRepository: OfflineSeriesRepository,
    private val bookRepository: OfflineBookRepository,
    private val mediaServerRepository: OfflineMediaServerRepository,
    /** app-wide: a move keeps going when the settings page is left */
    private val scope: CoroutineScope,
    /** fork: after each book is moved (writes its metadata files in the new place) */
    private val onMoved: suspend (KomgaBookId) -> Unit = {},
    /** fork (6 Dec): the kept libraries in the old location, moved after the books */
    private val keptLibraries: KeptLibraries? = null,
    /** fork (11 Dec): where a key really is (on Android one folder can have two keys) */
    private val placeOf: (String) -> String = LocalFolderAccess()::comparablePath,
) {
    /**
     * [keptMoved]/[keptFailed]: kept libraries' folders moved, or left in the old location. [oldLeft]: books that were
     * moved, but whose old copy couldn't be deleted (fork, 23 Dec: only the log said so).
     */
    data class Result(
        val moved: Int, val failed: Int, val keptMoved: Int = 0, val keptFailed: Int = 0, val oldLeft: Int = 0,
    )

    /** How far a move has got: [done] of [total]; [failed] books stayed in the old location. Null before any move. */
    data class Progress(
        val done: Int,
        val total: Int,
        val finished: Boolean,
        val failed: Int = 0,
        val keptMoved: Int = 0,
        val keptFailed: Int = 0,
        val oldLeft: Int = 0,
    )

    private val mutableProgress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = mutableProgress

    private var job: Job? = null

    /**
     * Starts moving everything downloaded from [from] to [to] in the background. One move at a time: when the location
     * is changed again during one, the books are moved on after it.
     */
    fun start(from: PlatformFile, to: PlatformFile) {
        val before = job?.takeIf { it.isActive }
        if (before == null) mutableProgress.value = Progress(0, 0, finished = false)
        job = scope.launch {
            before?.join()
            val result = runCatching {
                moveAll(from, to) { done, total -> mutableProgress.value = Progress(done, total, finished = false) }
            }.getOrElse {
                logger.warn(it) { "Moving downloads failed" }
                Result(0, mutableProgress.value?.total ?: 0)
            }
            mutableProgress.value = Progress(
                result.moved, result.moved + result.failed, true, result.failed, result.keptMoved, result.keptFailed,
                result.oldLeft,
            )
        }
    }

    // fork: split into booksToMove / moveOne (was one long function; same steps)
    suspend fun moveAll(
        from: PlatformFile,
        to: PlatformFile,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Result {
        val oldFiles = BookDeleteFilesAction(flowOf(from))
        val work = booksToMove(to.locationKey())

        var moved = 0
        var failed = 0
        var oldLeft = 0
        onProgress(0, work.size)
        for (item in work) {
            when (moveOne(item, to, oldFiles)) {
                Moved.YES -> moved++
                Moved.OLD_COPY_LEFT -> { moved++; oldLeft++ }
                Moved.NO -> failed++
            }
            onProgress(moved + failed, work.size)
        }
        val kept = keptLibraries?.let { kept ->
            runCatching { kept.moveAll(from, to) }.getOrElse { e ->
                currentCoroutineContext().ensureActive()
                logger.warn(e) { "Moving the kept libraries failed: they stay where they are" }
                KeptLibraries.Result(0, 1)
            }
        }
        return Result(moved, failed, kept?.moved ?: 0, kept?.failed ?: 0, oldLeft)
    }

    private enum class Moved { YES, OLD_COPY_LEFT, NO }

    /** A downloaded book to move, and the folders it goes into in the new place. */
    private class MoveItem(
        val book: OfflineBook,
        val serverFolder: String,
        val libraryFolder: String,
        val seriesFolder: String,
    )

    /** Everything downloaded that isn't in the new place yet. */
    private suspend fun booksToMove(destinationKey: String): List<MoveItem> = buildList {
        for (library in libraryRepository.findAll()) {
            // local libraries are read in place: their files are never moved
            if (LocalDevice.isLocal(library.mediaServerId)) continue
            val server = mediaServerRepository.find(library.mediaServerId) ?: continue
            for (series in seriesRepository.findAllByLibraryId(library.id)) {
                for (book in bookRepository.findAll(series.id)) {
                    if (!book.fileDownloaded || book.deleted) continue
                    // already there: inside the new folder itself, not merely a folder whose name starts the same
                    // ("Komelia2" isn't inside "Komelia"; such books were skipped and never moved)
                    if (LocalFolderGuard.isInside(book.fileDownloadPath.locationKey(), destinationKey)) continue
                    add(
                        MoveItem(
                            book = book,
                            serverFolder = serverDirectoryName(server.url),
                            libraryFolder = uniqueDirectoryName(library.name, library.id.value),
                            seriesFolder = uniqueDirectoryName(series.name, series.id.value),
                        )
                    )
                }
            }
        }
    }

    /** When it can't be told, they count as the same: an old copy left behind is better than a book lost. */
    private fun isSamePlace(old: PlatformFile, new: PlatformFile): Boolean =
        runCatching { placeOf(old.locationKey()) == placeOf(new.locationKey()) }.getOrDefault(true)

    /** Copies one book into [to], points the book at the copy and removes the old file. */
    private suspend fun moveOne(item: MoveItem, to: PlatformFile, oldFiles: BookDeleteFilesAction): Moved {
        val book = item.book
        val target = runCatching {
            // the same safe name a download gets (upstream #113)
            val fileName = safeFileName(Path(book.url).name)
            prepareOutput(to, item.serverFolder, item.libraryFolder, item.seriesFolder, fileName)
        }.getOrElse {
            logger.warn(it) { "Can't prepare ${book.url} in the new location" }
            return Moved.NO
        }
        val newFile: PlatformFile
        try {
            book.fileDownloadPath.openForReading().buffered().use { source -> source.transferTo(target.sink) }
            target.sink.close()
            newFile = target.commit()
            bookRepository.save(book.copy(fileDownloadPath = newFile))
        } catch (e: Exception) {
            // cancelled (e.g. the app closing) is not a failed book: stop moving
            currentCoroutineContext().ensureActive()
            logger.warn(e) { "Can't move ${book.url}" }
            runCatching { target.sink.close() }
            runCatching { target.discard() }
            return Moved.NO
        }
        // the "new" place is the old one under its other address: the book was written over itself, and removing the
        // old copy would remove the only one
        var isOldLeft = false
        if (isSamePlace(book.fileDownloadPath, newFile)) logger.info { "${book.url} was already in the new location" }
        else runCatching { oldFiles.execute(book.fileDownloadPath) }.onFailure {
            currentCoroutineContext().ensureActive()
            logger.warn(it) { "Moved ${book.url}, but the old copy couldn't be removed" }
            isOldLeft = true
        }
        runCatching { onMoved(book.id) }
            .onFailure { logger.warn(it) { "Moved ${book.url}, but its metadata file couldn't be written" } }
        return if (isOldLeft) Moved.OLD_COPY_LEFT else Moved.YES
    }
}

/** A downloaded file's bytes as a stream (Android and desktop; the web build has no downloads). */
internal expect fun PlatformFile.openForReading(): RawSource

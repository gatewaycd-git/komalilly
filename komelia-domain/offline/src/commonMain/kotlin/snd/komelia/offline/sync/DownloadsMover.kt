// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import snd.komga.client.book.KomgaBookId
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import snd.komelia.offline.local.LocalDevice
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
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komelia.offline.server.repository.OfflineMediaServerRepository

private val logger = KotlinLogging.logger { }

/**
 * Moves downloaded books to a new storage location, into the same server / library / series folders a download
 * would use there. Each book is copied, committed, saved with its new path, and only then removed from the old
 * place, so a failure leaves that book readable where it was.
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
) {
    data class Result(val moved: Int, val failed: Int)

    /** How far a move has got: [done] of [total]; [failed] books stayed in the old location. Null before any move. */
    data class Progress(val done: Int, val total: Int, val finished: Boolean, val failed: Int = 0)

    private val mutableProgress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = mutableProgress

    private var job: Job? = null

    /** Starts moving everything downloaded from [from] to [to] in the background (one move at a time). */
    fun start(from: PlatformFile, to: PlatformFile) {
        if (job?.isActive == true) return
        mutableProgress.value = Progress(0, 0, finished = false)
        job = scope.launch {
            val result = runCatching {
                moveAll(from, to) { done, total -> mutableProgress.value = Progress(done, total, finished = false) }
            }.getOrElse {
                logger.warn(it) { "Moving downloads failed" }
                Result(0, mutableProgress.value?.total ?: 0)
            }
            mutableProgress.value = Progress(result.moved, result.moved + result.failed, true, result.failed)
        }
    }

    suspend fun moveAll(
        from: PlatformFile,
        to: PlatformFile,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Result {
        val destinationKey = to.locationKey()
        val oldFiles = BookDeleteFilesAction(flowOf(from))

        // everything downloaded that isn't in the new place yet
        val work = buildList {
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
                        val libraryFolder = uniqueDirectoryName(library.name, library.id.value)
                        val seriesFolder = uniqueDirectoryName(series.name, series.id.value)
                        add(Triple(serverDirectoryName(server.url), libraryFolder to seriesFolder, book))
                    }
                }
            }
        }

        var moved = 0
        var failed = 0
        onProgress(0, work.size)
        for ((serverName, folders, book) in work) {
            val (libraryName, seriesName) = folders
            val target = runCatching {
                // the same safe name a download gets (upstream #113)
                prepareOutput(to, serverName, libraryName, seriesName, safeFileName(Path(book.url).name))
            }.getOrElse {
                logger.warn(it) { "Can't prepare ${book.url} in the new location" }
                failed++
                onProgress(moved + failed, work.size)
                continue
            }
            try {
                book.fileDownloadPath.openForReading().buffered().use { source -> source.transferTo(target.sink) }
                target.sink.close()
                val newFile = target.commit()
                bookRepository.save(book.copy(fileDownloadPath = newFile))
                runCatching { oldFiles.execute(book.fileDownloadPath) }
                    .onFailure { logger.warn(it) { "Moved ${book.url}, but the old copy couldn't be removed" } }
                runCatching { onMoved(book.id) }
                    .onFailure { logger.warn(it) { "Moved ${book.url}, but its metadata file couldn't be written" } }
                moved++
            } catch (e: Exception) {
                // cancelled (e.g. the app closing) is not a failed book: stop moving
                currentCoroutineContext().ensureActive()
                logger.warn(e) { "Can't move ${book.url}" }
                runCatching { target.sink.close() }
                runCatching { target.discard() }
                failed++
            }
            onProgress(moved + failed, work.size)
        }
        return Result(moved, failed)
    }
}

/** A downloaded file's bytes as a stream (Android and desktop; the web build has no downloads). */
internal expect fun PlatformFile.openForReading(): RawSource

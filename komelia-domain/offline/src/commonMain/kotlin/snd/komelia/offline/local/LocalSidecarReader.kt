// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.book.model.OfflineThumbnailBook
import snd.komelia.offline.book.repository.OfflineBookMetadataRepository
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.book.repository.OfflineThumbnailBookRepository
import snd.komelia.offline.readprogress.OfflineReadProgress
import snd.komelia.offline.readprogress.OfflineReadProgressRepository
import snd.komelia.offline.series.model.OfflineSeries
import snd.komelia.offline.series.model.OfflineThumbnailSeries
import snd.komelia.offline.series.repository.OfflineSeriesMetadataRepository
import snd.komelia.offline.series.repository.OfflineThumbnailSeriesRepository
import snd.komga.client.common.KomgaThumbnailId
import snd.komga.client.series.KomgaSeriesId
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private val logger = KotlinLogging.logger("snd.komelia.offline.local.LocalSidecarReader")

/**
 * The part of a local library's scan that takes saved details back in: edits, reading places and covers the app (or
 * another program) wrote beside the books. Reads only; [LocalSidecars] has the files' form.
 */
internal class LocalSidecarReader(
    private val access: LocalFolderAccess,
    private val bookRepository: OfflineBookRepository,
    private val bookMetadataRepository: OfflineBookMetadataRepository,
    private val thumbnailRepository: OfflineThumbnailBookRepository,
    private val seriesMetadataRepository: OfflineSeriesMetadataRepository,
    private val seriesThumbnails: OfflineThumbnailSeriesRepository?,
    private val readProgressRepository: OfflineReadProgressRepository,
    private val clock: Clock,
    private val listFolder: suspend (String) -> List<LocalEntry>,
) {
    /** Metadata files taken in already (key to date): the app's own writes are newer than the scan before them. */
    private val takenIn = mutableMapOf<String, Long>()

    /**
     * Applies the series' metadata files (see [LocalSidecars]) when they're new to this scan or changed since the
     * last one: edited fields and reading progress come back after a reinstall or from another program. Whether
     * anything shown is different for it.
     */
    suspend fun apply(
        seriesId: KomgaSeriesId,
        existingSeries: OfflineSeries?,
        booksBefore: Map<String, OfflineBook>,
        children: List<LocalEntry>,
        bookFiles: List<LocalEntry>,
    ): Boolean {
        val sidecarFolder = children.firstOrNull { it.isDirectory && it.name == LocalSidecars.FOLDER }
        val sidecars = sidecarFolder?.let { sidecarsIn(it) }.orEmpty().associateBy { it.name }
        val seriesChanged = applySeriesSidecar(seriesId, existingSeries, children, sidecars)
        val cover = sidecars.values.firstOrNull { !it.isDirectory && LocalCoverFile.isCover(it.name) }
        val coverChanged = cover != null && restoreCover(seriesId, cover)
        val booksChanged = sidecars.isNotEmpty() && applyToBooks(seriesId, booksBefore, bookFiles, sidecars)
        return seriesChanged || coverChanged || booksChanged
    }

    private suspend fun applyToBooks(
        seriesId: KomgaSeriesId,
        booksBefore: Map<String, OfflineBook>,
        bookFiles: List<LocalEntry>,
        sidecars: Map<String, LocalEntry>,
    ): Boolean {
        val booksNow = bookRepository.findAll(seriesId).associateBy { it.url }
        var changed = false
        for (file in bookFiles) {
            val book = booksNow[file.key] ?: continue
            val details = sidecars[LocalSidecars.bookFileName(file.name)]
            if (details != null && applyBookSidecar(book, booksBefore[file.key], details)) changed = true
        }
        for (file in bookFiles) {
            val book = booksNow[file.key] ?: continue
            val cover = LocalCoverFile.allForBook(file.name).firstNotNullOfOrNull { sidecars[it] }
            if (cover != null && restoreBookCover(book, cover)) changed = true
        }
        return changed
    }

    /** The metadata files; none when their folder can't be read: the books are listed all the same. */
    private suspend fun sidecarsIn(folder: LocalEntry): List<LocalEntry> = try {
        listFolder(folder.key)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.warn(e) { "Can't read ${folder.key}; the series is kept without its saved details" }
        emptyList()
    }

    /** A book cover saved next to the book (Find details) that the app doesn't have (a reinstall) is shown again. */
    private suspend fun restoreBookCover(book: OfflineBook, file: LocalEntry): Boolean {
        val uploaded =
            thumbnailRepository.findAllByBookIdAndType(book.id, listOf(OfflineThumbnailBook.Type.USER_UPLOADED))
        if (uploaded.isNotEmpty()) return false
        val bytes = runCatching { access.readBytes(file.key) }
            .onFailure { logger.warn(it) { "Can't read ${file.name}" } }
            .getOrNull() ?: return false
        val thumbnail = OfflineThumbnailBook(
            id = KomgaThumbnailId(newId()),
            bookId = book.id,
            type = OfflineThumbnailBook.Type.USER_UPLOADED,
            selected = true,
            mediaType = "image/" + LocalSeriesDetails.imageExtension(bytes).replace("jpg", "jpeg"),
            fileSize = bytes.size.toLong(),
            width = 0,
            height = 0,
            url = null,
            thumbnail = bytes,
        )
        thumbnailRepository.save(thumbnail)
        thumbnailRepository.markSelected(thumbnail)
        return true
    }

    private suspend fun applySeriesSidecar(
        seriesId: KomgaSeriesId,
        existingSeries: OfflineSeries?,
        children: List<LocalEntry>,
        sidecars: Map<String, LocalEntry>,
    ): Boolean {
        val files = listOfNotNull(
            sidecars[LocalSidecars.SERIES_FILE],
            children.firstOrNull { !it.isDirectory && it.name == LocalSidecars.MYLAR_FILE },
        )
        if (files.none { isNew(it, existingSeries?.lastModified) }) return false
        // read in this order: the app's own file knows more than Mylar's
        val found = files.firstNotNullOfOrNull { file ->
            val text = readText(file)
            val read = if (file.name == LocalSidecars.SERIES_FILE && file === sidecars[LocalSidecars.SERIES_FILE]) {
                text?.let { LocalSidecars.parseSeries(it)?.metadata }
            } else text?.let { LocalSidecars.parseMylar(it) }
            read?.let { file to it }
        } ?: return false
        if (!isNew(found.first, existingSeries?.lastModified)) return false
        files.forEach { takenIn[it.key] = it.lastModified }
        val metadata = seriesMetadataRepository.find(seriesId) ?: return false
        val changed = metadata.withSidecar(found.second)
        if (changed == metadata) return false
        seriesMetadataRepository.save(changed)
        return true
    }

    /** A saved cover the app doesn't have (a reinstall, or another device's save) becomes the series' cover. */
    private suspend fun restoreCover(seriesId: KomgaSeriesId, file: LocalEntry): Boolean {
        val repository = seriesThumbnails ?: return false
        val uploaded = repository.findAllBySeriesIdAndType(seriesId, OfflineThumbnailSeries.Type.USER_UPLOADED)
        if (uploaded.isNotEmpty()) return false
        val bytes = runCatching { access.readBytes(file.key) }
            .onFailure { logger.warn(it) { "Can't read ${file.name}" } }
            .getOrNull() ?: return false
        val thumbnail = OfflineThumbnailSeries(
            id = KomgaThumbnailId(newId()),
            seriesId = seriesId,
            type = OfflineThumbnailSeries.Type.USER_UPLOADED,
            selected = true,
            mediaType = "image/" + LocalSeriesDetails.imageExtension(bytes).replace("jpg", "jpeg"),
            fileSize = bytes.size.toLong(),
            width = 0,
            height = 0,
            url = null,
            thumbnail = bytes,
        )
        repository.save(thumbnail)
        repository.markSelected(thumbnail)
        return true
    }

    /** Applied when the book was (re)read in this scan or its file changed since the last scan. */
    private suspend fun applyBookSidecar(book: OfflineBook, before: OfflineBook?, file: LocalEntry): Boolean {
        val rescanned = before == null || book.lastModified != before.lastModified
        if (!rescanned && !isNew(file, before?.lastModified)) return false
        val sidecar = readText(file)?.let { LocalSidecars.parseBook(it) } ?: return false
        takenIn[file.key] = file.lastModified
        var changed = false
        sidecar.metadata?.let { edits ->
            val metadata = bookMetadataRepository.find(book.id) ?: return@let
            val edited = metadata.withSidecar(edits)
            if (edited != metadata) {
                bookMetadataRepository.save(edited)
                changed = true
            }
        }
        val fileTime = file.lastModified.toInstantOr(clock.now())
        sidecar.progress?.let { if (restoreProgress(book, it.toReadProgress(book.id, fileTime))) changed = true }
        sidecar.file?.let { restoreFingerprint(book, it) }
        return changed
    }

    /** A fingerprint saved for this very file (same size and date, to the second) needn't be worked out again. */
    private suspend fun restoreFingerprint(book: OfflineBook, saved: SidecarFile) {
        if (book.fileHash.isNotBlank() || saved.size != book.sizeBytes) return
        val savedTime = runCatching { Instant.parse(saved.modified) }.getOrNull() ?: return
        if (savedTime.epochSeconds != book.localFileLastModified.epochSeconds) return
        bookRepository.save(book.copy(fileHash = saved.sha256))
    }

    /** The newer of the file's progress and the database's wins. */
    private suspend fun restoreProgress(book: OfflineBook, restored: OfflineReadProgress): Boolean {
        val current = readProgressRepository.find(book.id, LocalDevice.USER_ID)
        if (current != null && current.lastModifiedDate >= restored.lastModifiedDate) return false
        readProgressRepository.save(restored)
        return current?.page != restored.page || current.completed != restored.completed
    }

    /** Changed since the series or book was last saved, and not taken in since. */
    private fun isNew(file: LocalEntry, than: Instant?): Boolean =
        than == null || (file.lastModified > than.toEpochMilliseconds() && takenIn[file.key] != file.lastModified)

    private fun readText(file: LocalEntry): String? =
        runCatching { access.readBytes(file.key).decodeToString() }
            .onFailure { logger.warn(it) { "Can't read ${file.name}" } }
            .getOrNull()
}

/** A file's time from storage; [fallback] when storage has none (0). */
internal fun Long.toInstantOr(fallback: Instant): Instant =
    if (this > 0) Instant.fromEpochMilliseconds(this) else fallback

@OptIn(ExperimentalUuidApi::class)
internal fun newId(): String = Uuid.random().toHexDashString()

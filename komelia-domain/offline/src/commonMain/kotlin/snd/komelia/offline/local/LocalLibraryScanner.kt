// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import snd.komelia.db.TransactionTemplate
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.book.model.OfflineBookMetadata
import snd.komelia.offline.book.model.OfflineThumbnailBook
import snd.komelia.offline.book.repository.OfflineBookMetadataRepository
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.book.repository.OfflineThumbnailBookRepository
import snd.komelia.offline.local.model.LocalLibrary
import snd.komelia.offline.media.model.OfflineBookPage
import snd.komelia.offline.media.model.OfflineMedia
import snd.komelia.offline.media.repository.OfflineMediaRepository
import snd.komelia.offline.mediacontainer.PdfExtractor
import snd.komelia.offline.readprogress.OfflineReadProgress
import snd.komelia.offline.readprogress.OfflineReadProgressRepository
import snd.komelia.offline.series.model.OfflineBookMetadataAggregation
import snd.komelia.offline.series.model.OfflineSeries
import snd.komelia.offline.series.model.OfflineSeriesMetadata
import snd.komelia.offline.series.repository.OfflineSeriesMetadataRepository
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komelia.offline.book.repository.OfflineBookMetadataAggregationRepository
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaMediaStatus
import snd.komga.client.book.MediaProfile
import snd.komga.client.common.KomgaAuthor
import snd.komelia.offline.series.model.OfflineThumbnailSeries
import snd.komelia.offline.series.repository.OfflineThumbnailSeriesRepository
import snd.komga.client.common.KomgaThumbnailId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesStatus
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private val logger = KotlinLogging.logger("snd.komelia.offline.local.LocalLibraryScanner")

/**
 * Reads a local library folder into the offline database. The layout is fixed: each folder directly inside the
 * library is a series, each book file directly inside a series folder is a book. Book files lying in the library
 * folder itself make one more series named after the library (as Komga does); images there, deeper folders and hidden
 * entries are ignored.
 *
 * Rescans are incremental: a book whose file has the same size and last-modified time is left alone, a changed file
 * is read again (keeping fields the user edited), a file that is gone marks its book deleted ("unavailable"), and a
 * file that comes back is restored. Series and books are matched by their location key, so ids never change.
 * Nothing on disk is ever written by the scanner.
 */
class LocalLibraryScanner(
    private val access: LocalFolderAccess,
    private val archives: LocalArchiveReader,
    private val pdf: PdfExtractor?,
    private val covers: LocalCoverMaker?,
    private val seriesRepository: OfflineSeriesRepository,
    private val seriesMetadataRepository: OfflineSeriesMetadataRepository,
    private val aggregationRepository: OfflineBookMetadataAggregationRepository,
    private val bookRepository: OfflineBookRepository,
    private val bookMetadataRepository: OfflineBookMetadataRepository,
    private val mediaRepository: OfflineMediaRepository,
    private val thumbnailRepository: OfflineThumbnailBookRepository,
    /** Reading progress restored from metadata files is saved for [LocalDevice.USER_ID]. */
    private val readProgressRepository: OfflineReadProgressRepository,
    /** Recomputes a series' authors, tags and summary from its books (the offline task does this for downloads). */
    private val aggregateSeries: suspend (KomgaSeriesId) -> Unit,
    private val clock: Clock = Clock.System,
    /**
     * Writes a series, or a book, with its details in one go. Written in separate steps, a list read in between (Home
     * loading while the first scan runs) found a book without its details and failed ("Attempt to invoke ...
     * floatValue() on a null object", its number for sorting missing).
     */
    private val transactionTemplate: TransactionTemplate = TransactionTemplate.NONE,
    /** Where a cover saved by Find details (`.komalilly/cover.*`) is taken back in after a reinstall. */
    private val seriesThumbnails: OfflineThumbnailSeriesRepository? = null,
) {
    data class Result(
        val series: Int = 0,
        val booksAdded: Int = 0,
        val booksUpdated: Int = 0,
        val booksUnchanged: Int = 0,
        val booksMissing: Int = 0,
        val booksFailed: Int = 0,
    )

    /**
     * [libraryName] names the series of book files lying in the library folder itself (the folder's own name when
     * not given). [onProgress] gets (series done, series total) as the scan goes.
     */
    suspend fun scan(
        library: LocalLibrary,
        libraryName: String? = null,
        onProgress: suspend (Int, Int) -> Unit = { _, _ -> },
    ): Result {
        val now = clock.now()
        val existingSeries = seriesRepository.findAllByLibraryId(library.libraryId).associateBy { it.url }
        val children = access.list(library.folder).filterNot { LocalNames.isHidden(it.name) }
        // fork: the loose-books library of a folder of libraries: its folders are libraries of their own
        val seriesFolders = if (library.rootFilesOnly) emptyList()
        else children.filter { it.isDirectory }.sortedWith(compareBy(NaturalOrder) { it.name })
        val rootSeries = rootSeriesEntry(library, libraryName, children)
        val all = listOfNotNull(rootSeries) + seriesFolders

        var result = Result(series = all.size)
        val seen = mutableSetOf<String>()
        onProgress(0, all.size)
        all.forEachIndexed { index, folder ->
            seen += folder.key
            val isRoot = folder === rootSeries
            result = result + scanSeries(library, folder, existingSeries[folder.key], now, isRoot)
            onProgress(index + 1, all.size)
        }
        // series folders that are gone: their books become unavailable, nothing is deleted
        for (gone in existingSeries.values.filter { it.url !in seen && !it.deleted }) {
            val books = bookRepository.findAll(gone.id).filterNot { it.deleted }
            books.forEach { bookRepository.save(it.copy(deleted = true, lastModified = now)) }
            seriesRepository.save(gone.copy(deleted = true, lastModified = now))
            result = result.copy(booksMissing = result.booksMissing + books.size)
        }
        return result
    }

    /** The library folder as a series when book files lie in it directly; its name is the library's. */
    private suspend fun rootSeriesEntry(
        library: LocalLibrary,
        libraryName: String?,
        children: List<LocalEntry>,
    ): LocalEntry? {
        val hasBooks = children.any { !it.isDirectory && LocalNames.bookKind(it.name) != null }
        val name = if (hasBooks) libraryName?.ifBlank { null } ?: access.displayName(library.folder) else null
        return name?.let { LocalEntry(library.folder, it, isDirectory = true, size = 0, lastModified = 0) }
    }

    /** [isRoot]: the library folder itself, whose folders are series of their own rather than image books. */
    private suspend fun scanSeries(
        library: LocalLibrary,
        folder: LocalEntry,
        existing: OfflineSeries?,
        now: Instant,
        isRoot: Boolean = false,
    ): Result {
        val children = access.list(folder.key)
        val files = bookCandidates(children.filterNot { LocalNames.isHidden(it.name) || (isRoot && it.isDirectory) })

        val seriesId = existing?.id ?: KomgaSeriesId(newId())
        val series = OfflineSeries(
            id = seriesId,
            libraryId = library.libraryId,
            name = if (isRoot) folder.name else LocalNames.seriesName(folder.name),
            url = folder.key,
            oneshot = false,
            bookCount = files.size,
            deleted = false,
            created = existing?.created ?: now,
            lastModified = now,
            fileLastModified = folder.lastModified.toInstantOr(now),
        )
        transactionTemplate.execute {
            seriesRepository.save(series)
            val metadata = seriesMetadataRepository.find(seriesId)
            if (metadata == null) {
                seriesMetadataRepository.save(newSeriesMetadata(seriesId, series.name))
                aggregationRepository.save(OfflineBookMetadataAggregation(seriesId = seriesId))
            } else if (isRoot && !metadata.titleLock && metadata.title != series.name) {
                // the library was renamed
                seriesMetadataRepository.save(metadata.copy(title = series.name, titleSort = series.name))
            }
        }

        val existingBooks = bookRepository.findAll(seriesId).associateBy { it.url }
        var result = Result()
        files.forEachIndexed { index, file ->
            result = result + scanBook(library, series, file, index + 1, existingBooks[file.entry.key], now)
        }
        val keys = files.map { it.entry.key }.toSet()
        for (gone in existingBooks.values.filter { it.url !in keys && !it.deleted }) {
            bookRepository.save(gone.copy(deleted = true, lastModified = now))
            result = result.copy(booksMissing = result.booksMissing + 1)
        }
        applySidecars(seriesId, existing, existingBooks, children, files)
        if (result.booksAdded + result.booksUpdated + result.booksMissing > 0) aggregateSeries(seriesId)
        return result
    }

    /**
     * Applies the series' metadata files (see [LocalSidecars]) when they're new to this scan or changed since the
     * last one: edited fields and reading progress come back after a reinstall or from another program.
     */
    private suspend fun applySidecars(
        seriesId: KomgaSeriesId,
        existingSeries: OfflineSeries?,
        booksBefore: Map<String, OfflineBook>,
        children: List<LocalEntry>,
        candidates: List<Candidate>,
    ) {
        val sidecarFolder = children.firstOrNull { it.isDirectory && it.name == LocalSidecars.FOLDER }
        val sidecars = sidecarFolder?.let { access.list(it.key) }.orEmpty().associateBy { it.name }
        applySeriesSidecar(seriesId, existingSeries, children, sidecars)
        sidecars.values.firstOrNull { !it.isDirectory && LocalCoverFile.isCover(it.name) }
            ?.let { restoreCover(seriesId, it) }
        if (sidecars.isEmpty()) return

        val booksNow = bookRepository.findAll(seriesId).associateBy { it.url }
        candidates
            .mapNotNull { c -> sidecars[LocalSidecars.bookFileName(c.entry.name)]?.let { c.entry.key to it } }
            .forEach { (key, file) -> booksNow[key]?.let { applyBookSidecar(it, booksBefore[key], file) } }
        for (c in candidates) {
            val cover = LocalCoverFile.allForBook(c.entry.name).firstNotNullOfOrNull { sidecars[it] } ?: continue
            booksNow[c.entry.key]?.let { restoreBookCover(it, cover) }
        }
    }

    /** A book cover saved next to the book (Find details) that the app doesn't have (a reinstall) is shown again. */
    private suspend fun restoreBookCover(book: OfflineBook, file: LocalEntry) {
        val uploaded =
            thumbnailRepository.findAllByBookIdAndType(book.id, listOf(OfflineThumbnailBook.Type.USER_UPLOADED))
        if (uploaded.isNotEmpty()) return
        val bytes = runCatching { access.readBytes(file.key) }
            .onFailure { logger.warn(it) { "Can't read ${file.name}" } }
            .getOrNull() ?: return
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
    }

    private suspend fun applySeriesSidecar(
        seriesId: KomgaSeriesId,
        existingSeries: OfflineSeries?,
        children: List<LocalEntry>,
        sidecars: Map<String, LocalEntry>,
    ) {
        val ours = sidecars[LocalSidecars.SERIES_FILE]
            ?.let { file -> readText(file)?.let { LocalSidecars.parseSeries(it)?.metadata }?.let { file to it } }
        val found = ours ?: children.firstOrNull { !it.isDirectory && it.name == LocalSidecars.MYLAR_FILE }
            ?.let { file -> readText(file)?.let { LocalSidecars.parseMylar(it) }?.let { file to it } }
        if (found == null || !isNewer(found.first, existingSeries?.lastModified)) return
        seriesMetadataRepository.find(seriesId)?.let { seriesMetadataRepository.save(it.withSidecar(found.second)) }
    }

    /** A saved cover the app doesn't have (a reinstall, or another device's save) becomes the series' cover. */
    private suspend fun restoreCover(seriesId: KomgaSeriesId, file: LocalEntry) {
        val repository = seriesThumbnails ?: return
        val uploaded = repository.findAllBySeriesIdAndType(seriesId, OfflineThumbnailSeries.Type.USER_UPLOADED)
        if (uploaded.isNotEmpty()) return
        val bytes = runCatching { access.readBytes(file.key) }
            .onFailure { logger.warn(it) { "Can't read ${file.name}" } }
            .getOrNull() ?: return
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
    }

    /** Applied when the book was (re)read in this scan or its file changed since the last scan. */
    private suspend fun applyBookSidecar(book: OfflineBook, before: OfflineBook?, file: LocalEntry) {
        val rescanned = before == null || book.lastModified != before.lastModified
        val sidecar = if (rescanned || isNewer(file, before?.lastModified)) {
            readText(file)?.let { LocalSidecars.parseBook(it) }
        } else null
        sidecar?.metadata?.let { edits ->
            bookMetadataRepository.find(book.id)?.let { bookMetadataRepository.save(it.withSidecar(edits)) }
        }
        val fileTime = file.lastModified.toInstantOr(clock.now())
        sidecar?.progress?.let { restoreProgress(book, it.toReadProgress(book.id, fileTime)) }
        sidecar?.file?.let { restoreFingerprint(book, it) }
    }

    /** A fingerprint saved for this very file (same size and date, to the second) needn't be worked out again. */
    private suspend fun restoreFingerprint(book: OfflineBook, saved: SidecarFile) {
        if (book.fileHash.isNotBlank() || saved.size != book.sizeBytes) return
        val savedTime = runCatching { Instant.parse(saved.modified) }.getOrNull() ?: return
        if (savedTime.epochSeconds != book.localFileLastModified.epochSeconds) return
        bookRepository.save(book.copy(fileHash = saved.sha256))
    }

    /** The newer of the file's progress and the database's wins. */
    private suspend fun restoreProgress(book: OfflineBook, restored: OfflineReadProgress) {
        val current = readProgressRepository.find(book.id, LocalDevice.USER_ID)
        if (current == null || current.lastModifiedDate < restored.lastModifiedDate) {
            readProgressRepository.save(restored)
        }
    }

    private fun isNewer(file: LocalEntry, than: Instant?): Boolean =
        than == null || file.lastModified > than.toEpochMilliseconds()

    private fun readText(file: LocalEntry): String? =
        runCatching { access.readBytes(file.key).decodeToString() }
            .onFailure { logger.warn(it) { "Can't read ${file.name}" } }
            .getOrNull()

    /** A book found in a series folder: a book file, or a folder with images directly in it. */
    private class Candidate(val entry: LocalEntry, val kind: LocalBookKind, val images: List<LocalEntry> = emptyList())

    private suspend fun bookCandidates(children: List<LocalEntry>): List<Candidate> {
        val files = children.filter { !it.isDirectory }
            .mapNotNull { entry -> LocalNames.bookKind(entry.name)?.let { Candidate(entry, it) } }
        val folders = children.filter { it.isDirectory }.mapNotNull { dir ->
            val images = access.list(dir.key)
                .filter { !it.isDirectory && !LocalNames.isHidden(it.name) }
                .filter { LocalNames.imageMediaType(it.name) != null }
                .sortedWith(compareBy(NaturalOrder) { it.name })
            // size and newest image time stand in for a file's size and time, so changes inside are noticed
            if (images.isEmpty()) null
            else Candidate(
                dir.copy(size = images.sumOf { it.size }, lastModified = images.maxOf { it.lastModified }),
                LocalBookKind.IMAGE_FOLDER,
                images,
            )
        }
        return (files + folders).sortedWith(compareBy(NaturalOrder) { it.entry.name })
    }

    private suspend fun scanBook(
        library: LocalLibrary,
        series: OfflineSeries,
        candidate: Candidate,
        number: Int,
        existing: OfflineBook?,
        now: Instant,
    ): Result {
        val file = candidate.entry
        val modified = file.lastModified.toInstantOr(now)
        // the database keeps file times to the second
        val unchanged = existing != null && !existing.deleted && existing.sizeBytes == file.size &&
            existing.localFileLastModified.epochSeconds == modified.epochSeconds
        if (unchanged) {
            if (existing.number != number) bookRepository.save(existing.copy(number = number))
            return Result(booksUnchanged = 1)
        }

        val bookId = existing?.id ?: KomgaBookId(newId())
        val analysis = runCatching { analyze(bookId, candidate) }.getOrElse { e ->
            if (e is CancellationException) throw e
            logger.warn(e) { "Can't read local book ${file.name}" }
            Analysis(failedMedia(bookId, candidate.kind, e.message ?: e.toString()), null, null)
        }

        val book = OfflineBook(
            id = bookId,
            seriesId = series.id,
            libraryId = library.libraryId,
            name = if (candidate.kind == LocalBookKind.IMAGE_FOLDER) LocalNames.seriesName(file.name)
            else LocalNames.bookTitle(file.name),
            number = number,
            deleted = false,
            fileHash = "",
            oneshot = false,
            url = file.key,
            size = humanSize(file.size),
            sizeBytes = file.size,
            created = existing?.created ?: now,
            lastModified = now,
            remoteFileLastModified = modified,
            localFileLastModified = modified,
            remoteUnavailable = false,
            fileDownloadPath = access.fileOf(file.key),
            fileDownloaded = true,
        )
        transactionTemplate.execute {
            bookRepository.save(book)
            mediaRepository.save(analysis.media)
            bookMetadataRepository.save(
                bookMetadata(book, analysis.comicInfo, bookMetadataRepository.find(bookId), now)
            )
            analysis.cover?.let { saveCover(bookId, it) }
        }
        return resultOf(analysis.media, isNew = existing == null)
    }

    private fun resultOf(media: OfflineMedia, isNew: Boolean): Result = when {
        media.status != KomgaMediaStatus.READY -> Result(booksFailed = 1)
        isNew -> Result(booksAdded = 1)
        else -> Result(booksUpdated = 1)
    }

    private suspend fun saveCover(bookId: KomgaBookId, cover: LocalCover) {
        thumbnailRepository.deleteByBookIdAndType(bookId, OfflineThumbnailBook.Type.GENERATED)
        thumbnailRepository.save(
            OfflineThumbnailBook(
                id = KomgaThumbnailId(newId()),
                bookId = bookId,
                type = OfflineThumbnailBook.Type.GENERATED,
                selected = thumbnailRepository.findSelectedByBookId(bookId) == null,
                mediaType = cover.mediaType,
                fileSize = cover.bytes.size.toLong(),
                width = cover.width,
                height = cover.height,
                url = null,
                thumbnail = cover.bytes,
            )
        )
    }

    private class Analysis(val media: OfflineMedia, val comicInfo: ComicInfo?, val cover: LocalCover?)

    private suspend fun analyze(bookId: KomgaBookId, candidate: Candidate): Analysis =
        when (candidate.kind) {
            LocalBookKind.ZIP -> analyzeZip(bookId, candidate.entry)
            LocalBookKind.PDF -> analyzePdf(bookId, candidate.entry)
            LocalBookKind.EPUB -> analyzeEpub(bookId, candidate.entry)
            LocalBookKind.IMAGE_FOLDER -> analyzeFolder(bookId, candidate.images)
        }

    /** Each page's file name is the image's own key, so a page opens directly, without searching the folder. */
    private suspend fun analyzeFolder(bookId: KomgaBookId, images: List<LocalEntry>): Analysis {
        val cover = covers?.let { maker -> coverOf(maker, access.readBytes(images.first().key)) }
        val media = OfflineMedia(
            bookId = bookId,
            status = KomgaMediaStatus.READY,
            mediaType = LocalFolderPages.MEDIA_TYPE,
            mediaProfile = MediaProfile.DIVINA,
            comment = "",
            epubDivinaCompatible = false,
            pageCount = images.size,
            pages = images.map { image ->
                val type = checkNotNull(LocalNames.imageMediaType(image.name))
                OfflineBookPage(bookId, image.key, type, width = null, height = null, fileSize = image.size)
            },
        )
        return Analysis(media, null, cover)
    }

    private suspend fun analyzeZip(bookId: KomgaBookId, file: LocalEntry): Analysis {
        val platformFile = access.fileOf(file.key)
        val entries = archives.entries(platformFile)
        val pages = entries
            .filter { !LocalNames.isHidden(it.name.substringAfterLast('/')) && !it.name.startsWith("__MACOSX/") }
            .mapNotNull { entry -> LocalNames.imageMediaType(entry.name)?.let { entry to it } }
            .sortedWith(compareBy(NaturalOrder) { it.first.name })
        if (pages.isEmpty()) {
            return Analysis(failedMedia(bookId, LocalBookKind.ZIP, "No images in this file"), null, null)
        }

        val comicInfo = entries.firstOrNull { it.name.equals("ComicInfo.xml", ignoreCase = true) }
            ?.let { archives.read(platformFile, it.name) }
            ?.let { runCatching { ComicInfo.parse(it.decodeToString()) }.getOrNull() }
        val cover = covers?.let { maker ->
            archives.read(platformFile, pages.first().first.name)?.let { coverOf(maker, it) }
        }
        val media = OfflineMedia(
            bookId = bookId,
            status = KomgaMediaStatus.READY,
            mediaType = LocalBookKind.ZIP.mediaType,
            mediaProfile = MediaProfile.DIVINA,
            comment = "",
            epubDivinaCompatible = false,
            pageCount = pages.size,
            pages = pages.map { (entry, type) ->
                OfflineBookPage(bookId, entry.name, type, width = null, height = null, fileSize = entry.size)
            },
        )
        return Analysis(media, comicInfo, cover)
    }

    private suspend fun analyzePdf(bookId: KomgaBookId, file: LocalEntry): Analysis {
        val platformFile = access.fileOf(file.key)
        val count = pdf?.pageCount(platformFile) ?: 0
        if (pdf == null || count <= 0) {
            return Analysis(failedMedia(bookId, LocalBookKind.PDF, "Can't read this PDF"), null, null)
        }
        val cover = covers?.let { coverOf(it, pdf.renderPage(platformFile, 0)) }
        val media = OfflineMedia(
            bookId = bookId,
            status = KomgaMediaStatus.READY,
            mediaType = LocalBookKind.PDF.mediaType,
            mediaProfile = MediaProfile.PDF,
            comment = "",
            epubDivinaCompatible = false,
            pageCount = count,
            pages = (1..count).map { OfflineBookPage(bookId, "$it", "image/jpeg", null, null, null) },
        )
        return Analysis(media, null, cover)
    }

    /** EPUBs get the reading map Komga would build on the server (contents, positions), made from their own files. */
    private suspend fun analyzeEpub(bookId: KomgaBookId, file: LocalEntry): Analysis {
        val platformFile = access.fileOf(file.key)
        val entries = archives.entries(platformFile)
        val map = LocalEpubMap.build(bookId, entries) { archives.read(platformFile, it) }
        val metadata = map.manifest.metadata
        val info = ComicInfo(
            title = metadata.title.ifBlank { null },
            summary = metadata.description,
            authors = metadata.author.map { KomgaAuthor(it, "writer") },
            tags = metadata.subject,
        )
        val coverPath = map.manifest.resources.firstOrNull { it.rel == "cover" }?.href?.substringAfter("/resource/")
        val coverImage = coverPath?.let { archives.read(platformFile, it) }
        val cover = covers?.let { maker -> coverImage?.let { coverOf(maker, it) } }
        val media = OfflineMedia(
            bookId = bookId,
            status = KomgaMediaStatus.READY,
            mediaType = LocalBookKind.EPUB.mediaType,
            mediaProfile = MediaProfile.EPUB,
            comment = "",
            epubDivinaCompatible = false,
            pageCount = map.positions.size,
            pages = emptyList(),
            extension = map,
        )
        return Analysis(media, info, cover)
    }

    private suspend fun coverOf(maker: LocalCoverMaker, page: ByteArray): LocalCover? =
        runCatching { maker.make(page) }.getOrElse { e ->
            if (e is CancellationException) throw e
            logger.warn(e) { "Can't make a cover" }
            null
        }

    private fun failedMedia(bookId: KomgaBookId, kind: LocalBookKind, reason: String) = OfflineMedia(
        bookId = bookId,
        status = KomgaMediaStatus.ERROR,
        mediaType = kind.mediaType,
        mediaProfile = null,
        comment = reason,
        epubDivinaCompatible = false,
        pageCount = 0,
        pages = emptyList(),
    )

    /** Fields the user locked (edited) keep their values; the rest follow the file. */
    private fun bookMetadata(
        book: OfflineBook,
        info: ComicInfo?,
        existing: OfflineBookMetadata?,
        now: Instant,
    ): OfflineBookMetadata {
        val number = info?.number ?: book.number.toString()
        val fresh = OfflineBookMetadata(
            bookId = book.id,
            title = info?.title ?: book.name,
            summary = info?.summary.orEmpty(),
            number = number,
            numberSort = number.toFloatOrNull() ?: book.number.toFloat(),
            releaseDate = info?.releaseDate,
            authors = info?.authors.orEmpty(),
            tags = info?.tags.orEmpty(),
            isbn = info?.isbn.orEmpty(),
            links = emptyList(),
            titleLock = false,
            summaryLock = false,
            numberLock = false,
            numberSortLock = false,
            releaseDateLock = false,
            authorsLock = false,
            tagsLock = false,
            isbnLock = false,
            linksLock = false,
            created = existing?.created ?: now,
            lastModified = now,
        )
        if (existing == null) return fresh
        return fresh.copy(
            title = if (existing.titleLock) existing.title else fresh.title,
            titleLock = existing.titleLock,
            summary = if (existing.summaryLock) existing.summary else fresh.summary,
            summaryLock = existing.summaryLock,
            number = if (existing.numberLock) existing.number else fresh.number,
            numberLock = existing.numberLock,
            numberSort = if (existing.numberSortLock) existing.numberSort else fresh.numberSort,
            numberSortLock = existing.numberSortLock,
            releaseDate = if (existing.releaseDateLock) existing.releaseDate else fresh.releaseDate,
            releaseDateLock = existing.releaseDateLock,
            authors = if (existing.authorsLock) existing.authors else fresh.authors,
            authorsLock = existing.authorsLock,
            tags = if (existing.tagsLock) existing.tags else fresh.tags,
            tagsLock = existing.tagsLock,
            isbn = if (existing.isbnLock) existing.isbn else fresh.isbn,
            isbnLock = existing.isbnLock,
            links = existing.links,
            linksLock = existing.linksLock,
        )
    }

    private fun newSeriesMetadata(seriesId: KomgaSeriesId, title: String) = OfflineSeriesMetadata(
        seriesId = seriesId,
        status = KomgaSeriesStatus.ONGOING,
        statusLock = false,
        title = title,
        alternateTitles = emptyList(),
        alternateTitlesLock = false,
        titleLock = false,
        titleSort = title,
        titleSortLock = false,
        summary = "",
        summaryLock = false,
        readingDirection = null,
        readingDirectionLock = false,
        publisher = "",
        publisherLock = false,
        ageRating = null,
        ageRatingLock = false,
        language = "",
        languageLock = false,
        genres = emptyList(),
        genresLock = false,
        tags = emptyList(),
        tagsLock = false,
        totalBookCount = null,
        totalBookCountLock = false,
        sharingLabels = emptyList(),
        sharingLabelsLock = false,
        links = emptyList(),
        linksLock = false,
    )

    private operator fun Result.plus(o: Result) = Result(
        series = series + o.series,
        booksAdded = booksAdded + o.booksAdded,
        booksUpdated = booksUpdated + o.booksUpdated,
        booksUnchanged = booksUnchanged + o.booksUnchanged,
        booksMissing = booksMissing + o.booksMissing,
        booksFailed = booksFailed + o.booksFailed,
    )

    private fun Long.toInstantOr(fallback: Instant): Instant =
        if (this > 0) Instant.fromEpochMilliseconds(this) else fallback

    @OptIn(ExperimentalUuidApi::class)
    private fun newId(): String = Uuid.random().toHexDashString()

    private fun humanSize(bytes: Long): String {
        val units = listOf("B", "KiB", "MiB", "GiB", "TiB")
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        val rounded = kotlin.math.round(value * 10) / 10
        return if (unit == 0) "$bytes B" else "$rounded ${units[unit]}"
    }
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.vinceglb.filekit.PlatformFile
import snd.komelia.db.TransactionTemplate
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import snd.komelia.image.UnsupportedPictureException
import snd.komelia.komga.api.model.LocalBookTrouble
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
import snd.komelia.offline.series.repository.OfflineThumbnailSeriesRepository
import snd.komga.client.common.KomgaThumbnailId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesStatus
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private val logger = KotlinLogging.logger("snd.komelia.offline.local.LocalLibraryScanner")

/**
 * Reads a local library folder into the offline database. The layout is fixed: each folder directly inside the
 * library is a series, each book file directly inside a series folder is a book. Book files lying in the library
 * folder itself make one more series named after the library (as Komga does); images there, deeper folders and hidden
 * entries are ignored.
 *
 * Rescans are incremental: a book whose file has the same size and last-modified time is left alone, a changed file
 * is read again (keeping fields the user edited), a file that is gone marks its book deleted ("unavailable"), and a
 * file that comes back is restored. Series and books are matched by their location key; a renamed or moved one is
 * recognised (see [MovedBooks]) and keeps its id, reading place and edits. Nothing on disk is ever written by the
 * scanner, and a scan that finds nothing new writes nothing to the database either.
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
    readProgressRepository: OfflineReadProgressRepository,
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
    seriesThumbnails: OfflineThumbnailSeriesRepository? = null,
    /** Lists a folder; a test can make storage fail here. */
    private val listFolder: suspend (String) -> List<LocalEntry> = { access.list(it) },
    /** The passwords typed in that are only to last until the app is closed. */
    private val passwordsForNow: () -> List<String> = { emptyList() },
) {
    private val savedDetails = LocalSidecarReader(
        access = access,
        bookRepository = bookRepository,
        bookMetadataRepository = bookMetadataRepository,
        thumbnailRepository = thumbnailRepository,
        seriesMetadataRepository = seriesMetadataRepository,
        seriesThumbnails = seriesThumbnails,
        readProgressRepository = readProgressRepository,
        clock = clock,
        listFolder = listFolder,
    )

    data class Result(
        val series: Int = 0,
        val booksAdded: Int = 0,
        val booksUpdated: Int = 0,
        val booksUnchanged: Int = 0,
        val booksMissing: Int = 0,
        val booksFailed: Int = 0,
        /** Series the screens should load again: new, gone, or with anything in them different. */
        val changedSeries: Set<KomgaSeriesId> = emptySet(),
        /** Books known before whose file is another one now, has another name or place, or is gone or back. */
        val changedBooks: Set<KomgaBookId> = emptySet(),
    )

    /**
     * [libraryName] names the series of book files lying in the library folder itself (the folder's own name when
     * not given). [onProgress] gets (series done, series total) as the scan goes.
     */
    suspend fun scan(
        library: LocalLibrary,
        libraryName: String? = null,
        readAgain: ReadAgain = ReadAgain.NONE,
        onProgress: suspend (done: Int, total: Int, found: Result) -> Unit = { _, _, _ -> },
    ): Result {
        val now = clock.now()
        val knownSeries = seriesRepository.findAllByLibraryId(library.libraryId)
        val children = listFolder(library.folder).filterNot { LocalNames.isHidden(it.name) }
        // fork: the loose-books library of a folder of libraries: its folders are libraries of their own
        val seriesFolders = if (library.rootFilesOnly) emptyList()
        else children.filter { it.isDirectory }.sortedWith(compareBy(NaturalOrder) { it.name })
        val rootSeries = rootSeriesEntry(library, libraryName, children)
        val total = seriesFolders.size + if (rootSeries == null) 0 else 1
        onProgress(0, total, Result())

        val listed = listOfNotNull(rootSeries?.let { listSeries(it, isRoot = true) }) +
            seriesFolders.map { listSeries(it, isRoot = false) }
        val gone = goneSeries(library, knownSeries, listed)
        // a card pulled out while it was being listed looks like one with fewer files on it
        checkStillThere(library.folder)
        val plan = planMoves(knownSeries, listed, gone)

        var result = Result(series = total)
        listed.forEachIndexed { index, folder ->
            if (folder.files != null) result = result + scanSeries(library, folder, plan, now, readAgain)
            onProgress(index + 1, total, result)
        }
        // series folders that are gone: their books become unavailable, nothing is deleted
        for (series in gone.filter { it.id !in plan.renamedSeries.values && !it.deleted }) {
            val books = plan.staying(series.id).filterNot { it.deleted }
            books.forEach { bookRepository.save(it.copy(deleted = true, lastModified = now)) }
            seriesRepository.save(series.copy(deleted = true, lastModified = now))
            result = result + Result(
                booksMissing = books.size,
                changedSeries = setOf(series.id),
                changedBooks = books.map { it.id }.toSet(),
            )
        }
        return result
    }

    private suspend fun checkStillThere(folder: String) =
        check(access.isReachable(folder)) { "The folder went away during the scan: $folder" }

    /** Whether [password] opens this protected book. Throws when its file can't be read at all. */
    fun opensWith(book: OfflineBook, password: String): Boolean =
        opensWith(book.url, LocalNames.bookKind(nameIn(book.url)), password)

    fun opensWith(key: String, kind: LocalBookKind?, password: String): Boolean {
        val file = access.fileOf(key)
        return if (kind == LocalBookKind.PDF && pdf != null) pdf.opensWith(file, password)
        else archives.opensWith(file, password)
    }

    /**
     * Reads a file that is in no library's folder, as the only book of a series of its own, both with this [id]. When
     * it was read before only what is different is read, or all of it [again].
     */
    suspend fun readSingle(
        library: LocalLibrary,
        id: KomgaBookId,
        file: LocalEntry,
        kind: LocalBookKind,
        again: Boolean = false,
    ) {
        val now = clock.now()
        val known = bookRepository.find(id)
        // some apps don't say when it was changed: as it is the same file, it was when it was then
        val dated = if (file.lastModified > 0 || known == null) file
        else file.copy(lastModified = known.localFileLastModified.toEpochMilliseconds())
        val seriesId = KomgaSeriesId(id.value)
        val before = seriesRepository.find(seriesId)
        val series = OfflineSeries(
            id = seriesId,
            libraryId = library.libraryId,
            name = LocalNames.bookTitle(file.name),
            url = file.key,
            oneshot = false,
            bookCount = 1,
            deleted = false,
            created = before?.created ?: now,
            lastModified = now,
            fileLastModified = dated.lastModified.toInstantOr(now),
        )
        saveSeries(series, before, isRoot = false)
        val readAgain = if (again) ReadAgain.EVERYTHING else ReadAgain.FAILED
        val candidate = Candidate(dated, kind, idWhenNew = id)
        scanBook(library, series, candidate, number = 1, known, now, readAgain, isOnItsOwn = true)
        aggregateSeries(seriesId)
    }

    /** Reads one book anew, with the passwords there are now; its library isn't looked through for it. */
    suspend fun readAnew(library: LocalLibrary, book: OfflineBook): Result {
        val series = seriesRepository.find(book.seriesId) ?: return Result()
        val name = nameIn(book.url)
        val kind = LocalNames.bookKind(name) ?: return Result()
        val modified = book.localFileLastModified.toEpochMilliseconds()
        val file = LocalEntry(book.url, name, isDirectory = false, size = book.sizeBytes, lastModified = modified)
        val now = clock.now()
        val result = scanBook(library, series, Candidate(file, kind), book.number, book, now, ReadAgain.EVERYTHING)
        aggregateSeries(series.id)
        return result.copy(changedSeries = setOf(series.id))
    }

    /** Which books are read again though their file looks the same. */
    enum class ReadAgain {
        NONE,

        /** Those that needed a password: there is a new one. */
        PROTECTED,

        /** All that couldn't be read, and those with other pages than they had: the user asked for the scan. */
        FAILED,
        EVERYTHING,
    }

    /** A series' folder and what is in it; [files] is null when it couldn't be listed (then nothing is known). */
    private class ListedSeries(
        val folder: LocalEntry,
        val isRoot: Boolean,
        val children: List<LocalEntry>,
        val files: List<Candidate>?,
    )

    private suspend fun listSeries(folder: LocalEntry, isRoot: Boolean): ListedSeries = try {
        val children = listFolder(folder.key)
        val books = children.filterNot { LocalNames.isHidden(it.name) || (isRoot && it.isDirectory) }
        ListedSeries(folder, isRoot, children, bookCandidates(books))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // one folder that can't be read doesn't keep the others from being scanned; it stays as it was
        logger.warn(e) { "Can't list ${folder.name}" }
        ListedSeries(folder, isRoot, emptyList(), files = null)
    }

    /** Known series whose folder is gone: not listed, and not there either (a listing can miss one, or come empty). */
    private suspend fun goneSeries(
        library: LocalLibrary,
        known: List<OfflineSeries>,
        listed: List<ListedSeries>,
    ): List<OfflineSeries> {
        val there = listed.map { it.folder.key }.toSet()
        return known.filter { it.url !in there }
            // the series of the library folder's own books: gone when there are none, though the folder is there
            .filter { it.url == library.folder || !access.isReachable(it.url) }
    }

    /** What the library knows, matched with what was found before anything is written. */
    private class Plan(
        private val knownSeries: Map<String, OfflineSeries>,
        private val booksBySeries: Map<KomgaSeriesId, List<OfflineBook>>,
        /** Renamed or moved files: their key now, and the book they are. */
        private val moved: Map<String, OfflineBook>,
        /** Renamed series folders: their key now, and the series they are. */
        val renamedSeries: Map<String, KomgaSeriesId>,
    ) {
        private val movedIds = moved.values.map { it.id }.toSet()

        fun series(folder: String): OfflineSeries? =
            renamedSeries[folder]?.let { id -> knownSeries.values.first { it.id == id } } ?: knownSeries[folder]

        /** A series' books that didn't move anywhere. */
        fun staying(id: KomgaSeriesId): List<OfflineBook> = booksBySeries[id].orEmpty().filter { it.id !in movedIds }

        fun movedTo(file: String): OfflineBook? = moved[file]
    }

    private suspend fun planMoves(
        known: List<OfflineSeries>,
        listed: List<ListedSeries>,
        gone: List<OfflineSeries>,
    ): Plan {
        val books = known.associate { it.id to bookRepository.findAll(it.id) }
        val byFolder = known.associateBy { it.url }
        val goneIds = gone.map { it.id }.toSet()
        val readIds = listed.filter { it.files != null }.mapNotNull { byFolder[it.folder.key]?.id }.toSet()
        val files = listed.flatMap { it.files.orEmpty() }.map { it.entry }
        val present = files.map { it.key }.toSet()
        val knownKeys = books.values.flatten().map { it.url }.toSet()

        // only of folders that were read or are gone: of one that couldn't be listed nothing is known
        val missing = books.filterKeys { it in goneIds || it in readIds }.values.flatten().filter { it.url !in present }
        val found = files.filter { it.key !in knownKeys }
            .map { FoundFile(it.key, it.name, it.size, Instant.fromEpochMilliseconds(it.lastModified).epochSeconds) }
        val moved = MovedBooks.match(missing, found) { nameIn(it.url) }
        val newFolders = listed.filter { it.files != null && !it.isRoot && it.folder.key !in byFolder }
            .associate { series -> series.folder.key to series.files.orEmpty().map { it.entry.key } }
        val rootSeries = listed.firstOrNull { it.isRoot }?.folder?.key
        val renamed = MovedBooks.renamedSeries(
            newFolders,
            moved,
            gone.filter { it.url != rootSeries }.map { it.id }.toSet(),
        )
        if (moved.isNotEmpty())
            logger.info { "Recognised ${moved.size} renamed or moved books, ${renamed.size} series" }
        return Plan(byFolder, books, moved, renamed)
    }

    /** The last part of a location key: the file's own name. */
    private fun nameIn(key: String): String =
        access.comparablePath(key).trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\')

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

    /** One series' folder; the library folder itself (its own book files) is a series too. */
    private suspend fun scanSeries(
        library: LocalLibrary,
        listed: ListedSeries,
        plan: Plan,
        now: Instant,
        readAgain: ReadAgain,
    ): Result {
        val folder = listed.folder
        val files = listed.files.orEmpty()
        val existing = plan.series(folder.key)
        val seriesId = existing?.id ?: KomgaSeriesId(newId())
        val fresh = OfflineSeries(
            id = seriesId,
            libraryId = library.libraryId,
            name = if (listed.isRoot) folder.name else LocalNames.seriesName(folder.name),
            url = folder.key,
            oneshot = false,
            bookCount = files.size,
            deleted = false,
            created = existing?.created ?: now,
            lastModified = now,
            fileLastModified = folder.lastModified.toInstantOr(existing?.fileLastModified ?: now),
        )
        var seriesChanged = saveSeries(fresh, existing, listed.isRoot)

        val existingBooks = plan.staying(seriesId).associateBy { it.url } +
            files.mapNotNull { file -> plan.movedTo(file.entry.key)?.let { file.entry.key to it } }
        var result = Result()
        files.forEachIndexed { index, file ->
            val before = existingBooks[file.entry.key]
            result = result + scanBook(library, fresh, file, index + 1, before, now, readAgain)
        }
        val keys = files.map { it.entry.key }.toSet()
        for (gone in existingBooks.filterKeys { it !in keys }.values.filter { !it.deleted }) {
            bookRepository.save(gone.copy(deleted = true, lastModified = now))
            result = result + Result(booksMissing = 1, changedBooks = setOf(gone.id))
        }
        val bookFiles = files.map { it.entry }
        if (savedDetails.apply(seriesId, existing, existingBooks, listed.children, bookFiles)) seriesChanged = true
        val booksChanged = result.booksAdded + result.booksUpdated + result.booksMissing + result.booksFailed > 0
        if (booksChanged) aggregateSeries(seriesId)
        return if (seriesChanged || booksChanged) result.copy(changedSeries = result.changedSeries + seriesId)
        else result
    }

    /** Saves the series when anything about it is different; whether it was. */
    private suspend fun saveSeries(series: OfflineSeries, existing: OfflineSeries?, isRoot: Boolean): Boolean {
        val metadata = seriesMetadataRepository.find(series.id)
        val titled = when {
            metadata == null -> newSeriesMetadata(series.id, series.name)
            metadata.titleLock || metadata.title == series.name -> metadata
            // the library, or the folder, was renamed
            isRoot || (existing != null && existing.name != series.name && metadata.title == existing.name) ->
                metadata.copy(title = series.name, titleSort = series.name)

            else -> metadata
        }
        // the database keeps times to the second
        val same = existing != null && titled == metadata &&
            existing.fileLastModified.epochSeconds == series.fileLastModified.epochSeconds &&
            existing == series.copy(lastModified = existing.lastModified, fileLastModified = existing.fileLastModified)
        if (same) return false
        transactionTemplate.execute {
            seriesRepository.save(series)
            if (titled != metadata) seriesMetadataRepository.save(titled)
            if (metadata == null) aggregationRepository.save(OfflineBookMetadataAggregation(seriesId = series.id))
        }
        return true
    }

    /** A book found in a series folder: a book file, or a folder with images directly in it. */
    private class Candidate(
        val entry: LocalEntry,
        val kind: LocalBookKind,
        val images: List<LocalEntry> = emptyList(),
        /** The id it gets when it is new; one is made up when it doesn't matter. */
        val idWhenNew: KomgaBookId = KomgaBookId(newId()),
    )

    private suspend fun bookCandidates(children: List<LocalEntry>): List<Candidate> {
        val files = children.filter { !it.isDirectory }
            .mapNotNull { entry -> LocalNames.bookKind(entry.name)?.let { Candidate(entry, it) } }
        val folders = children.filter { it.isDirectory }.mapNotNull { dir ->
            val images = listFolder(dir.key)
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
        readAgain: ReadAgain,
        /** It is in no library's folder ([readSingle]). */
        isOnItsOwn: Boolean = false,
    ): Result {
        val file = candidate.entry
        val modified = file.lastModified.toInstantOr(now)
        // the database keeps file times to the second
        val unchanged = existing != null && !existing.deleted && existing.url == file.key &&
            existing.sizeBytes == file.size && existing.localFileLastModified.epochSeconds == modified.epochSeconds
        if (unchanged && !isReadAgain(existing, candidate, now, readAgain)) {
            if (existing.number == number) return Result(booksUnchanged = 1)
            bookRepository.save(existing.copy(number = number))
            return Result(booksUnchanged = 1, changedSeries = setOf(series.id))
        }

        val bookId = existing?.id ?: candidate.idWhenNew
        val analysis = analyzeOrSayWhy(bookId, candidate, storage = library.folder.takeUnless { isOnItsOwn })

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
            // a new book is told of with its series
            .copy(changedBooks = setOfNotNull(existing?.id))
    }

    /** What is in the book, or why it can't be read. [storage]: the library's folder, which can go away meanwhile. */
    private suspend fun analyzeOrSayWhy(bookId: KomgaBookId, candidate: Candidate, storage: String?): Analysis = try {
        noteOpenForNow(analyze(bookId, candidate), candidate)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        logger.warn(e) { "Can't read local book ${candidate.entry.name}" }
        // fork (23 Dec): a card pulled out, or a network drive lost, says nothing about the book: the scan ends, and
        // the next one reads it. It was marked unreadable, and stayed so until a scan was asked for
        if (storage != null) checkStillThere(storage)
        val reason = when {
            e is UnreadableArchiveException -> e.trouble
            isRefused(e) -> LocalBookTrouble.NO_LEAVE
            else -> "${e::class.simpleName}: ${e.message}"
        }
        Analysis(failedMedia(bookId, candidate.kind, reason), null, null)
    }

    /** A book that only opens with a password that isn't kept is noted, so that the next start can lock it again. */
    private fun noteOpenForNow(analysis: Analysis, candidate: Candidate): Analysis {
        val typedIn = passwordsForNow()
        if (typedIn.isEmpty() || candidate.kind == LocalBookKind.IMAGE_FOLDER) return analysis
        val key = candidate.entry.key
        val isForNow = typedIn.any { opensWith(key, candidate.kind, it) } && !opensWith(key, candidate.kind, "")
        return if (!isForNow) analysis
        else analysis.copy(media = analysis.media.copy(comment = LocalBookTrouble.OPEN_FOR_NOW))
    }

    /** Whether a book is read again though its file looks the same. */
    private suspend fun isReadAgain(
        book: OfflineBook,
        candidate: Candidate,
        now: Instant,
        readAgain: ReadAgain,
    ): Boolean {
        if (readAgain == ReadAgain.EVERYTHING) return true
        if (readAgain == ReadAgain.PROTECTED && needsPassword(book)) return true
        // fork (19 Dec): leave to read a file is given back without its date changing: looked at each time
        if (mediaRepository.find(book.id)?.comment == LocalBookTrouble.NO_LEAVE) return true
        val asked = readAgain == ReadAgain.FAILED
        if (couldBeReadNow(book, candidate.entry.lastModified.toInstantOr(now), now, asked)) return true
        return asked && hasOtherPages(book, candidate)
    }

    private suspend fun needsPassword(book: OfflineBook): Boolean =
        mediaRepository.find(book.id)?.comment == LocalBookTrouble.NEEDS_PASSWORD

    /**
     * A book that couldn't be read, whose file looks the same, may be readable now: some programs make a copy its
     * full size first and fill it after. Tried again while the file is [STILL_ARRIVING] new, or when asked to.
     */
    private suspend fun couldBeReadNow(book: OfflineBook, modified: Instant, now: Instant, asked: Boolean): Boolean {
        val mayBeArriving = (now - modified).absoluteValue < STILL_ARRIVING
        if (!asked && !mayBeArriving) return false
        return mediaRepository.find(book.id)?.status != KomgaMediaStatus.READY
    }

    /**
     * An older Komalilly left out pictures of kinds it didn't know yet (BMP, until 13 Dec 2026): the same file has
     * more pages now. It also took protected ones for readable, and the password of one may have been forgotten since.
     * Only the list of what is in the file is read for it. A folder of pictures needs no such look: its size is that of
     * its pictures, so it isn't unchanged then.
     */
    private suspend fun hasOtherPages(book: OfflineBook, candidate: Candidate): Boolean {
        val known = mediaRepository.find(book.id)?.pageCount ?: return false
        return try {
            val file = access.fileOf(candidate.entry.key)
            when (candidate.kind) {
                LocalBookKind.ZIP, LocalBookKind.RAR, LocalBookKind.SEVEN_ZIP, LocalBookKind.TAR ->
                    pagesIn(archives.entries(file)).size != known

                LocalBookKind.EPUB -> LocalEpubMap.isCopyProtected { archives.read(file, it) }
                LocalBookKind.PDF -> pdf != null && pdf.pageCount(file) != known
                else -> false
            }
        } catch (_: UnreadableArchiveException) {
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // it was readable before: kept as it is, opening it says what is wrong
            logger.warn(e) { "Can't look into ${candidate.entry.name} again" }
            false
        }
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

    private data class Analysis(val media: OfflineMedia, val comicInfo: ComicInfo?, val cover: LocalCover?)

    private suspend fun analyze(bookId: KomgaBookId, candidate: Candidate): Analysis =
        when (candidate.kind) {
            LocalBookKind.ZIP, LocalBookKind.RAR, LocalBookKind.SEVEN_ZIP, LocalBookKind.TAR ->
                analyzeComic(bookId, candidate.entry, candidate.kind)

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

    /** The pictures in a comic file with their types, in the order they are read. */
    private fun pagesIn(entries: List<ArchiveEntry>): List<Pair<ArchiveEntry, String>> = entries
        .filter { !LocalNames.isHidden(it.name.substringAfterLast('/')) && !it.name.startsWith("__MACOSX/") }
        .mapNotNull { entry -> LocalNames.imageMediaType(entry.name)?.let { entry to it } }
        .sortedWith(compareBy(NaturalOrder) { it.first.name })

    private suspend fun analyzeComic(bookId: KomgaBookId, file: LocalEntry, kind: LocalBookKind): Analysis {
        val platformFile = access.fileOf(file.key)
        val entries = archives.entries(platformFile)
        val pages = pagesIn(entries)
        if (pages.isEmpty()) {
            return Analysis(failedMedia(bookId, kind, LocalBookTrouble.NO_PAGES), null, null)
        }

        val infoName = entries.firstOrNull { it.name.equals("ComicInfo.xml", ignoreCase = true) }?.name
        val firstPage = pages.first().first.name
        val found = archives.readAll(platformFile, setOfNotNull(infoName, firstPage.takeIf { covers != null }))
        val comicInfo = found[infoName]?.let { runCatching { ComicInfo.parse(it.decodeToString()) }.getOrNull() }
        val cover = covers?.let { maker -> found[firstPage]?.let { coverOf(maker, it) } }
        val media = OfflineMedia(
            bookId = bookId,
            status = KomgaMediaStatus.READY,
            mediaType = kind.mediaType,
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
        val cover = covers?.let { maker -> firstPageOf(pdf, platformFile)?.let { coverOf(maker, it) } }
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

    /** Null for a scan that can't be shown: the book has no cover then, and the pages that can be shown are. */
    private fun firstPageOf(pdf: PdfExtractor, file: PlatformFile): ByteArray? = try {
        pdf.renderPage(file, 0)
    } catch (e: UnsupportedPictureException) {
        logger.warn(e) { "No cover: the first page can't be shown here" }
        null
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

    private operator fun Result.plus(o: Result) = Result(
        series = series + o.series,
        booksAdded = booksAdded + o.booksAdded,
        booksUpdated = booksUpdated + o.booksUpdated,
        booksUnchanged = booksUnchanged + o.booksUnchanged,
        booksMissing = booksMissing + o.booksMissing,
        booksFailed = booksFailed + o.booksFailed,
        changedSeries = changedSeries + o.changedSeries,
        changedBooks = changedBooks + o.changedBooks,
    )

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

    private companion object {
        /** How long after a file's date it may still be on its way (see [couldBeReadNow]). */
        val STILL_ARRIVING = 10.minutes
    }
}

/**
 * fork (19 Dec, integration-test review item 6): the system doesn't let the app read the file: its permissions on a
 * computer ("Permission denied", AccessDeniedException), or Android's SecurityException. Not damaged.
 */
internal fun isRefused(e: Throwable): Boolean = generateSequence(e) { it.cause }.take(10).any {
    it::class.simpleName in setOf("AccessDeniedException", "SecurityException") ||
        it.message?.contains("Permission denied", ignoreCase = true) == true
}

/** [reason]: one of [LocalBookTrouble], or the error as it is, which the app shows only under "Details". */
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

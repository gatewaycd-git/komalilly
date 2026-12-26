// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.book.actions

import snd.komelia.offline.sync.model.LoggedEvent
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.MutableSharedFlow
import snd.komelia.offline.chosenCover
import snd.komelia.offline.media.isFixedLayout
import snd.komelia.db.TransactionTemplate
import snd.komelia.offline.action.OfflineAction
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.book.model.toOfflineBookMetadata
import snd.komelia.offline.book.model.OfflineThumbnailBook
import snd.komelia.offline.book.model.toOfflineThumbnailBook
import snd.komelia.offline.book.repository.OfflineBookMetadataRepository
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.book.repository.OfflineThumbnailBookRepository
import snd.komelia.offline.media.model.EpubTocEntry
import snd.komelia.offline.media.model.MediaExtension
import snd.komelia.offline.media.model.MediaExtensionEpub
import snd.komelia.offline.media.model.OfflineBookPage
import snd.komelia.offline.media.model.OfflineMedia
import snd.komelia.offline.media.repository.OfflineMediaRepository
import snd.komelia.offline.readprogress.OfflineReadProgress
import snd.komelia.offline.readprogress.OfflineReadProgressRepository
import snd.komelia.offline.sync.model.OfflineLogEntry.Companion.logError
import snd.komelia.offline.sync.model.OfflineLogEntry.Companion.logInfo
import snd.komelia.offline.sync.repository.LogJournalRepository
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komga.client.book.KomgaBook
import snd.komga.client.book.KomgaBookClient
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookPage
import snd.komga.client.book.MediaProfile
import snd.komga.client.book.ReadProgress
import snd.komga.client.book.WPLink
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.search.anyOfBooks
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.user.KomgaUserId
import kotlin.time.Instant

class BookKomgaImportAction(
    private val bookRepository: OfflineBookRepository,
    private val bookMetadataRepository: OfflineBookMetadataRepository,
    private val thumbnailBookRepository: OfflineThumbnailBookRepository,
    private val readProgressRepository: OfflineReadProgressRepository,
    private val mediaRepository: OfflineMediaRepository,
    private val logJournalRepository: LogJournalRepository,
    private val bookClient: KomgaBookClient,
    private val taskEmitter: OfflineTaskEmitter,
    private val transactionTemplate: TransactionTemplate,
    private val komgaEvents: MutableSharedFlow<KomgaEvent>,
) : OfflineAction {

    /**
     * [saveFirst]: what the book belongs to (its library, its series), when that has to be saved too (fork). It's one
     * transaction with the book: saved before it by themselves, they could be deleted again for having no download,
     * and the book couldn't be saved.
     */
    suspend fun execute(
        book: KomgaBook,
        offlinePath: PlatformFile,
        userId: KomgaUserId?,
        localFileModifiedDate: Instant,
        saveFirst: suspend () -> Unit = {},
    ) {
        val event = try {
            // fork: Komga's answers first, then one short transaction that only saves (the requests used to run
            // inside it, holding the database for the rest of the app during every download's import)
            val remote = fetch(book, userId, metadataOnly = false)
            transactionTemplate.execute {
                saveFirst()
                val existing = bookRepository.find(book.id)
                if (existing != null && existing.fileDownloaded && existing.fileDownloadPath != offlinePath) {
                    taskEmitter.deleteBookFiles(existing.fileDownloadPath)
                }

                val offlineBook = save(
                    book = book,
                    remote = remote,
                    offlinePath = offlinePath,
                    fileModifiedDate = localFileModifiedDate
                )
                logJournalRepository.logInfo(LoggedEvent.BOOK_UPDATED, book.metadata.title)

                if (existing != null) KomgaEvent.BookChanged(
                    bookId = offlineBook.id,
                    seriesId = offlineBook.seriesId,
                    libraryId = offlineBook.libraryId
                ) else KomgaEvent.BookAdded(
                    bookId = offlineBook.id,
                    seriesId = offlineBook.seriesId,
                    libraryId = offlineBook.libraryId
                )
            }
        } catch (e: Exception) {
            logJournalRepository.logError(e, LoggedEvent.BOOK_NOT_UPDATED, book.metadata.title)
            throw e
        }

        komgaEvents.emit(event)
    }

    /**
     * Imports the books of a series that aren't downloaded as metadata-only entries (with cover and read progress),
     * so offline mode can list them as unavailable. Downloaded books are left untouched.
     */
    suspend fun importSeriesSiblings(seriesId: KomgaSeriesId, userId: KomgaUserId?) {
        importSeriesSiblings(listSeriesBooks(seriesId), userId)
    }

    /** fork: the same, from the series' books already asked for ([listSeriesBooks]). */
    suspend fun importSeriesSiblings(remoteBooks: List<KomgaBook>, userId: KomgaUserId?) {
        for (remoteBook in remoteBooks) {
            if (bookRepository.find(remoteBook.id)?.fileDownloaded == true) continue
            importMetadataOnly(remoteBook, userId)
        }
    }

    /** fork: every book Komga has in [seriesId], in one request (Komga's "Unavailable" ones included). */
    suspend fun listSeriesBooks(seriesId: KomgaSeriesId): List<KomgaBook> = bookClient.getBookList(
        conditionBuilder = anyOfBooks { seriesId { isEqualTo(seriesId) } },
        pageRequest = KomgaPageRequest(unpaged = true)
    ).content

    /** Imports or refreshes [book] as a metadata-only entry, unless it is downloaded. */
    suspend fun importMetadataOnly(book: KomgaBook, userId: KomgaUserId?) {
        if (bookRepository.find(book.id)?.fileDownloaded == true) return
        val remote = fetch(book, userId, metadataOnly = true)
        val event = transactionTemplate.execute {
            val existing = bookRepository.find(book.id)
            // downloaded while Komga was being asked: leave it alone
            if (existing?.fileDownloaded == true) return@execute null
            val offlineBook = save(
                book = book,
                remote = remote,
                offlinePath = OfflineBook.metadataOnlyPath(),
                fileModifiedDate = book.fileLastModified,
                metadataOnly = true,
            )
            if (existing != null) KomgaEvent.BookChanged(offlineBook.id, offlineBook.seriesId, offlineBook.libraryId)
            else KomgaEvent.BookAdded(offlineBook.id, offlineBook.seriesId, offlineBook.libraryId)
        }
        event?.let { komgaEvents.emit(it) }
    }

    /**
     * fork: books for the Komga copy, as details only: no cover, no page list and no extra request per book (an
     * EPUB's progress is kept without its position in the text). Downloaded books are left alone, and so is
     * reading progress newer than Komga's (made offline, not sent yet). With [updateDownloadedProgress] (the
     * catch-up), a downloaded book still gets Komga's newer progress, an EPUB's with its position in the text.
     * With [clearMissingProgress] (the daily check), a book Komga has no progress for loses the copy's (it was
     * marked unread there); a downloaded book's progress is the read-progress sync's business and is left alone.
     * No events: the copy's sync announces the whole change once.
     */
    suspend fun importCopy(
        books: List<KomgaBook>,
        userId: KomgaUserId,
        updateDownloadedProgress: Boolean = false,
        clearMissingProgress: Boolean = false,
    ) {
        // fork: a downloaded EPUB's newer position in the text is asked for before the transaction, not inside it
        val epubPositions = if (!updateDownloadedProgress) emptyMap() else books
            .filter { it.media.mediaProfile == MediaProfile.EPUB && needsDownloadedProgress(it, userId) }
            .associate { it.id to getEpubReadProgress(it, userId) }
        transactionTemplate.execute {
            for (book in books) {
                noteSamePlace(book, userId)
                if (bookRepository.find(book.id)?.fileDownloaded == true) {
                    if (updateDownloadedProgress) copyDownloadedProgress(book, userId, epubPositions[book.id])
                    if (clearMissingProgress) clearProgressGoneFromKomga(book, userId)
                    continue
                }
                val copied = book.toOfflineBook(OfflineBook.metadataOnlyPath(), book.fileLastModified)
                bookRepository.save(copied.toMetadataOnly())
                bookMetadataRepository.save(book.metadata.toOfflineBookMetadata(book.id))
                mediaRepository.save(getOfflineMediaSummary(book))
                val remote = book.readProgress
                if (remote != null) copyProgress(book.id, remote, userId)
                else if (clearMissingProgress) readProgressRepository.delete(book.id, userId)
            }
        }
    }

    /** Whether Komga has progress for downloaded [book] newer than the device's. */
    private suspend fun needsDownloadedProgress(book: KomgaBook, userId: KomgaUserId): Boolean {
        val remote = book.readProgress ?: return false
        if (bookRepository.find(book.id)?.fileDownloaded != true) return false
        val local = readProgressRepository.find(book.id, userId)
        // the database keeps times to the second
        return local == null || local.lastModifiedDate.epochSeconds < remote.lastModified.epochSeconds
    }

    /**
     * fork (23 Dec): a downloaded book marked unread on Komga while the app was closed is unread here too. Progress
     * made here and not sent yet stays.
     */
    private suspend fun clearProgressGoneFromKomga(book: KomgaBook, userId: KomgaUserId) {
        if (book.readProgress != null) return
        if (readProgressRepository.find(book.id, userId)?.isOnKomga == true)
            readProgressRepository.delete(book.id, userId)
    }

    /**
     * fork (23 Dec): a comic at the same page here and on Komga: Komga has it, however it got here (progress from
     * before the app kept that). An EPUB's page says too little: its position in the text may still have to be sent.
     */
    private suspend fun noteSamePlace(book: KomgaBook, userId: KomgaUserId) {
        val remote = book.readProgress ?: return
        if (book.media.mediaProfile == MediaProfile.EPUB) return
        val local = readProgressRepository.find(book.id, userId) ?: return
        if (!local.isOnKomga && local.page == remote.page && local.completed == remote.completed)
            readProgressRepository.save(local.copy(isOnKomga = true))
    }

    /** [epubPosition]: an EPUB's progress with its position in the text, fetched beforehand. */
    private suspend fun copyDownloadedProgress(
        book: KomgaBook,
        userId: KomgaUserId,
        epubPosition: OfflineReadProgress?,
    ) {
        val remote = book.readProgress ?: return
        val local = readProgressRepository.find(book.id, userId)
        if (local != null && local.lastModifiedDate.epochSeconds >= remote.lastModified.epochSeconds) return
        val progress = when (book.media.mediaProfile) {
            MediaProfile.EPUB -> epubPosition
            else -> getReadProgress(book, userId)
        } ?: remote.toOfflineReadProgress(book.id, userId)
        readProgressRepository.save(progress)
    }

    private suspend fun copyProgress(bookId: KomgaBookId, remote: ReadProgress, userId: KomgaUserId) {
        val local = readProgressRepository.find(bookId, userId)
        if (local == null || local.lastModifiedDate <= remote.lastModified) {
            readProgressRepository.save(remote.toOfflineReadProgress(bookId, userId))
        }
    }

    /** What an import needs from Komga beyond the book itself, asked for outside any transaction. */
    private class RemoteParts(
        val media: OfflineMedia,
        val thumbnail: OfflineThumbnailBook?,
        val readProgress: OfflineReadProgress?,
    )

    private suspend fun fetch(book: KomgaBook, userId: KomgaUserId?, metadataOnly: Boolean): RemoteParts {
        // metadata-only books can't be read, so skip the per-page and epub reading data
        val media = if (metadataOnly) getOfflineMediaSummary(book) else getOfflineMedia(book)
        val thumbnail = chosenCover(
            chosen = { bookClient.getThumbnails(book.id).firstOrNull { it.selected } },
            load = { it.toOfflineThumbnailBook(bookClient.getThumbnail(it.bookId, it.id)) },
        )
        val readProgress = userId?.let { getReadProgress(book, it) }
        return RemoteParts(media, thumbnail, readProgress)
    }

    /** Saves [book] with what [fetch] got; no requests, so it can run inside a transaction. */
    private suspend fun save(
        book: KomgaBook,
        remote: RemoteParts,
        offlinePath: PlatformFile,
        fileModifiedDate: Instant,
        metadataOnly: Boolean = false,
    ): OfflineBook {
        val offlineBook = book.toOfflineBook(offlinePath, fileModifiedDate)
            .let { if (metadataOnly) it.toMetadataOnly() else it }
        bookRepository.save(offlineBook)
        bookMetadataRepository.save(book.metadata.toOfflineBookMetadata(book.id))
        mediaRepository.save(remote.media)
        remote.thumbnail?.let { thumbnailBookRepository.save(it) }
        remote.readProgress?.let { readProgressRepository.save(it) }

        taskEmitter.aggregateSeriesMetadata(book.seriesId)
        return offlineBook
    }

    private fun getOfflineMediaSummary(book: KomgaBook) = OfflineMedia(
        bookId = book.id,
        status = book.media.status,
        mediaType = book.media.mediaType,
        mediaProfile = book.media.mediaProfile,
        comment = book.media.comment,
        epubDivinaCompatible = book.media.epubDivinaCompatible,
        epubIsKepub = book.media.epubIsKepub,
        pageCount = book.media.pagesCount,
        pages = emptyList(),
        extension = null
    )

    private suspend fun getOfflineMedia(book: KomgaBook): OfflineMedia {
        val offlineBookPages = bookClient.getBookPages(book.id).map { it.toOfflineBookPage(book.id) }
        val mediaExtension = getMediaExtension(book)
        return OfflineMedia(
            bookId = book.id,
            status = book.media.status,
            mediaType = book.media.mediaType,
            mediaProfile = book.media.mediaProfile,
            comment = book.media.comment,
            epubDivinaCompatible = book.media.epubDivinaCompatible,
            epubIsKepub = book.media.epubIsKepub,
            pageCount = book.media.pagesCount,
            pages = offlineBookPages,
            extension = mediaExtension
        )
    }

    private suspend fun getMediaExtension(book: KomgaBook): MediaExtension? {
        if (book.media.mediaProfile != MediaProfile.EPUB) return null
        val positions = bookClient.getReadiumPositions(book.id).positions
        val manifest = bookClient.getWebPubManifest(book.id)
        return MediaExtensionEpub(
            toc = manifest.toc.map { it.toTocEntry() },
            landmarks = manifest.landmarks.map { it.toTocEntry() },
            pageList = manifest.pageList.map { it.toTocEntry() },
            isFixedLayout = manifest.isFixedLayout,
            positions = positions,
            manifest = manifest
        )
    }

    private suspend fun getReadProgress(book: KomgaBook, userId: KomgaUserId): OfflineReadProgress? {
        return when (book.media.mediaProfile) {
            MediaProfile.DIVINA, MediaProfile.PDF -> book.readProgress?.toOfflineReadProgress(book.id, userId)
            MediaProfile.EPUB -> getEpubReadProgress(book, userId)
            null -> null
        }
    }

    private suspend fun getEpubReadProgress(book: KomgaBook, userId: KomgaUserId): OfflineReadProgress? {
        val readProgress = book.readProgress ?: return null
        val locator = bookClient.getReadiumProgression(book.id)?.locator ?: return null
        return OfflineReadProgress(
            bookId = book.id,
            userId = userId,
            page = readProgress.page,
            completed = readProgress.completed,
            readDate = readProgress.readDate,
            deviceId = readProgress.deviceId,
            deviceName = readProgress.deviceName,
            locator = locator,
            createdDate = readProgress.created,
            lastModifiedDate = readProgress.lastModified,
            isOnKomga = true,
        )
    }

    private fun WPLink.toTocEntry(): EpubTocEntry {
        return EpubTocEntry(
            title = this.title ?: "",
            href = this.href,
            children = this.children.map { it.toTocEntry() }
        )
    }

    private fun ReadProgress.toOfflineReadProgress(bookId: KomgaBookId, userId: KomgaUserId) =
        OfflineReadProgress(
            bookId = bookId,
            userId = userId,
            page = this.page,
            completed = this.completed,
            readDate = this.readDate,
            deviceId = this.deviceId,
            deviceName = this.deviceName,
            locator = null,
            createdDate = this.created,
            lastModifiedDate = this.lastModified,
            isOnKomga = true,
        )

    private fun KomgaBookPage.toOfflineBookPage(id: KomgaBookId): OfflineBookPage {
        return OfflineBookPage(
            bookId = id,
            fileName = this.fileName,
            mediaType = this.mediaType,
            width = this.width,
            height = this.height,
            fileSize = this.sizeBytes,
        )
    }

    private fun KomgaBook.toOfflineBook(
        downloadPath: PlatformFile,
        localFileModifiedDate: Instant,
    ): OfflineBook =
        OfflineBook(
            id = this.id,
            seriesId = this.seriesId,
            libraryId = this.libraryId,
            name = this.name,
            number = this.number,
            size = this.size,
            deleted = this.deleted,
            fileHash = this.fileHash,
            oneshot = this.oneshot,
            url = this.url,
            created = this.created,
            lastModified = this.lastModified,
            sizeBytes = this.sizeBytes,
            remoteFileLastModified = this.fileLastModified,
            localFileLastModified = localFileModifiedDate,
            remoteUnavailable = false,
            fileDownloadPath = downloadPath,
        )
}
// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.plugins.ServerResponseException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komga.client.book.KomgaBook
import snd.komga.client.book.KomgaBookClient
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookMetadataUpdateRequest
import snd.komga.client.book.KomgaBookPage
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.book.KomgaBookThumbnail
import snd.komga.client.book.R2Positions
import snd.komga.client.book.R2Progression
import snd.komga.client.book.WPPublication
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort.KomgaBooksSort
import snd.komga.client.common.KomgaThumbnailId
import snd.komga.client.common.Page
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.readlist.KomgaReadList
import snd.komga.client.search.BookConditionBuilder

private val logger = KotlinLogging.logger("snd.komelia.api.RemoteBookApi")
private const val MAX_CONCURRENT_PAGE_REQUESTS = 2
private const val PAGE_RETRY_DELAY_MS = 750L

class RemoteBookApi(
    private val bookClient: KomgaBookClient,
    private val offlineBookRepository: OfflineBookRepository?,
) : KomgaBookApi {
    private val pageRequestLimit = Semaphore(MAX_CONCURRENT_PAGE_REQUESTS)

    override suspend fun getOne(bookId: KomgaBookId): KomeliaBook {
        val book = bookClient.getOne(bookId)
        return getKomeliaBook(book)
    }

    override suspend fun getBookList(
        conditionBuilder: BookConditionBuilder,
        fullTextSearch: String?,
        pageRequest: KomgaPageRequest?
    ): Page<KomeliaBook> {
        val booksPage = bookClient.getBookList(conditionBuilder, fullTextSearch, pageRequest?.inKomgasWords())
        return getKomeliaBookPage(booksPage)
    }

    override suspend fun getBookList(
        search: KomgaBookSearch,
        pageRequest: KomgaPageRequest?
    ): Page<KomeliaBook> {
        val booksPage = bookClient.getBookList(search, pageRequest?.inKomgasWords())
        return getKomeliaBookPage(booksPage)
    }

    override suspend fun getLatestBooks(pageRequest: KomgaPageRequest?): Page<KomeliaBook> {
        val booksPage = bookClient.getLatestBooks(pageRequest)
        return getKomeliaBookPage(booksPage)
    }

    override suspend fun getBooksOnDeck(
        libraryIds: List<KomgaLibraryId>?,
        pageRequest: KomgaPageRequest?
    ): Page<KomeliaBook> {
        val booksPage = bookClient.getBooksOnDeck(libraryIds, pageRequest)
        return getKomeliaBookPage(booksPage)
    }

    override suspend fun getDuplicateBooks(pageRequest: KomgaPageRequest?): Page<KomeliaBook> {
        val booksPage = bookClient.getDuplicateBooks(pageRequest)
        return getKomeliaBookPage(booksPage)
    }

    override suspend fun getBookSiblingPrevious(bookId: KomgaBookId): KomeliaBook? {
        val book = bookClient.getBookSiblingPrevious(bookId)
        return book?.let { getKomeliaBook(it) }

    }

    override suspend fun getBookSiblingNext(bookId: KomgaBookId): KomeliaBook? {
        val book = bookClient.getBookSiblingNext(bookId)
        return book?.let { getKomeliaBook(it) }
    }

    override suspend fun updateMetadata(
        bookId: KomgaBookId,
        request: KomgaBookMetadataUpdateRequest
    ) {
        bookClient.updateMetadata(bookId, request)
    }

    override suspend fun getBookPages(bookId: KomgaBookId): List<KomgaBookPage> {
        return bookClient.getBookPages(bookId)
    }

    override suspend fun analyze(bookId: KomgaBookId) {
        bookClient.analyze(bookId)
    }

    override suspend fun refreshMetadata(bookId: KomgaBookId) {
        bookClient.refreshMetadata(bookId)
    }

    override suspend fun markReadProgress(
        bookId: KomgaBookId,
        request: KomgaBookReadProgressUpdateRequest
    ) {
        bookClient.markReadProgress(bookId, request)
    }

    override suspend fun deleteReadProgress(bookId: KomgaBookId) {
        bookClient.deleteReadProgress(bookId)
    }

    override suspend fun deleteBook(bookId: KomgaBookId) {
        bookClient.deleteBook(bookId)
    }

    override suspend fun regenerateThumbnails(forBiggerResultOnly: Boolean) {
        bookClient.regenerateThumbnails(forBiggerResultOnly)
    }

    override suspend fun getDefaultThumbnail(bookId: KomgaBookId): ByteArray? {
        return bookClient.getDefaultThumbnail(bookId)
    }

    override suspend fun getThumbnail(bookId: KomgaBookId, thumbnailId: KomgaThumbnailId) =
        bookClient.getThumbnail(bookId, thumbnailId)

    override suspend fun getThumbnails(bookId: KomgaBookId): List<KomgaBookThumbnail> {
        return bookClient.getThumbnails(bookId)
    }

    override suspend fun uploadThumbnail(
        bookId: KomgaBookId,
        file: ByteArray,
        filename: String,
        selected: Boolean
    ): KomgaBookThumbnail {
        return bookClient.uploadThumbnail(
            bookId = bookId,
            file = file,
            filename = filename,
            selected = selected
        )
    }

    override suspend fun selectBookThumbnail(
        bookId: KomgaBookId,
        thumbnailId: KomgaThumbnailId
    ) {
        bookClient.selectThumbnail(bookId, thumbnailId)
    }

    override suspend fun deleteBookThumbnail(
        bookId: KomgaBookId,
        thumbnailId: KomgaThumbnailId
    ) {
        bookClient.deleteThumbnail(bookId, thumbnailId)
    }

    override suspend fun getAllReadListsByBook(bookId: KomgaBookId): List<KomgaReadList> {
        return bookClient.getAllReadListsByBook(bookId)
    }

    override suspend fun getPage(bookId: KomgaBookId, page: Int): ByteArray {
        // readers preload neighbouring pages in parallel; rendering pages (e.g. PDF) is memory heavy on the server
        // and many simultaneous requests can exhaust its heap. Limit concurrency and retry once on server errors.
        return pageRequestLimit.withPermit {
            try {
                bookClient.getPage(bookId, page)
            } catch (e: ServerResponseException) {
                logger.warn { "Server error loading page $page of book $bookId (${e.response.status}), retrying" }
                delay(PAGE_RETRY_DELAY_MS)
                bookClient.getPage(bookId, page)
            }
        }
    }

    override suspend fun getPageThumbnail(
        bookId: KomgaBookId,
        page: Int
    ): ByteArray {
        return bookClient.getPageThumbnail(bookId, page)
    }

    override suspend fun getReadiumProgression(bookId: KomgaBookId): R2Progression? {
        return bookClient.getReadiumProgression(bookId)
    }

    override suspend fun updateReadiumProgression(
        bookId: KomgaBookId,
        progression: R2Progression
    ) {
        bookClient.updateReadiumProgression(bookId, progression)
    }

    override suspend fun getReadiumPositions(bookId: KomgaBookId): R2Positions {
        return bookClient.getReadiumPositions(bookId)
    }

    override suspend fun getWebPubManifest(bookId: KomgaBookId): WPPublication {
        return bookClient.getWebPubManifest(bookId)
    }

    override suspend fun getBookEpubResource(
        bookId: KomgaBookId,
        resourceName: String
    ): ByteArray {
        return bookClient.getBookEpubResource(bookId, resourceName)
    }

    private suspend fun getKomeliaBook(book: KomgaBook): KomeliaBook {
        val offlineBook = offlineBookRepository?.find(book.id)
        return KomeliaBook(
            book = book,
            downloaded = offlineBook?.fileDownloaded == true,
            localFileLastModified = offlineBook?.takeIf { it.fileDownloaded }?.localFileLastModified,
            remoteFileUnavailable = offlineBook?.remoteUnavailable ?: false
        )
    }

    private suspend fun getKomeliaBookPage(bookPage: Page<KomgaBook>): Page<KomeliaBook> {
        val ids = bookPage.content.map { it.id }
        val offlineBooks = offlineBookRepository?.findIn(ids)?.associateBy { it.id } ?: emptyMap()
        val komeliaBooks = bookPage.content.map {
            val offlineBook = offlineBooks[it.id]
            KomeliaBook(
                book = it,
                downloaded = offlineBook?.fileDownloaded == true,
                localFileLastModified = offlineBook?.takeIf { it.fileDownloaded }?.localFileLastModified,
                remoteFileUnavailable = offlineBook?.remoteUnavailable ?: false
            )
        }
        return bookPage.toKomeliaBookPage(komeliaBooks)
    }
}

fun Page<KomgaBook>.toKomeliaBookPage(books: List<KomeliaBook>): Page<KomeliaBook> {
    return Page(
        content = books,
        pageable = this.pageable,
        totalElements = this.totalElements,
        totalPages = this.totalPages,
        last = this.last,
        number = this.number,
        sort = this.sort,
        first = this.first,
        numberOfElements = this.numberOfElements,
        size = this.size,
        empty = this.empty
    )
}

/**
 * fork (24 Dec): the client library asks for books by their pages in words Komga doesn't know, and those it ignores: a
 * row of Home in that order wasn't in order.
 */
private fun KomgaPageRequest.inKomgasWords(): KomgaPageRequest {
    val orders = (sort as? KomgaBooksSort)?.orders ?: return this
    if (orders.none { it.property == "metadata.pagesCount" }) return this
    return copy(sort = KomgaBooksSort(orders.map {
        if (it.property == "metadata.pagesCount") it.copy(property = "media.pagesCount") else it
    }))
}

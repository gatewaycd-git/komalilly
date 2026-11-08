package snd.komelia.api

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.flow.StateFlow
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookPage
import snd.komga.client.book.R2Positions
import snd.komga.client.book.WPPublication
import kotlin.coroutines.cancellation.CancellationException

private val logger = KotlinLogging.logger { }

/**
 * Serves book content (pages, epub resources) from locally downloaded files when available,
 * while delegating everything else (metadata, read progress) to the remote api.
 *
 * Local content is used when [preferLocal] is enabled or when the remote file is known to be unavailable.
 * Any failure to read local content falls back to the remote api.
 */
class LocalFirstBookApi(
    private val remote: KomgaBookApi,
    private val local: KomgaBookApi,
    private val offlineBookRepository: OfflineBookRepository,
    private val preferLocal: StateFlow<Boolean>,
) : KomgaBookApi by remote {

    override suspend fun getBookPages(bookId: KomgaBookId): List<KomgaBookPage> =
        localOrRemote(bookId, { local.getBookPages(bookId) }, { remote.getBookPages(bookId) })

    override suspend fun getPage(bookId: KomgaBookId, page: Int): ByteArray =
        localOrRemote(bookId, { local.getPage(bookId, page) }, { remote.getPage(bookId, page) })

    override suspend fun getPageThumbnail(bookId: KomgaBookId, page: Int): ByteArray =
        localOrRemote(bookId, { local.getPageThumbnail(bookId, page) }, { remote.getPageThumbnail(bookId, page) })

    override suspend fun getReadiumPositions(bookId: KomgaBookId): R2Positions =
        localOrRemote(bookId, { local.getReadiumPositions(bookId) }, { remote.getReadiumPositions(bookId) })

    override suspend fun getWebPubManifest(bookId: KomgaBookId): WPPublication =
        localOrRemote(bookId, { local.getWebPubManifest(bookId) }, { remote.getWebPubManifest(bookId) })

    override suspend fun getBookEpubResource(bookId: KomgaBookId, resourceName: String): ByteArray =
        localOrRemote(
            bookId,
            { local.getBookEpubResource(bookId, resourceName) },
            { remote.getBookEpubResource(bookId, resourceName) }
        )

    override suspend fun isContentLocal(bookId: KomgaBookId): Boolean {
        // local api reports whether this platform can read the book's format from the downloaded file
        return useLocal(bookId) && local.isContentLocal(bookId)
    }

    private suspend fun useLocal(bookId: KomgaBookId): Boolean {
        val offlineBook = try {
            offlineBookRepository.find(bookId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Failed to look up offline book $bookId" }
            null
        } ?: return false
        if (offlineBook.deleted) return false
        return preferLocal.value || offlineBook.remoteUnavailable
    }

    private suspend fun <T> localOrRemote(
        bookId: KomgaBookId,
        localCall: suspend () -> T,
        remoteCall: suspend () -> T,
    ): T {
        if (!useLocal(bookId)) return remoteCall()
        return try {
            localCall()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // catch Throwable: extractors may throw errors, not only exceptions, for unsupported content
            logger.warn(e) { "Failed to read local content for book $bookId, falling back to remote" }
            remoteCall()
        }
    }
}

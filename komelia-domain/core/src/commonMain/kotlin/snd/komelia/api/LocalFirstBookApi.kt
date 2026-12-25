// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.ResponseException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.heartbeat.isServerUnreachable
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.readprogress.placeForServer
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookPage
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.book.R2Progression
import snd.komga.client.book.R2Positions
import snd.komga.client.book.WPPublication
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.Page
import snd.komga.client.readlist.KomgaReadList
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private val logger = KotlinLogging.logger("snd.komelia.api.LocalFirstBookApi")

/**
 * Serves book content (pages, epub resources) from locally downloaded files when available,
 * while delegating everything else (metadata, read progress) to the remote api.
 *
 * Local content is used when [preferLocal] is enabled or when the remote file is known to be unavailable.
 * Any failure to read local content falls back to the remote api; the book then streams from the server
 * for a few minutes, after which the file is tried again, and the user is notified once.
 */
class LocalFirstBookApi(
    private val remote: KomgaBookApi,
    private val local: KomgaBookApi,
    private val offlineBookRepository: OfflineBookRepository,
    private val preferLocal: StateFlow<Boolean>,
    private val notifications: AppNotifications? = null,
    /** fork: the device's copy of a kept book's progress, updated after Komga's (see [ProgressMirror]) */
    private val progressMirror: ProgressMirror? = null,
    /**
     * fork: this server's downloads, read as its own account (another server's books aren't in the shown server's
     * account's libraries); [local] when there is no other
     */
    private val serverDownloads: suspend () -> KomgaBookApi? = { local },
    private val time: TimeSource.WithComparableMarks = TimeSource.Monotonic,
) : KomgaBookApi by remote {
    private val localReadFailures = MutableStateFlow<Map<KomgaBookId, TimeMark>>(emptyMap())

    /** fork: how many pages each book opened has in the downloaded copy, and in the file Komga has. */
    private val copyPages = MutableStateFlow<Map<KomgaBookId, Int>>(emptyMap())
    private val serverPages = MutableStateFlow<Map<KomgaBookId, Int>>(emptyMap())

    /** fork (25 Dec): when the server last let a book kept here wait in vain, see [inTime] */
    private val silentSince = MutableStateFlow<TimeMark?>(null)
    private val placeToldFor = MutableStateFlow<TimeMark?>(null)

    private companion object {
        /** A downloaded file that couldn't be read is tried again after this long. */
        val LOCAL_RETRY_AFTER = 5.minutes

        /** How long a book kept here waits for the server; a server that hangs takes half a minute to fail. */
        val PATIENCE = 5.seconds

        /** After waiting in vain nothing waits again for this long; the app has noticed by then that it is down. */
        val SILENT_FOR = 20.seconds
    }

    /** The server didn't answer, or not in time, and the device can answer or keep it instead. */
    private class ServerSilentException : Exception()

    private class Answer<T>(val value: T)

    /**
     * fork (25 Dec): [call] to the server for a book that is read from this device, which can go on without it: opening
     * one while the server hung took half a minute, and one that couldn't be reached failed. For any other book as
     * long as it takes.
     */
    private suspend fun <T> inTime(bookId: KomgaBookId, call: suspend () -> T): T {
        if (!useLocal(bookId)) return call()
        if (silentSince.value?.let { it.elapsedNow() < SILENT_FOR } == true) throw ServerSilentException()
        val answer = try {
            withTimeoutOrNull(PATIENCE) { Answer(call()) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // an error of the server's own is said, as before
            if (e is ResponseException || !isServerUnreachable(e)) throw e
            logger.warn(e) { "The server can't be reached; book $bookId goes on with the device's own" }
            null
        }
        silentSince.value = if (answer == null) time.markNow() else null
        return (answer ?: throw ServerSilentException()).value
    }

    override suspend fun getBookPages(bookId: KomgaBookId): List<KomgaBookPage> =
        localOrRemote(
            bookId,
            { local.getBookPages(bookId).also { pages -> copyPages.update { it + (bookId to pages.size) } } },
            { remote.getBookPages(bookId) },
        )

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

    /**
     * fork: a downloaded book Komga no longer has (its trash emptied) is still read from the device: its details come
     * from the device's copy, where asking Komga would only say "not found" and the reader could not open it.
     */
    override suspend fun getOne(bookId: KomgaBookId): KomeliaBook =
        fromDeviceWhenGone(
            bookId,
            { local.getOne(bookId) },
            { remote.getOne(bookId).also { book -> serverPages.update { it + (bookId to book.media.pagesCount) } } },
        )

    // the reader asks these too; Komga answers them for a book it deleted with "not found" or a server error
    override suspend fun getBookSiblingPrevious(bookId: KomgaBookId): KomeliaBook? =
        fromDeviceWhenGone(bookId, { local.getBookSiblingPrevious(bookId) }, { remote.getBookSiblingPrevious(bookId) })

    override suspend fun getBookSiblingNext(bookId: KomgaBookId): KomeliaBook? =
        fromDeviceWhenGone(bookId, { local.getBookSiblingNext(bookId) }, { remote.getBookSiblingNext(bookId) })

    // the device keeps the cover of each downloaded book
    override suspend fun getDefaultThumbnail(bookId: KomgaBookId): ByteArray? =
        fromDeviceWhenGone(bookId, { local.getDefaultThumbnail(bookId) }, { remote.getDefaultThumbnail(bookId) })

    override suspend fun getReadiumProgression(bookId: KomgaBookId): R2Progression? =
        fromDeviceWhenGone(
            bookId,
            { local.getReadiumProgression(bookId).also { tellOfDevicesPlace() } },
            { remote.getReadiumProgression(bookId) },
        )

    /** Once for each time the server is silent: it may know of a place read up to elsewhere. */
    private fun tellOfDevicesPlace() {
        val silent = silentSince.value ?: return
        if (placeToldFor.getAndUpdate { silent } === silent) return
        notifications?.add(
            AppNotification.Normal("The server isn't answering. The book opens at the place this device has.")
        )
    }

    override suspend fun getAllReadListsByBook(bookId: KomgaBookId): List<KomgaReadList> =
        fromDeviceWhenGone(bookId, { local.getAllReadListsByBook(bookId) }, { remote.getAllReadListsByBook(bookId) })

    /**
     * fork: when Komga lists nothing, the books downloaded here that match: a series Komga deleted still lists the
     * books kept on this device (its page asks for its downloads, see SeriesBooksState).
     */
    override suspend fun getDownloadedBookList(
        search: KomgaBookSearch,
        pageRequest: KomgaPageRequest?,
    ): Page<KomeliaBook> {
        val listed = remote.getDownloadedBookList(search, pageRequest)
        if (listed.content.isNotEmpty() || (pageRequest?.pageIndex ?: 0) > 0) return listed
        val kept = try {
            val downloads = serverDownloads() ?: return listed
            downloads.getDownloadedBookList(search, pageRequest)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Couldn't list the books downloaded here" }
            return listed
        }
        return if (kept.content.isEmpty()) listed else kept
    }

    /** The device answers for a downloaded book Komga no longer has, or doesn't answer for; otherwise Komga. */
    private suspend fun <T> fromDeviceWhenGone(
        bookId: KomgaBookId,
        deviceCall: suspend () -> T,
        serverCall: suspend () -> T,
    ): T {
        if (keptOnlyHere(bookId)) return deviceCall()
        return try {
            inTime(bookId, serverCall)
        } catch (_: ServerSilentException) {
            deviceCall()
        } catch (e: ClientRequestException) {
            // the device may not have heard yet that the book is gone
            if (e.response.status != HttpStatusCode.NotFound || keptCopy(bookId) == null) throw e
            deviceCall()
        }
    }

    override suspend fun markReadProgress(bookId: KomgaBookId, request: KomgaBookReadProgressUpdateRequest) {
        val toSend = forServer(bookId, request)
        val isOnKomga = toSend != null && toServerUnlessGone(bookId) { remote.markReadProgress(bookId, toSend) }
        mirror(bookId) { it.marked(bookId, request, isOnKomga) }
    }

    /** [request], with a page of a downloaded copy longer than Komga's file now told as [placeForServer] says. */
    private suspend fun forServer(
        bookId: KomgaBookId,
        request: KomgaBookReadProgressUpdateRequest,
    ): KomgaBookReadProgressUpdateRequest? {
        val page = request.page ?: return request
        val copy = copyPages.value[bookId] ?: return request
        val server = serverPages.value[bookId] ?: return request
        if (copy <= server || !useLocal(bookId)) return request
        return placeForServer(page, isFinished = page >= copy, serverPages = server)
    }

    override suspend fun updateReadiumProgression(bookId: KomgaBookId, progression: R2Progression) {
        val isOnKomga = toServerUnlessGone(bookId) { remote.updateReadiumProgression(bookId, progression) }
        mirror(bookId) { it.progression(bookId, progression, isOnKomga) }
    }

    override suspend fun deleteReadProgress(bookId: KomgaBookId) {
        // taken away on the device only, the server's would come back with the next sync
        toServerUnlessGone(bookId, canKeep = false) { remote.deleteReadProgress(bookId) }
        mirror(bookId) { it.deleted(bookId) }
    }

    /**
     * fork: progress of a downloaded book Komga no longer has is kept on the device only (see [mirror]); Komga would
     * refuse it with "not found", and that failed the reader's every page turn. Answers whether Komga took it.
     * (25 Dec) So is progress the server didn't take in time; it is sent with the next sync, if it is the newest then.
     */
    private suspend fun toServerUnlessGone(
        bookId: KomgaBookId,
        canKeep: Boolean = true,
        call: suspend () -> Unit,
    ): Boolean {
        if (keptOnlyHere(bookId)) return false
        try {
            if (canKeep && progressMirror != null) inTime(bookId, call) else call()
            return true
        } catch (_: ServerSilentException) {
            return false
        } catch (e: ClientRequestException) {
            if (e.response.status != HttpStatusCode.NotFound || keptCopy(bookId) == null) throw e
            logger.info { "Book $bookId is gone from the server; its progress is kept on this device only" }
            return false
        }
    }

    /** The downloaded copy of [bookId], if there is one on this device. */
    private suspend fun keptCopy(bookId: KomgaBookId) = try {
        offlineBookRepository.find(bookId)?.takeIf { it.fileDownloaded }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.warn(e) { "Failed to look up offline book $bookId" }
        null
    }

    /** Downloaded, and already known to be gone from the server. */
    private suspend fun keptOnlyHere(bookId: KomgaBookId) = keptCopy(bookId)?.remoteUnavailable == true

    /** After Komga took the change: the same on the device, for a book kept there. Never fails the call. */
    private suspend fun mirror(bookId: KomgaBookId, call: suspend (ProgressMirror) -> Unit) {
        val mirror = progressMirror ?: return
        try {
            val kept = offlineBookRepository.find(bookId) ?: return
            // fork: a downloaded book keeps its progress here even when Komga marks it Unavailable
            if (kept.fileDownloaded || !kept.deleted) call(mirror)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Couldn't keep the device's progress for book $bookId in step" }
        }
    }

    override suspend fun isContentLocal(bookId: KomgaBookId): Boolean {
        // local api reports whether this platform can read the book's format from the downloaded file
        return useLocal(bookId) && local.isContentLocal(bookId)
    }

    private suspend fun useLocal(bookId: KomgaBookId): Boolean {
        // fork (12 Dec): not for good: the book may have been downloaded again, or its card put back
        val failedAt = localReadFailures.value[bookId]
        if (failedAt != null && failedAt.elapsedNow() < LOCAL_RETRY_AFTER) return false
        val offlineBook = try {
            offlineBookRepository.find(bookId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Failed to look up offline book $bookId" }
            null
        } ?: return false
        if (!offlineBook.fileDownloaded) return false
        // fork: "deleted" is Komga's Unavailable (its file is gone): the downloaded file is then the only one there is
        return preferLocal.value || offlineBook.remoteUnavailable || offlineBook.deleted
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
            onLocalReadFailure(bookId)
            remoteCall()
        }
    }

    private fun onLocalReadFailure(bookId: KomgaBookId) {
        val previous = localReadFailures.getAndUpdate { it + (bookId to time.markNow()) }
        if (bookId !in previous) {
            notifications?.add(AppNotification.Normal("Couldn't read downloaded copy, streaming from server"))
        }
    }
}

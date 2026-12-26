// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import snd.komelia.offline.sync.model.LoggedEvent
import snd.komelia.offline.isUnreadableAnswer
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import snd.komelia.offline.komgacopy.KomgaCopySync
import snd.komelia.offline.series.actions.SeriesDeleteAction
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode
import io.ktor.http.plus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import snd.komelia.offline.book.actions.BookKomgaImportAction
import snd.komelia.offline.book.actions.BookMarkRemoteDeletedAction
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.library.actions.LibraryKomgaImportAction
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.series.actions.SeriesKomgaImportAction
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komelia.offline.server.repository.OfflineMediaServerRepository
import snd.komelia.offline.sync.actions.SyncReadProgressAction
import snd.komelia.offline.sync.model.OfflineLogEntry.Companion.logError
import snd.komelia.offline.sync.repository.LogJournalRepository
import snd.komelia.offline.user.actions.UserKomgaImportAction
import snd.komelia.offline.user.model.OfflineUser
import snd.komga.client.book.KomgaBookClient
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryClient
import snd.komga.client.series.KomgaSeries
import snd.komga.client.series.KomgaSeriesClient
import snd.komga.client.user.KomgaUser
import snd.komga.client.user.KomgaUserId
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay


private val logger = KotlinLogging.logger("snd.komelia.offline.sync.SyncManager")

/** A sync that keeps failing (a book the server refuses, say) is left until the next sign-in. */
private const val TRIES = 8
private val RETRY_AT_MOST = 30.minutes

class SyncManager(
    onlineUser: StateFlow<KomgaUser?>,
    private val bookClient: KomgaBookClient,
    private val seriesClient: KomgaSeriesClient,
    private val libraryClient: KomgaLibraryClient,

    private val libraryRepository: OfflineLibraryRepository,
    private val seriesRepository: OfflineSeriesRepository,
    private val bookRepository: OfflineBookRepository,
    private val mediaServerRepository: OfflineMediaServerRepository,
    private val logJournalRepository: LogJournalRepository,

    private val userSaveAction: UserKomgaImportAction,
    private val libraryImportAction: LibraryKomgaImportAction,
    private val seriesImportAction: SeriesKomgaImportAction,
    private val bookImportAction: BookKomgaImportAction,
    private val bookMarkDeletedAction: BookMarkRemoteDeletedAction,
    private val syncReadProgressAction: SyncReadProgressAction,
    private val seriesDeleteAction: SeriesDeleteAction,
    /** fork: makes the Komga copy after the usual sync, the first time */
    private val komgaCopySync: KomgaCopySync? = null,
    /** fork (several servers): ends with the server's connection */
    coroutineScope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob()),
    /** fork: how long after a failed sync it's tried again; doubled each time up to [RETRY_AT_MOST] */
    private val retryAfter: Duration = 30.seconds,
) {

    init {
        coroutineScope.launch {
            // fork: going offline (null) stops a running sync and every sign-in starts a new one. One sync after
            // another used to miss a sign-in made while a sync was still running (the same user again, folded into
            // it), so progress read offline in between waited for the next sign-in
            onlineUser.collectLatest { user ->
                if (user == null) return@collectLatest
                syncUntilDone(user)
            }
        }
    }

    /**
     * fork: a sync that fails is tried again while [user] stays signed in. A connection lost for a moment never counts
     * as the server being down, so nothing else would start it again, and progress read offline stayed here.
     */
    private suspend fun syncUntilDone(user: KomgaUser) {
        var wait = retryAfter
        repeat(TRIES) {
            if (sync(user)) return
            delay(wait)
            wait = (wait * 2).coerceAtMost(RETRY_AT_MOST)
        }
        logger.warn { "Sync given up until the next sign-in" }
    }

    /** Whether everything went through; a failure is logged (it used to end all syncing until the app restarted). */
    private suspend fun sync(user: KomgaUser): Boolean = try {
        doSync(user)
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        logger.warn(e) { "Sync failed" }
        logJournalRepository.logError(e, LoggedEvent.SYNC_FAILED)
        false
    }

    private suspend fun doSync(
        onlineUser: KomgaUser,
    ): Boolean {

        val progressSent = syncReadProgressAction.execute(onlineUser)
        catchUpSeriesSiblings(onlineUser)
        syncDataToLocal(onlineUser)
        // after the progress made offline went up, so the copy brings back what Komga has now
        komgaCopySync?.syncIfNeeded(onlineUser)
        return progressSent
    }

    /**
     * Lists the other books of partly downloaded series that are missing locally, e.g. series downloaded before
     * siblings were stored. Runs on every sync but only asks the server about series whose local book count is
     * short of the series' total, so complete series cost nothing.
     */
    private suspend fun catchUpSeriesSiblings(onlineUser: KomgaUser) {
        val server = mediaServerRepository.findByUserId(onlineUser.id) ?: return
        for (library in libraryRepository.findAllByMediaServer(server.id)) {
            for (series in seriesRepository.findAllByLibraryId(library.id)) {
                // a series left without any books (e.g. from deleting its last download before that removed the
                // series too) would be listed offline as an empty series
                if (bookRepository.findAll(series.id).isEmpty()) {
                    try {
                        seriesDeleteAction.execute(series.id, unlessDownloaded = true)
                    } catch (e: Exception) {
                        currentCoroutineContext().ensureActive()
                        logger.catching(e)
                    }
                    continue
                }
                val books = bookRepository.findAllNotDeleted(series.id)
                if (books.none { it.fileDownloaded } || books.size >= series.bookCount) continue
                try {
                    bookImportAction.importSeriesSiblings(series.id, onlineUser.id)
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    logger.catching(e)
                }
            }
        }
    }

    private suspend fun syncDataToLocal(onlineUser: KomgaUser) {
        val newSyncDate = Clock.System.now()
        val server = mediaServerRepository.findByUserId(onlineUser.id) ?: return
        // fork: this server's own date; one date for all of them skipped every server synced after the first
        val lastSyncDate = server.dataSyncDate

        // sync all data at most every 6 hours
        if (lastSyncDate != null && lastSyncDate.plus(6.hours) > newSyncDate) {
            return
        }

        if (onlineUser.id != OfflineUser.ROOT) {
            userSaveAction.execute(onlineUser, server.id)
        }

        val localLibraries = libraryRepository.findAllByMediaServer(server.id)
        for (library in localLibraries) {
            try {
                val remoteLibrary = libraryClient.getLibrary(library.id)
                libraryImportAction.execute(remoteLibrary, server.id)
                syncSeriesData(remoteLibrary, onlineUser.id)
            } catch (e: ClientRequestException) {
                logger.catching(e)
                if (e.response.status == HttpStatusCode.NotFound) {
                    bookRepository.findAllIdsByLibraryId(library.id).forEach { bookMarkDeletedAction.execute(it) }
                }
                logJournalRepository.logError(e, LoggedEvent.LIBRARY_IMPORT_FAILED, library.name)
            }
        }

        mediaServerRepository.setDataSyncDate(server.id, newSyncDate)
    }

    private suspend fun syncSeriesData(library: KomgaLibrary, userId: KomgaUserId) {
        val series = seriesRepository.findAllByLibraryId(library.id)
        for (offlineSeries in series) {
            // fork: series with nothing downloaded are the Komga copy, which keeps itself current; asking Komga about
            // each of them here would cost a request per series and book every 6 hours
            if (bookRepository.findAll(offlineSeries.id).none { it.fileDownloaded }) continue
            try {
                val remoteSeries = seriesClient.getOneSeries(offlineSeries.id)
                seriesImportAction.execute(remoteSeries)
                syncBookData(remoteSeries, userId)
            } catch (e: ClientRequestException) {
                logger.catching(e)
                if (e.response.status == HttpStatusCode.NotFound) {
                    bookRepository.findAllIdsBySeriesId(offlineSeries.id).forEach { bookMarkDeletedAction.execute(it) }
                }
                logJournalRepository.logError(e, LoggedEvent.SERIES_IMPORT_FAILED, offlineSeries.name)
            } catch (e: Exception) {
                // fork: one series this app can't read leaves the rest of the sync to go on; anything else ends it
                currentCoroutineContext().ensureActive()
                if (!isUnreadableAnswer(e)) throw e
                logJournalRepository.logError(e, LoggedEvent.SERIES_IMPORT_FAILED, offlineSeries.name)
            }
        }
    }

    private suspend fun syncBookData(series: KomgaSeries, userId: KomgaUserId) {
        val books = bookRepository.findAllNotDeleted(series.id)
        // fork: the series' books in one request, used for every book and for the new ones below. It used to be a
        // request per book every 6 hours, then the series' list again for books added since
        val remoteBooks = bookImportAction.listSeriesBooks(series.id)
        // Komga removes a series with no books left, so an empty list for a series it still has is a hiccup, not
        // every book deleted: change nothing this time
        if (remoteBooks.isEmpty()) return
        val remoteById = remoteBooks.associateBy { it.id }
        for (localBook in books) {
            val remoteBook = remoteById[localBook.id]
            if (remoteBook == null) {
                // gone from Komga (asking for it alone answered 404): keep it, marked gone
                val gone = IllegalStateException("not on the server")
                logJournalRepository.logError(gone, LoggedEvent.BOOK_IMPORT_FAILED, localBook.name)
                bookMarkDeletedAction.execute(localBook.id)
                continue
            }
            try {
                if (localBook.fileDownloaded) {
                    bookImportAction.execute(
                        book = remoteBook,
                        offlinePath = localBook.fileDownloadPath,
                        userId = userId,
                        localFileModifiedDate = localBook.localFileLastModified
                    )
                } else {
                    bookImportAction.importMetadataOnly(remoteBook, userId)
                }
            } catch (e: ClientRequestException) {
                logger.catching(e)
                logJournalRepository.logError(e, LoggedEvent.BOOK_IMPORT_FAILED, localBook.name)
                if (e.response.status == HttpStatusCode.NotFound) {
                    bookMarkDeletedAction.execute(localBook.id)
                }
            }
        }

        // pick up books added to the series on the server since the last sync
        if (books.any { it.fileDownloaded }) {
            try {
                bookImportAction.importSeriesSiblings(remoteBooks, userId)
            } catch (e: ClientRequestException) {
                logger.catching(e)
                logJournalRepository.logError(e, LoggedEvent.SERIES_BOOKS_IMPORT_FAILED, series.name)
            }
        }
    }
}
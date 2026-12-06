// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.komgacopy

import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import snd.komelia.offline.book.actions.BookKomgaImportAction
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.readprogress.OfflineReadProgressRepository
import snd.komelia.offline.series.actions.SeriesAggregateBookMetadataAction
import snd.komelia.offline.series.actions.SeriesKomgaImportAction
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komga.client.book.KomgaBook
import snd.komga.client.book.KomgaBookClient
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryClient
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesClient
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.user.KomgaUser
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val logger = KotlinLogging.logger("snd.komelia.offline.komgacopy.KomgaCopyLiveUpdates")

/**
 * Keeps the Komga copy current while the app is open and online, from Komga's own live events (the server's, not
 * the app's): books, series and libraries added, changed or deleted, and reading progress. Events are gathered for
 * [window] and applied together, so a page turn or a scan costs one request per item at most; more than
 * [bulkLimit] changed books or series at once (a scan) becomes a [KomgaCopySync] catch-up instead.
 *
 * A deletion on Komga never deletes a download: downloaded books stay, marked as gone from the server; only what
 * has nothing downloaded leaves the copy.
 */
class KomgaCopyLiveUpdates(
    private val copySync: KomgaCopySync,
    private val libraryClient: KomgaLibraryClient,
    private val seriesClient: KomgaSeriesClient,
    private val bookClient: KomgaBookClient,
    private val libraryRepository: OfflineLibraryRepository,
    private val seriesRepository: OfflineSeriesRepository,
    private val readProgressRepository: OfflineReadProgressRepository,
    private val seriesImport: SeriesKomgaImportAction,
    private val bookImport: BookKomgaImportAction,
    private val aggregate: SeriesAggregateBookMetadataAction,
    private val removal: KomgaCopyRemoval,
    /** The signed-in Komga user; null while offline. */
    private val onlineUser: StateFlow<KomgaUser?>,
    private val window: Duration = 1.seconds,
    private val bulkLimit: Int = 50,
    /** Ends with the server's connection (several servers). */
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob()),
) {

    /** Listens to [serverEvents] (Komga's live events) until [scope] ends. */
    fun start(serverEvents: Flow<KomgaEvent>): Job {
        val queue = Channel<KomgaEvent>(Channel.UNLIMITED)
        scope.launch { serverEvents.collect { queue.send(it) } }
        return scope.launch {
            while (true) {
                val first = queue.receive()
                delay(window)
                val batch = Batch()
                batch.add(first)
                while (true) batch.add(queue.tryReceive().getOrNull() ?: break)
                if (batch.isEmpty()) continue
                runCatching { apply(batch) }.onFailure { e ->
                    if (e is CancellationException) throw e
                    logger.warn(e) { "Applying Komga's changes to the copy failed" }
                }
            }
        }
    }

    /** Applies the events gathered so far; also the way tests drive this without waiting. */
    suspend fun apply(events: List<KomgaEvent>) = apply(Batch().apply { events.forEach(::add) })

    /** What a group of events asks for, each item once. */
    private class Batch {
        val libraries = linkedSetOf<KomgaLibraryId>()
        val deletedLibraries = linkedSetOf<KomgaLibraryId>()
        val series = linkedSetOf<KomgaSeriesId>()
        val deletedSeries = linkedSetOf<KomgaSeriesId>()
        val books = linkedSetOf<KomgaBookId>()
        val deletedBooks = linkedSetOf<KomgaBookId>()
        val progressChanged = mutableListOf<KomgaEvent.ReadProgressChanged>()
        val progressDeleted = mutableListOf<KomgaEvent.ReadProgressDeleted>()

        /** Only events the copy ignores (task queue, thumbnails, collections...). */
        fun isEmpty() = libraries.isEmpty() && deletedLibraries.isEmpty() && series.isEmpty() &&
            deletedSeries.isEmpty() && books.isEmpty() && deletedBooks.isEmpty() &&
            progressChanged.isEmpty() && progressDeleted.isEmpty()

        fun add(event: KomgaEvent) {
            when (event) {
                is KomgaEvent.LibraryAdded -> libraries += event.libraryId
                is KomgaEvent.LibraryChanged -> libraries += event.libraryId
                is KomgaEvent.LibraryDeleted -> deletedLibraries += event.libraryId
                is KomgaEvent.SeriesAdded -> series += event.seriesId
                is KomgaEvent.SeriesChanged -> series += event.seriesId
                is KomgaEvent.SeriesDeleted -> deletedSeries += event.seriesId
                is KomgaEvent.BookAdded -> books += event.bookId
                is KomgaEvent.BookChanged -> books += event.bookId
                is KomgaEvent.BookDeleted -> deletedBooks += event.bookId
                // the book, fetched again, carries the new progress (the user is checked when applying)
                is KomgaEvent.ReadProgressChanged -> progressChanged += event
                is KomgaEvent.ReadProgressDeleted -> progressDeleted += event
                else -> {}
            }
        }
    }

    private suspend fun apply(batch: Batch) {
        val user = onlineUser.value ?: return
        if (copySync.keptCopyServer() == null) return
        // fork: only this user's progress; Komga sends every user's page turns, and each cost a request
        batch.books += batch.progressChanged.filter { it.userId == user.id }.map { it.bookId }
        val ownProgressDeleted = batch.progressDeleted.filter { it.userId == user.id }.map { it.bookId }
        // a scan: the paged catch-up reads the changes cheaper than one request each
        val bulk = batch.books.size > bulkLimit || batch.series.size > bulkLimit
        if (bulk) copySync.syncIfNeeded(user)

        copySync.exclusive {
            val server = copySync.keptCopyServer() ?: return@exclusive
            val touched = mutableSetOf<KomgaSeriesId>()
            val gone = if (bulk) Gone() else refetch(batch, user, server, touched)
            // marked unread on Komga (or by this app online): offline progress was sent before going online
            ownProgressDeleted.filter { it !in batch.books }.forEach { readProgressRepository.delete(it, user.id) }

            (batch.deletedBooks + gone.books).forEach { removal.removeBook(it, server) }
            (batch.deletedSeries + gone.series).forEach { removal.removeSeries(it, server) }
            batch.deletedLibraries.forEach { removal.removeLibrary(it, server) }
            touched.filter { seriesRepository.find(it) != null }.forEach { aggregate.execute(it) }
            copySync.announce(touched, emptyList())
            logger.info {
                "Komga copy updated live: ${batch.books.size} books, ${batch.series.size} series, " +
                    "${batch.deletedBooks.size + batch.deletedSeries.size + batch.deletedLibraries.size} deletions" +
                    if (bulk) " (by catch-up)" else ""
            }
        }
    }

    /** Items Komga no longer has (deleted since the event), which go the way of a deletion. */
    private class Gone {
        val series = mutableSetOf<KomgaSeriesId>()
        val books = mutableSetOf<KomgaBookId>()
    }

    /** Fetches the changed libraries, series and books again and copies them. */
    private suspend fun refetch(
        batch: Batch,
        user: KomgaUser,
        server: OfflineMediaServerId,
        touched: MutableSet<KomgaSeriesId>,
    ): Gone {
        val gone = Gone()
        for (id in batch.libraries) {
            fetchOrNull { libraryClient.getLibrary(id) }?.let { copySync.importLibrary(it, server) }
        }
        val others = copySync.itemsOfOtherServers(server)
        for (id in batch.series - batch.deletedSeries) {
            val series = fetchOrNull { seriesClient.getOneSeries(id) }
            if (series == null) gone.series += id
            else if (others.has(series)) continue
            else seriesImport.execute(series, withThumbnail = false)
            touched += id
        }
        val books = (batch.books - batch.deletedBooks).mapNotNull { id ->
            fetchOrNull { bookClient.getOne(id) }.also { if (it == null) gone.books += id }
        }
        importBooks(books.filterNot { others.has(it) }, user, server, touched)
        return gone
    }

    private suspend fun importBooks(
        books: List<KomgaBook>,
        user: KomgaUser,
        server: OfflineMediaServerId,
        touched: MutableSet<KomgaSeriesId>,
    ) {
        if (books.isEmpty()) return
        for (book in books) {
            if (libraryRepository.find(book.libraryId) == null) {
                fetchOrNull { libraryClient.getLibrary(book.libraryId) }?.let { copySync.importLibrary(it, server) }
            }
            if (book.seriesId !in touched && seriesRepository.find(book.seriesId) == null) {
                fetchOrNull { seriesClient.getOneSeries(book.seriesId) }
                    ?.let { seriesImport.execute(it, withThumbnail = false) }
            }
        }
        bookImport.importCopy(books, user.id, updateDownloadedProgress = true)
        touched += books.map { it.seriesId }
    }

    /** [fetch]'s answer, or null when Komga no longer has the item (deleted since the event). */
    private suspend fun <T> fetchOrNull(fetch: suspend () -> T): T? = try {
        fetch()
    } catch (e: ClientRequestException) {
        if (e.response.status != HttpStatusCode.NotFound) throw e
        null
    }
}

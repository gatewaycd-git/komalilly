// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.komgacopy

import io.ktor.client.plugins.ResponseException
import io.ktor.http.HttpStatusCode
import snd.komelia.offline.isUnreadableAnswer
import snd.komelia.offline.user.repository.OfflineUserRepository
import snd.komelia.offline.library.actions.OtherServersLibraryException
import snd.komga.client.library.KomgaLibrary
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import snd.komelia.offline.book.actions.BookKomgaImportAction
import snd.komelia.offline.library.actions.LibraryKomgaImportAction
import snd.komelia.offline.server.actions.MediaServerSaveAction
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komelia.offline.server.repository.OfflineMediaServerRepository
import snd.komelia.offline.series.actions.SeriesAggregateBookMetadataAction
import snd.komelia.offline.series.actions.SeriesKomgaImportAction
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komga.client.book.KomgaBookId
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komelia.offline.user.actions.UserKomgaImportAction
import snd.komga.client.book.KomgaBookClient
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.book.KomgaBook
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
import snd.komga.client.common.KomgaSort.KomgaBooksSort
import snd.komga.client.common.KomgaSort.KomgaSeriesSort
import snd.komga.client.common.Page
import snd.komga.client.library.KomgaLibraryClient
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesClient
import snd.komga.client.series.KomgaSeries
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesSearch
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.user.KomgaUser
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

private val logger = KotlinLogging.logger("snd.komelia.offline.komgacopy.KomgaCopySync")

/** Up to this many changed series are announced one by one; more, one per library. */
private const val ANNOUNCE_EACH_UP_TO = 50

/**
 * Fills the Komga copy: every library, series and book the signed-in user can see, as details only (no covers, no
 * page lists), a page of [pageSize] at a time. Runs once per server when the copy is switched on and has never been
 * made. After that, each sync is a [catchUp] (only what Komga changed since the last one), and once a day an
 * [existenceCheck] (the whole list again, and what Komga deleted). Downloads and their
 * details are left as they are.
 */
class KomgaCopySync(
    private val libraryClient: KomgaLibraryClient,
    private val seriesClient: KomgaSeriesClient,
    private val bookClient: KomgaBookClient,
    private val serverSave: MediaServerSaveAction,
    private val userImport: UserKomgaImportAction,
    private val libraryImport: LibraryKomgaImportAction,
    private val seriesImport: SeriesKomgaImportAction,
    private val bookImport: BookKomgaImportAction,
    private val aggregate: SeriesAggregateBookMetadataAction,
    private val seriesRepository: OfflineSeriesRepository,
    private val libraryRepository: OfflineLibraryRepository,
    private val bookRepository: OfflineBookRepository,
    private val removal: KomgaCopyRemoval,
    private val servers: OfflineMediaServerRepository,
    private val users: OfflineUserRepository,
    private val copyStates: KomgaCopyStateRepository,
    private val settings: OfflineSettingsRepository,
    private val komgaEvents: MutableSharedFlow<KomgaEvent>,
    /** The signed-in server's address (the copy belongs to that server). */
    private val serverUrl: StateFlow<String>,
    private val pageSize: Int = 500,
    /** Pages of a catch-up, which usually finds a handful of changes. */
    private val catchUpPageSize: Int = 100,
    /**
     * How far before the last catch-up the next one starts looking. Komga's dates come from the server's clock and
     * the last catch-up's from the device's, which can differ; looking again at a few items costs nothing.
     */
    private val catchUpOverlap: Duration = 1.hours,
    /** How often the whole list is read again, refreshing every detail and finding what Komga deleted. */
    private val existenceCheckEvery: Duration = 24.hours,
    private val clock: Clock = Clock.System,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob()),
) {
    /** A copy being made: what is being read, and how far along. */
    data class Progress(val step: Step, val done: Int, val total: Int)
    enum class Step { SERIES, BOOKS }

    private val mutableProgress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = mutableProgress.asStateFlow()
    private val mutex = Mutex()

    /**
     * [syncIfNeeded] in the background, outliving the screen that asked (the switch was just turned on, or
     * pull-to-refresh); failures are only logged.
     */
    fun startIfNeeded(user: KomgaUser): Job = scope.launch {
        runCatching { syncIfNeeded(user) }.onFailure { e ->
            if (e is CancellationException) throw e
            logger.warn(e) { "Making the Komga copy failed" }
        }
    }

    /**
     * Brings the copy of [user]'s server up to date if the switch is on: makes it the first time, afterwards
     * catches up with what changed. Runs on start-up and on going online (SyncManager) and on pull-to-refresh.
     */
    suspend fun syncIfNeeded(user: KomgaUser) = mutex.withLock {
        if (!settings.getKomgaCopyEnabled().first()) return@withLock
        val server = serverSave.execute(serverUrl.value)
        val known = copyStates.find(server.id)
        // another account than before, or another Komga set up at this address (its accounts are others): everything
        // is looked at again, as what's here may not be there or not be theirs. Kept until that has gone through
        val newcomer = known?.fullSyncDate != null && users.findAllByServer(server.id).none { it.id == user.id }
        val state = if (newcomer) known?.copy(existenceCheckDate = null)?.also { copyStates.save(it) } else known
        userImport.execute(user, server.id)
        if (state?.fullSyncDate != null) {
            val checked = state.existenceCheckDate
            if (checked == null || clock.now() - checked >= existenceCheckEvery) existenceCheck(state, user)
            else catchUp(state, user)
            return@withLock
        }
        try {
            fullSync(server.id, user)
        } finally {
            mutableProgress.value = null
        }
    }

    /**
     * The server whose copy is kept, when the switch is on and the copy has been made (live updates apply to it
     * only then: before that, the first sync brings everything in).
     */
    internal suspend fun keptCopyServer(): OfflineMediaServerId? {
        if (!settings.getKomgaCopyEnabled().first()) return null
        val server = serverSave.execute(serverUrl.value)
        return server.id.takeIf { copyStates.find(it)?.fullSyncDate != null }
    }

    /**
     * Whether the copy of the signed-in server is kept and made, so "All libraries" can be read from it (asked on
     * every such list: reads only, a few small queries).
     */
    suspend fun hasCopy(): Boolean {
        val server = if (settings.getKomgaCopyEnabled().first()) servers.findByUrl(serverUrl.value) else null
        return server != null && copyStates.find(server.id)?.fullSyncDate != null
    }

    /**
     * Tells the screens the copy changed, so they reload: [libraries] changed, and, when "All libraries" is read
     * from the copy (there are local libraries, or several servers), a series event for each of [series] (one per
     * library when there are many), which Home and Browse reload on.
     */
    internal suspend fun announce(series: Collection<KomgaSeriesId>, libraries: Collection<KomgaLibraryId>) {
        libraries.toSet().forEach { komgaEvents.emit(KomgaEvent.LibraryChanged(it)) }
        val severalServers = servers.findAll().count { it.signedIn } > 1
        if (!severalServers && libraryRepository.findAllByMediaServer(LocalDevice.SERVER_ID).isEmpty()) return
        val changed = series.toSet().mapNotNull { id -> seriesRepository.find(id)?.let { id to it.libraryId } }
        val events = if (changed.size <= ANNOUNCE_EACH_UP_TO) changed else changed.distinctBy { it.second }
        events.forEach { (id, library) -> komgaEvents.emit(KomgaEvent.SeriesChanged(id, library)) }
    }

    /**
     * Ids already used by another server's items (several servers). Komga's ids are random, so this all but never
     * happens; if it does, the second server's item is left out rather than two books becoming one.
     */
    internal class OtherServersItems(
        private val libraries: Set<KomgaLibraryId>,
        private val series: Set<KomgaSeriesId>,
        private val books: Set<KomgaBookId>,
    ) {
        fun has(item: KomgaSeries) = item.libraryId in libraries || item.id in series
        fun has(item: KomgaBook) = item.libraryId in libraries || item.seriesId in series || item.id in books
    }

    internal suspend fun itemsOfOtherServers(server: OfflineMediaServerId): OtherServersItems {
        val others = libraryRepository.findAll().filter { it.mediaServerId != server }
        return OtherServersItems(
            libraries = others.map { it.id }.toSet(),
            series = others.flatMap { seriesRepository.findAllByLibraryId(it.id) }.map { it.id }.toSet(),
            books = others.flatMap { bookRepository.findAllIdsByLibraryId(it.id) }.toSet(),
        )
    }

    /** Copies [library] unless its id is another server's; whether it did. */
    internal suspend fun importLibrary(library: KomgaLibrary, server: OfflineMediaServerId): Boolean = try {
        libraryImport.execute(library, server)
        true
    } catch (e: OtherServersLibraryException) {
        logger.warn(e) { "Komga copy: library left out" }
        false
    }

    /** Runs [block] while no sync or catch-up is writing to the copy. */
    internal suspend fun <T> exclusive(block: suspend () -> T): T = mutex.withLock { block() }

    /**
     * Fetches what Komga changed since [state]'s last catch-up, newest first, stopping at the first older item:
     * the libraries (one small request), series and books Komga changed (added, rescanned, marked deleted), and
     * books whose reading progress changed. Komga's book and series dates don't move when only their metadata is
     * edited; live events while the app is open and the daily full check bring those in. Deletions are left to
     * that check too.
     */
    private suspend fun catchUp(state: KomgaCopyState, user: KomgaUser) {
        val started = clock.now()
        val since = (state.catchUpDate ?: state.fullSyncDate ?: started) - catchUpOverlap
        val libraries = libraryClient.getLibraries()
        libraries.forEach { importLibrary(it, state.serverId) }
        val others = itemsOfOtherServers(state.serverId)

        val pages = ReadablePages()
        val changedLibraries = mutableSetOf<KomgaLibraryId>()
        val touched = mutableSetOf<KomgaSeriesId>()
        forEachNewer(
            pages,
            fetch = { page -> seriesClient.getSeriesList(KomgaSeriesSearch(null, null), page) },
            sort = KomgaSeriesSort.byLastModifiedDateDesc(),
            modified = { it.lastModified },
            since = since,
        ) { all ->
            val changed = all.filterNot { others.has(it) }.filter { importSeries(it, state.serverId) }
            touched += changed.map { it.id }
            changedLibraries += changed.map { it.libraryId }
        }

        suspend fun importBooks(all: List<KomgaBook>) {
            val changed = withTheirSeries(all.filterNot { others.has(it) }, touched, state.serverId)
            bookImport.importCopy(changed, user.id, updateDownloadedProgress = true)
            touched += changed.map { it.seriesId }
            changedLibraries += changed.map { it.libraryId }
        }
        forEachNewer(
            pages,
            fetch = { page -> bookClient.getBookList(KomgaBookSearch(null, null), page) },
            sort = KomgaBooksSort.byLastModifiedDateDesc(),
            modified = { it.lastModified },
            since = since,
            onChanged = { importBooks(it) },
        )
        forEachNewer(
            pages,
            fetch = { page -> bookClient.getBookList(KomgaBookSearch(null, null), page) },
            sort = KomgaBooksSort(listOf(KomgaSort.Order("readProgress.lastModified", KomgaSort.Direction.DESC))),
            modified = { it.readProgress?.lastModified },
            since = since,
            onChanged = { importBooks(it) },
        )
        touched.forEach { aggregate.execute(it) }

        copyStates.save(state.copy(catchUpDate = started))
        logger.info { "Komga copy caught up: ${touched.size} series changed since $since" }
        announce(touched, changedLibraries)
    }

    /**
     * The [books] whose series is here, or could still be copied: Komga may have found it after its series were asked
     * for (it is scanning right now). The database refuses a book without its series. [known] are here already.
     */
    private suspend fun withTheirSeries(
        books: List<KomgaBook>,
        known: Set<KomgaSeriesId>,
        server: OfflineMediaServerId,
    ): List<KomgaBook> {
        val missing = (books.map { it.seriesId }.toSet() - known).filter { seriesRepository.find(it) == null }
        val leftOut = missing.filterNot { id ->
            copied("series $id") { importSeries(seriesClient.getOneSeries(id), server) }
        }.toSet()
        return books.filterNot { it.seriesId in leftOut }
    }

    /** Copies [series], and first its library if Komga found that after telling of its libraries; whether it did. */
    private suspend fun importSeries(series: KomgaSeries, server: OfflineMediaServerId): Boolean {
        val id = series.libraryId
        val hasLibrary = libraryRepository.find(id) != null ||
                copied("library $id") { importLibrary(libraryClient.getLibrary(id), server) }
        if (hasLibrary) seriesImport.execute(series, withThumbnail = false)
        return hasLibrary
    }

    /** What [copy] says; false when Komga's answer can't be read, or [what] is gone from it again. */
    private suspend fun copied(what: String, copy: suspend () -> Boolean): Boolean = try {
        copy()
    } catch (e: Exception) {
        val isGone = e is ResponseException && e.response.status == HttpStatusCode.NotFound
        if (!isGone && !isUnreadableAnswer(e)) throw e
        logger.warn(e) { "Komga copy: $what is gone again or can't be read, left out" }
        false
    }

    /**
     * Reads [fetch]'s pages sorted newest first by [sort] and hands over the items [modified] since [since], until
     * the first older (or never modified) item.
     */
    private suspend fun <T> forEachNewer(
        pages: ReadablePages,
        fetch: suspend (KomgaPageRequest) -> Page<T>,
        sort: KomgaSort,
        modified: (T) -> Instant?,
        since: Instant,
        onChanged: suspend (List<T>) -> Unit,
    ) {
        // fork: mostly nothing changed, and the newest item alone says so (a page of them is over 100 KB)
        val newest = newestOrNull(sort, fetch)
        if (newest != null && modified(newest)?.let { it >= since } != true) return
        var index = 0
        while (true) {
            val page = pages.read(KomgaPageRequest(pageIndex = index, size = catchUpPageSize, sort = sort), fetch)
            val changed = page.content.takeWhile { item -> modified(item)?.let { it >= since } == true }
            if (changed.isNotEmpty()) onChanged(changed)
            if (changed.size < page.content.size || page.last || page.isEmpty) return
            index++
        }
    }

    /** The first item of [fetch]'s list sorted by [sort]; null when there is none, or it can't be read. */
    private suspend fun <T> newestOrNull(sort: KomgaSort, fetch: suspend (KomgaPageRequest) -> Page<T>): T? = try {
        fetch(KomgaPageRequest(pageIndex = 0, size = 1, sort = sort)).content.firstOrNull()
    } catch (e: Exception) {
        if (!isUnreadableAnswer(e)) throw e
        null
    }

    private suspend fun fullSync(serverId: OfflineMediaServerId, user: KomgaUser) {
        val started = clock.now()
        logger.info { "Making the Komga copy for $serverId" }
        val seen = readAll(serverId, user, showProgress = true, clearMissingProgress = false)
        copyStates.save(
            KomgaCopyState(serverId, fullSyncDate = started, catchUpDate = started, existenceCheckDate = started)
        )
        logger.info {
            "Komga copy made: ${seen.libraries.size} libraries, ${seen.series.size} series, ${seen.books.size} books"
        }
        announce(seen.series, seen.libraries)
    }

    /**
     * The daily check: reads the whole list again, as the first copy did (every detail refreshed, metadata edits
     * made while the app was closed included), then takes out what Komga no longer has: deletions never show up as
     * changes. Nothing is taken out unless the whole list was read and added up (a scan running meanwhile shifts
     * the pages); the check then runs again at the next sync.
     */
    private suspend fun existenceCheck(state: KomgaCopyState, user: KomgaUser) {
        val started = clock.now()
        val seen = readAll(state.serverId, user, showProgress = false, clearMissingProgress = true)
        if (!seen.complete) {
            logger.warn { "Komga copy check: Komga's lists changed or had unreadable items; nothing removed this time" }
            // with an item that can't be read, reading everything again at the next sync would change nothing
            val checked = if (seen.skipped > 0) started else state.existenceCheckDate
            copyStates.save(state.copy(catchUpDate = started, existenceCheckDate = checked))
            announce(seen.series, seen.libraries)
            return
        }
        var removed = 0
        for (library in libraryRepository.findAllByMediaServer(state.serverId)) {
            if (library.id !in seen.libraries) {
                removal.removeLibrary(library.id, state.serverId)
                removed++
                continue
            }
            for (series in seriesRepository.findAllByLibraryId(library.id)) {
                if (series.id in seen.series) continue
                removal.removeSeries(series.id)
                removed++
            }
            for (book in bookRepository.findAllIdsByLibraryId(library.id)) {
                if (book in seen.books) continue
                removal.removeBook(book)
                removed++
            }
        }
        copyStates.save(state.copy(catchUpDate = started, existenceCheckDate = started))
        logger.info { "Komga copy checked: ${seen.series.size} series, ${seen.books.size} books, $removed removed" }
        announce(seen.series, seen.libraries + libraryRepository.findAllByMediaServer(state.serverId).map { it.id })
    }

    /** What a full read of Komga's lists found, and whether every page added up. */
    private class Seen {
        val libraries = mutableSetOf<KomgaLibraryId>()
        val series = mutableSetOf<KomgaSeriesId>()
        val books = mutableSetOf<KomgaBookId>()
        var complete = true
        var skipped = 0
    }

    /** Every library, series and book the user can see, copied as details only, a page at a time. */
    private suspend fun readAll(
        serverId: OfflineMediaServerId,
        user: KomgaUser,
        showProgress: Boolean,
        clearMissingProgress: Boolean,
    ): Seen {
        val seen = Seen()
        libraryClient.getLibraries().forEach { if (importLibrary(it, serverId)) seen.libraries += it.id }
        val others = itemsOfOtherServers(serverId)
        val pages = ReadablePages()

        val allSeries: suspend (KomgaPageRequest) -> Page<KomgaSeries> = { page ->
            seriesClient.getSeriesList(KomgaSeriesSearch(null, null), page)
        }
        val here = mutableSetOf<KomgaSeriesId>()
        val seriesTotal = forEachPage(pages, allSeries) { content, total ->
            val own = content.filterNot { others.has(it) }.filter { importSeries(it, serverId) }
            here += own.map { it.id }
            seen.libraries += own.map { it.libraryId }
            seen.series += content.map { it.id }
            if (showProgress) mutableProgress.value = Progress(Step.SERIES, seen.series.size, total)
        }

        val touched = mutableSetOf<KomgaSeriesId>()
        val allBooks: suspend (KomgaPageRequest) -> Page<KomgaBook> = { page ->
            bookClient.getBookList(KomgaBookSearch(null, null), page)
        }
        val booksTotal = forEachPage(pages, allBooks) { content, total ->
            val own = withTheirSeries(content.filterNot { others.has(it) }, here, serverId)
            here += own.map { it.seriesId }
            seen.libraries += own.map { it.libraryId }
            // one found meanwhile makes the total wrong: the check then takes nothing out, and runs again next time
            seen.series += own.map { it.seriesId }
            bookImport.importCopy(own, user.id, clearMissingProgress = clearMissingProgress)
            touched += own.map { it.seriesId }
            seen.books += content.map { it.id }
            if (showProgress) mutableProgress.value = Progress(Step.BOOKS, seen.books.size, total)
        }
        // authors, tags and release dates of each series, from its books (filters and sorting use them)
        touched.forEach { aggregate.execute(it) }
        seen.skipped = pages.skipped
        seen.complete = seriesTotal == seen.series.size && booksTotal == seen.books.size
        return seen
    }

    /** Reads every page; returns the total reported, or -1 when the pages disagreed on it. */
    private suspend fun <T> forEachPage(
        pages: ReadablePages,
        fetch: suspend (KomgaPageRequest) -> Page<T>,
        onPage: suspend (List<T>, Int) -> Unit,
    ): Int {
        var index = 0
        var total: Int? = null
        do {
            val page = pages.read(KomgaPageRequest(pageIndex = index, size = pageSize), fetch)
            if (total != null && total != page.total) total = -1
            if (total == null) total = page.total
            onPage(page.content, page.total)
            index++
        } while (!page.last && !page.isEmpty)
        return total ?: 0
    }
}

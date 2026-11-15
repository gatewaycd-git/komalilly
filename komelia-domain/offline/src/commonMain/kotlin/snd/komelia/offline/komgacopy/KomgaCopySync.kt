// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.komgacopy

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
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komelia.offline.series.actions.SeriesAggregateBookMetadataAction
import snd.komelia.offline.series.actions.SeriesKomgaImportAction
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komelia.offline.user.actions.UserKomgaImportAction
import snd.komga.client.book.KomgaBookClient
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.Page
import snd.komga.client.library.KomgaLibraryClient
import snd.komga.client.series.KomgaSeriesClient
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesSearch
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.user.KomgaUser
import kotlin.time.Clock

private val logger = KotlinLogging.logger { }

/**
 * Fills the Komga copy: every library, series and book the signed-in user can see, as details only (no covers, no
 * page lists), a page of [pageSize] at a time. Runs once per server when the copy is switched on and has never been
 * made (keeping it current afterwards is a cheaper catch-up). Downloads and their details are left as they are.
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
    private val copyStates: KomgaCopyStateRepository,
    private val settings: OfflineSettingsRepository,
    private val komgaEvents: MutableSharedFlow<KomgaEvent>,
    /** The signed-in server's address (the copy belongs to that server). */
    private val serverUrl: StateFlow<String>,
    private val pageSize: Int = 500,
    private val clock: Clock = Clock.System,
) {
    /** A copy being made: what is being read, and how far along. */
    data class Progress(val step: Step, val done: Int, val total: Int)
    enum class Step { SERIES, BOOKS }

    private val mutableProgress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = mutableProgress.asStateFlow()
    private val mutex = Mutex()
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    /** [syncIfNeeded] in the background, outliving the screen that asked (the switch was just turned on). */
    fun startIfNeeded(user: KomgaUser): Job = scope.launch {
        runCatching { syncIfNeeded(user) }.onFailure { e ->
            if (e is CancellationException) throw e
            logger.warn(e) { "Making the Komga copy failed" }
        }
    }

    /** Makes the copy of [user]'s server if the switch is on and it hasn't been made yet. */
    suspend fun syncIfNeeded(user: KomgaUser) = mutex.withLock {
        if (!settings.getKomgaCopyEnabled().first()) return@withLock
        val server = serverSave.execute(serverUrl.value)
        if (copyStates.find(server.id)?.fullSyncDate != null) return@withLock
        userImport.execute(user, server.id)
        try {
            fullSync(server.id, user)
        } finally {
            mutableProgress.value = null
        }
    }

    private suspend fun fullSync(serverId: OfflineMediaServerId, user: KomgaUser) {
        val started = clock.now()
        logger.info { "Making the Komga copy for $serverId" }
        val libraries = libraryClient.getLibraries()
        libraries.forEach { libraryImport.execute(it, serverId) }

        var seriesDone = 0
        forEachPage({ page -> seriesClient.getSeriesList(KomgaSeriesSearch(null, null), page) }) { content, total ->
            content.forEach { seriesImport.execute(it, withThumbnail = false) }
            seriesDone += content.size
            mutableProgress.value = Progress(Step.SERIES, seriesDone, total)
        }

        val touched = mutableSetOf<KomgaSeriesId>()
        var booksDone = 0
        forEachPage({ page -> bookClient.getBookList(KomgaBookSearch(null, null), page) }) { content, total ->
            bookImport.importCopy(content, user.id)
            touched += content.map { it.seriesId }
            booksDone += content.size
            mutableProgress.value = Progress(Step.BOOKS, booksDone, total)
        }
        // authors, tags and release dates of each series, from its books (filters and sorting use them)
        touched.forEach { aggregate.execute(it) }

        copyStates.save(KomgaCopyState(serverId, fullSyncDate = started, catchUpDate = started))
        logger.info { "Komga copy made: ${libraries.size} libraries, $seriesDone series, $booksDone books" }
        libraries.forEach { komgaEvents.emit(KomgaEvent.LibraryChanged(it.id)) }
    }

    private suspend fun <T> forEachPage(
        fetch: suspend (KomgaPageRequest) -> Page<T>,
        onPage: suspend (List<T>, Int) -> Unit,
    ) {
        var index = 0
        do {
            val page = fetch(KomgaPageRequest(pageIndex = index, size = pageSize))
            onPage(page.content, page.totalElements)
            index++
        } while (!page.last && page.content.isNotEmpty())
    }
}

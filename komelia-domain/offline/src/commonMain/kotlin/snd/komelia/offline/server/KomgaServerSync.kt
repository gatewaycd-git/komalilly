// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.server

import kotlinx.coroutines.CoroutineScope
import kotlin.time.Duration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import snd.komelia.offline.OfflineRepositories
import snd.komelia.offline.action.OfflineActions
import snd.komelia.offline.book.actions.BookKomgaImportAction
import snd.komelia.offline.komgacopy.KomgaCopyLiveUpdates
import snd.komelia.offline.komgacopy.KomgaCopyRemoval
import snd.komelia.offline.komgacopy.KomgaCopySync
import snd.komelia.offline.series.actions.SeriesKomgaImportAction
import snd.komelia.offline.sync.SyncManager
import snd.komelia.offline.sync.actions.SyncReadProgressAction
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komga.client.KomgaClientFactory
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.user.KomgaUser

/**
 * The sync, Komga copy and live updates of the server at [url], all through [clients], which only talk to it: whatever
 * server the app shows meanwhile, nothing here can reach another one.
 */
class KomgaServerSync(
    url: String,
    private val clients: KomgaClientFactory,
    private val repositories: OfflineRepositories,
    private val actions: OfflineActions,
    private val removal: KomgaCopyRemoval,
    taskEmitter: OfflineTaskEmitter,
    komgaEvents: MutableSharedFlow<KomgaEvent>,
    scope: CoroutineScope,
    private val retryAfter: Duration,
) : ServerSync {
    override val seriesImport = SeriesKomgaImportAction(
        seriesRepository = repositories.seriesRepository,
        seriesMetadataRepository = repositories.seriesMetadataRepository,
        thumbnailSeriesRepository = repositories.thumbnailSeriesRepository,
        bookMetadataAggregationRepository = repositories.bookMetadataAggregationRepository,
        logJournalRepository = repositories.logJournalRepository,
        seriesClient = clients.seriesClient(),
        transactionTemplate = repositories.transactionTemplate,
    )
    override val bookImport = BookKomgaImportAction(
        bookRepository = repositories.bookRepository,
        bookMetadataRepository = repositories.bookMetadataRepository,
        thumbnailBookRepository = repositories.thumbnailBookRepository,
        readProgressRepository = repositories.readProgressRepository,
        mediaRepository = repositories.mediaRepository,
        logJournalRepository = repositories.logJournalRepository,
        bookClient = clients.bookClient(),
        taskEmitter = taskEmitter,
        transactionTemplate = repositories.transactionTemplate,
        komgaEvents = komgaEvents,
    )
    private val sendReadProgress = SyncReadProgressAction(
        bookClient = clients.bookClient(),
        bookMetadataRepository = repositories.bookMetadataRepository,
        readProgressRepository = repositories.readProgressRepository,
        mediaServerRepository = repositories.mediaServerRepository,
        userRepository = repositories.userRepository,
        logJournalRepository = repositories.logJournalRepository,
        transactionTemplate = repositories.transactionTemplate,
    )

    override val copySync = KomgaCopySync(
        libraryClient = clients.libraryClient(),
        seriesClient = clients.seriesClient(),
        bookClient = clients.bookClient(),
        serverSave = actions.get(),
        userImport = actions.get(),
        libraryImport = actions.get(),
        seriesImport = seriesImport,
        bookImport = bookImport,
        aggregate = actions.get(),
        seriesRepository = repositories.seriesRepository,
        libraryRepository = repositories.libraryRepository,
        bookRepository = repositories.bookRepository,
        removal = removal,
        servers = repositories.mediaServerRepository,
        users = repositories.userRepository,
        copyStates = repositories.komgaCopyStateRepository,
        settings = repositories.offlineSettingsRepository,
        komgaEvents = komgaEvents,
        serverUrl = MutableStateFlow(url),
        scope = scope,
    )

    override fun start(user: StateFlow<KomgaUser?>, events: Flow<KomgaEvent>, scope: CoroutineScope) {
        KomgaCopyLiveUpdates(
            copySync = copySync,
            libraryClient = clients.libraryClient(),
            seriesClient = clients.seriesClient(),
            bookClient = clients.bookClient(),
            libraryRepository = repositories.libraryRepository,
            seriesRepository = repositories.seriesRepository,
            readProgressRepository = repositories.readProgressRepository,
            seriesImport = seriesImport,
            bookImport = bookImport,
            aggregate = actions.get(),
            removal = removal,
            onlineUser = user,
            scope = scope,
        ).start(events)
        SyncManager(
            onlineUser = user,
            bookClient = clients.bookClient(),
            seriesClient = clients.seriesClient(),
            libraryClient = clients.libraryClient(),
            libraryRepository = repositories.libraryRepository,
            seriesRepository = repositories.seriesRepository,
            bookRepository = repositories.bookRepository,
            mediaServerRepository = repositories.mediaServerRepository,
            logJournalRepository = repositories.logJournalRepository,
            userSaveAction = actions.get(),
            libraryImportAction = actions.get(),
            seriesImportAction = seriesImport,
            bookImportAction = bookImport,
            bookMarkDeletedAction = actions.get(),
            syncReadProgressAction = sendReadProgress,
            seriesDeleteAction = actions.get(),
            komgaCopySync = copySync,
            coroutineScope = scope,
            retryAfter = retryAfter,
        )
    }
}

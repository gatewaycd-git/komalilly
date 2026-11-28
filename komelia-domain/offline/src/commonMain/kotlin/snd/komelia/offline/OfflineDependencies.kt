// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline

import snd.komelia.offline.server.ServerConnections
import snd.komelia.offline.server.ServerEvent
import snd.komelia.offline.local.LocalSeriesDetails
import snd.komelia.offline.local.DownloadSidecarWriter
import snd.komelia.offline.komgacopy.KomgaCopySync
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import snd.komelia.offline.local.LocalLibraries
import kotlinx.coroutines.flow.SharedFlow
import snd.komelia.offline.action.OfflineActions
import snd.komelia.offline.api.OfflineKomgaApi
import snd.komelia.offline.mediacontainer.BookContentExtractors
import snd.komelia.offline.sync.BookDownloadService
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komelia.offline.tasks.TaskFailure
import snd.komga.client.sse.KomgaEvent

data class OfflineDependencies(
    val actions: OfflineActions,
    val taskEmitter: OfflineTaskEmitter,
    val komgaEvents: SharedFlow<KomgaEvent>,
    val bookDownloadEvents: MutableSharedFlow<DownloadEvent>,
    val downloadService: BookDownloadService,

    val repositories: OfflineRepositories,
    val fileService: BookContentExtractors,
    val komgaApi: OfflineKomgaApi,
    /** fork: adding, removing and scanning local libraries */
    val localLibraries: LocalLibraries? = null,
    /** fork: the offline data read as this device's user, which local libraries belong to */
    val localKomgaApi: OfflineKomgaApi? = null,
    /**
     * fork: the Komga copy and local libraries read as the signed-in user, every book listed: what online
     * "All libraries" reads when there are local libraries
     */
    val copyKomgaApi: OfflineKomgaApi? = null,
    /**
     * fork: where the app passes on Komga's own live events (not the app's), which keep the Komga copy current
     * while online
     */
    val komgaServerEvents: MutableSharedFlow<ServerEvent>? = null,
    /** fork: writes downloaded books' metadata files (see [DownloadSidecarWriter]) */
    val downloadSidecars: DownloadSidecarWriter? = null,
    /** fork: background tasks that failed (see [TaskFailure]) */
    val taskFailures: SharedFlow<TaskFailure>? = null,
    /** fork: Find details saving on local series, with undo (see [LocalSeriesDetails]) */
    val localSeriesDetails: LocalSeriesDetails? = null,
    /** fork: where Find details keeps local series' book undo copies (next to the books) */
    val localBookCopies: snd.komelia.offline.local.BookCopyStore? = null,
    /** fork: the scan of every local library started with the app; tests wait for it before adding their own */
    val startupScan: Job? = null,
    /** fork: the Komga servers known here, their names, colours and kept sign-ins (several servers, step 1) */
    val savedServers: snd.komelia.offline.server.SavedServers? = null,
    /** fork: what every signed-in server does in the background (several servers, step 2) */
    val serverConnections: ServerConnections? = null,
) {
    /** fork: makes the shown server's Komga copy (details of every Komga series and book) */
    val komgaCopySync: KomgaCopySync? get() = serverConnections?.shown()?.copySync
}
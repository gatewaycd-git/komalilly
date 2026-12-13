// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline

import snd.komelia.offline.local.KeptLibraries
import snd.komelia.offline.server.ItemOwners
import snd.komelia.offline.server.OfflineTogether
import snd.komelia.offline.server.ServerRemoval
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
import snd.komga.client.library.KomgaLibrary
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
    /** fork: keeps up with the folders on the device, and tells which are missing */
    val folderWatch: snd.komelia.offline.local.LocalFolderWatch? = null,
    /** fork (12 Dec): downloaded books whose file is gone */
    val missingDownloads: snd.komelia.offline.sync.MissingDownloads? = null,
    /** fork: the Komga servers known here, their names, colours and kept sign-ins (several servers, step 1) */
    val savedServers: snd.komelia.offline.server.SavedServers? = null,
    /** fork: what every signed-in server does in the background (several servers, step 2) */
    val serverConnections: ServerConnections? = null,
    /** fork: which server a library, series or book belongs to (several servers, step 3) */
    val itemOwners: ItemOwners? = null,
    /**
     * fork: the device's data read as the account on a server (by its address; null when it has none here): what is
     * read while that server doesn't answer (several servers, step 3)
     */
    val deviceApiOf: suspend (serverUrl: String) -> OfflineKomgaApi? = { null },
    /** fork: the same with downloaded books only, for offline mode (several servers, step 8) */
    val downloadsApiOf: suspend (serverUrl: String) -> OfflineKomgaApi? = { null },
    /** fork: offline mode's lists, with the downloads of every server signed in to (several servers, step 8) */
    val offlineTogether: OfflineTogether? = null,
    /** fork (6 Dec): removing a server logged out of, its downloads deleted or kept as local libraries. */
    val serverRemoval: ServerRemoval? = null,
    /** fork (6 Dec): kept libraries move with the download location, which can't be in or around a local library */
    val keptLibraries: KeptLibraries? = null,
    val togetherKomgaApi: OfflineKomgaApi? = null,
    /** fork (13 Dec): books opened from another app, which are in no library (Android only for now) */
    val openedFiles: snd.komelia.offline.opened.OpenedFilesSource? = null,
    /** fork: the libraries offline mode has, whichever account is read offline, every signed-in server's */
    val offlineLibraries: suspend () -> List<KomgaLibrary> = { komgaApi.libraryApi.getLibraries() },
) {
    /** fork: makes the shown server's Komga copy (details of every Komga series and book) */
    val komgaCopySync: KomgaCopySync? get() = serverConnections?.shown()?.copySync
}
// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline.downloads

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import snd.komelia.offline.local.KeptLibraries
import snd.komelia.offline.sync.DownloadsMover
import coil3.PlatformContext
import io.github.vinceglb.filekit.PlatformFile
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.offline.sync.model.DownloadEvent.BookDownloadCompleted
import snd.komelia.offline.sync.model.DownloadEvent.BookDownloadError
import snd.komelia.offline.sync.model.DownloadEvent.BookDownloadProgress
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komga.client.book.KomgaBookId

private val logger = KotlinLogging.logger("snd.komelia.ui.settings.offline.downloads.OfflineDownloadsState")

class OfflineDownloadsState(
    downloadEvents: SharedFlow<DownloadEvent>,
    platformContext: PlatformContext,
    private val taskEmitter: OfflineTaskEmitter,
    private val settingsRepository: OfflineSettingsRepository,
    private val coroutineScope: CoroutineScope,
    private val downloadsMover: DownloadsMover,
    /** fork (6 Dec): refuses a location in or holding a local library; null: nothing is checked (no local ones) */
    private val keptLibraries: KeptLibraries? = null,
) {
    /** fork: why a picked folder wasn't taken as the download location. */
    sealed interface LocationRefusal {
        data class Overlaps(val clash: KeptLibraries.Clash) : LocationRefusal

        /** The local libraries couldn't be read to check it: nothing was changed, it can be tried again. */
        data object CouldNotCheck : LocationRefusal
    }

    private val mutableLocationRefused = MutableStateFlow<LocationRefusal?>(null)

    /** Why the folder last picked wasn't taken; null: it was (or none was picked). */
    val locationRefused: StateFlow<LocationRefusal?> = mutableLocationRefused

    /** fork: progress of moving downloads to a new location (kept by the app-wide mover): null before any move */
    val moveProgress: StateFlow<DownloadsMover.Progress?> = downloadsMover.progress

    val moveDownloadsOnLocationChange = settingsRepository.getMoveDownloadsOnLocationChange()
        .stateIn(coroutineScope, SharingStarted.Eagerly, true)

    fun onMoveDownloadsOnLocationChange(enabled: Boolean) {
        coroutineScope.launch { settingsRepository.putMoveDownloadsOnLocationChange(enabled) }
    }

    /** Goes on when the page is left at once: the folder was picked, and nothing would say it wasn't taken. */
    private fun changeLocation(directory: PlatformFile) {
        coroutineScope.launch { withContext(NonCancellable) { checkAndChange(directory) } }
    }

    private suspend fun checkAndChange(directory: PlatformFile) {
        val old = settingsRepository.getDownloadDirectory().first()
        val move = settingsRepository.getMoveDownloadsOnLocationChange().first()
        // fork (the user, 6 Dec): never in or around a local library: nothing changes, and the page says why
        val refusal = try {
            keptLibraries?.downloadLocationClash(directory, old, keptMove = move)?.let { LocationRefusal.Overlaps(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Couldn't check $directory against the local libraries" }
            LocationRefusal.CouldNotCheck
        }
        mutableLocationRefused.value = refusal
        if (refusal != null) return
        settingsRepository.putDownloadDirectory(directory)
        if (!move) return
        downloadsMover.start(from = old, to = directory)
    }

    private val internalDownloadDir = getDefaultInternalDownloadsDir(platformContext)
    private val downloadsMap = MutableStateFlow<Map<KomgaBookId, DownloadEvent>>(emptyMap())
    val downloads = downloadsMap.map { it.values }
        .stateIn(coroutineScope, SharingStarted.Eagerly, emptyList())

    val storageLocation = settingsRepository.getDownloadDirectory()
        .stateIn(coroutineScope, SharingStarted.Eagerly,null)

    /** fork: the downloads are in the app's own folder already ("Reset to internal" has nothing to do). */
    fun isInternal(location: PlatformFile?): Boolean = location == internalDownloadDir.platformFile

    val preferLocalContent = settingsRepository.getPreferLocalContent()
        .stateIn(coroutineScope, SharingStarted.Eagerly, false)

    val autoOfflineOnStartup = settingsRepository.getAutoOfflineOnStartup()
        .stateIn(coroutineScope, SharingStarted.Eagerly, true)

    val serverUnreachableTimeout = settingsRepository.getServerUnreachableTimeout()
        .stateIn(coroutineScope, SharingStarted.Eagerly, 30)

    val checkOutdatedDownloads = settingsRepository.getCheckOutdatedDownloads()
        .stateIn(coroutineScope, SharingStarted.Eagerly, false)

    init {
        downloadEvents.onEach { event ->
            when (event) {
                is BookDownloadProgress, is BookDownloadCompleted -> updateDownloads(event)
                is BookDownloadError -> handleErrorEvent(event)
                is DownloadEvent.BookDownloadQueued -> {} // shown on the Downloads screen
            }
        }.launchIn(coroutineScope)
    }

    private fun handleErrorEvent(event: BookDownloadError) {
        if (event.book == null) {
            val previousEvent = downloadsMap.value[event.bookId]
            val newEvent =
                if (previousEvent is BookDownloadProgress) event.copy(book = previousEvent.book)
                else event
            updateDownloads(newEvent)
        } else {
            updateDownloads(event)
        }
    }

    fun onPreferLocalContentChange(prefer: Boolean) {
        coroutineScope.launch { settingsRepository.putPreferLocalContent(prefer) }
    }

    fun onAutoOfflineOnStartupChange(enabled: Boolean) {
        coroutineScope.launch { settingsRepository.putAutoOfflineOnStartup(enabled) }
    }

    fun onServerUnreachableTimeoutChange(seconds: Int) {
        coroutineScope.launch { settingsRepository.putServerUnreachableTimeout(seconds) }
    }

    val wifiOnlyDownloads = settingsRepository.getWifiOnlyDownloads()

    fun onWifiOnlyDownloadsChange(enabled: Boolean) {
        coroutineScope.launch { settingsRepository.putWifiOnlyDownloads(enabled) }
    }

    fun onCheckOutdatedDownloadsChange(enabled: Boolean) {
        coroutineScope.launch { settingsRepository.putCheckOutdatedDownloads(enabled) }
    }

    fun onStorageLocationChange(directory: PlatformFile) {
        changeLocation(directory)
    }

    fun onStorageLocationReset() {
        changeLocation(internalDownloadDir.platformFile)
    }

    private fun updateDownloads(event: DownloadEvent) {
        downloadsMap.update {
            val mutable = it.toMutableMap()
            mutable[event.bookId] = event
            mutable
        }
    }

    fun onDownloadCancel(bookId: KomgaBookId) {
        coroutineScope.launch { taskEmitter.cancelBookDownload(bookId) }
    }
}

internal data class DefaultDownloadStorageLocation(
    val platformFile: PlatformFile,
    val label: String,
)

internal expect fun getDefaultInternalDownloadsDir(platformContent: PlatformContext): DefaultDownloadStorageLocation
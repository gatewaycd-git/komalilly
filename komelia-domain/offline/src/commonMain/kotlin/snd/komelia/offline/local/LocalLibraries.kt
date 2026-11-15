// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import snd.komelia.offline.library.actions.LibraryDeleteAction
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.local.model.LocalLibrary
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komelia.offline.local.repository.LocalLibraryRepository
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.sse.KomgaEvent
import kotlin.time.Clock

private val logger = KotlinLogging.logger { }

/**
 * Adding, renaming, removing and scanning local libraries. Removing one only removes it from the app: its files
 * (books and metadata) stay exactly where they are.
 */
class LocalLibraries(
    private val access: LocalFolderAccess,
    private val localLibraries: LocalLibraryRepository,
    private val libraries: OfflineLibraryRepository,
    private val series: OfflineSeriesRepository,
    private val scanner: LocalLibraryScanner,
    private val libraryDelete: LibraryDeleteAction,
    private val downloadsDirectory: Flow<PlatformFile>,
    private val events: MutableSharedFlow<KomgaEvent>,
    private val scope: CoroutineScope,
    private val clock: Clock = Clock.System,
) {
    /** A scan in progress: series folders done out of the total. */
    data class ScanProgress(val done: Int, val total: Int)

    sealed interface AddResult {
        data class Added(val libraryId: KomgaLibraryId) : AddResult
        data object NotAFolder : AddResult

        /** The folder is already a library, or is inside one or holds one. */
        data class Overlaps(val libraryName: String) : AddResult

        /** The folder is the download folder, inside it or holding it: its books would be listed twice. */
        data object Downloads : AddResult
    }

    private val mutableIds = MutableStateFlow<Set<KomgaLibraryId>>(emptySet())

    /** Which libraries are local (the library menu groups them under "Local"). */
    val libraryIds: StateFlow<Set<KomgaLibraryId>> = mutableIds.asStateFlow()

    init {
        scope.launch { refreshIds() }
    }

    private suspend fun refreshIds() {
        mutableIds.value = localLibraries.findAll().map { it.libraryId }.toSet()
    }

    private val mutableScans = MutableStateFlow<Map<KomgaLibraryId, ScanProgress>>(emptyMap())
    val scans: StateFlow<Map<KomgaLibraryId, ScanProgress>> = mutableScans.asStateFlow()

    private val scanLocks = mutableMapOf<KomgaLibraryId, Mutex>()
    private val locksGuard = Mutex()

    /** One library as Settings lists it. */
    data class Overview(
        val libraryId: KomgaLibraryId,
        val name: String,
        val place: String,
        val series: Int,
        val books: Int,
        val status: LocalLibraryStatus,
        val lastScan: kotlin.time.Instant?,
    )

    suspend fun overview(): List<Overview> = localLibraries.findAll().mapNotNull { local ->
        val library = libraries.find(local.libraryId) ?: return@mapNotNull null
        val seriesHere = series.findAllByLibraryId(local.libraryId).filterNot { it.deleted }
        Overview(
            libraryId = local.libraryId,
            name = library.name,
            place = access.displayPath(local.folder),
            series = seriesHere.size,
            books = seriesHere.sumOf { it.bookCount },
            status = local.status,
            lastScan = local.lastScanDate,
        )
    }.sortedBy { it.name.lowercase() }

    /** A display path for a folder the user just picked (the add sheet shows it). */
    fun placeOf(folder: PlatformFile): String? = access.keyOf(folder)?.let { access.displayPath(it) }

    /**
     * Points an unreachable library at a folder picked again (Android can lose access, a drive can get a new
     * name). The books are matched by location again, so a different folder shows up as new books.
     */
    suspend fun relocate(libraryId: KomgaLibraryId, folder: PlatformFile): AddResult {
        val local = localLibraries.find(libraryId)
        val key = access.keyOf(folder)
        if (local == null || key == null) return AddResult.NotAFolder
        val path = access.comparablePath(key)
        val clash = localLibraries.findAll().filter { it.libraryId != libraryId }
            .map { access.comparablePath(it.folder) }
            .firstOrNull { LocalFolderGuard.isInside(path, it) || LocalFolderGuard.isInside(it, path) }
        return clash?.let { AddResult.Overlaps(it) } ?: moveTo(local, key)
    }

    private suspend fun moveTo(local: LocalLibrary, key: String): AddResult {
        val libraryId = local.libraryId
        if (local.folder != key) withContext(localIoDispatcher) { access.release(local.folder) }
        localLibraries.save(local.copy(folder = key, status = LocalLibraryStatus.READY))
        libraries.find(libraryId)?.let { libraries.save(it.copy(root = key)) }
        rescan(libraryId)
        return AddResult.Added(libraryId)
    }

    /** The picked folder's own name, to start the library name with. */
    suspend fun suggestedName(folder: PlatformFile): String? = access.keyOf(folder)?.let { access.displayName(it) }

    /**
     * How many series a picked folder has (the add sheet shows it before you confirm): its folders, plus one when
     * book files lie in it directly.
     */
    suspend fun countSeries(folder: PlatformFile): Int {
        val key = access.keyOf(folder) ?: return 0
        val children = access.list(key).filterNot { LocalNames.isHidden(it.name) }
        val rootBooks = children.any { !it.isDirectory && LocalNames.bookKind(it.name) != null }
        return children.count { it.isDirectory } + if (rootBooks) 1 else 0
    }

    suspend fun add(folder: PlatformFile, name: String): AddResult {
        val key = access.keyOf(folder) ?: return AddResult.NotAFolder
        return refusal(key) ?: addFolder(key, name)
    }

    /** Why a folder can't be a new library, or null when it can. */
    private suspend fun refusal(key: String): AddResult? {
        val path = access.comparablePath(key)
        val downloads = access.comparablePath(access.locationKey(downloadsDirectory.first()))
        return overlapping(path)?.let { AddResult.Overlaps(it) }
            ?: AddResult.Downloads.takeIf {
                LocalFolderGuard.isInside(path, downloads) || LocalFolderGuard.isInside(downloads, path)
            }
    }

    private suspend fun addFolder(key: String, name: String): AddResult {
        val library = LocalDevice.newLibrary(name.trim().ifBlank { access.displayName(key) ?: "Local library" }, key)
        libraries.save(library)
        localLibraries.save(LocalLibrary(library.id, key, clock.now()))
        refreshIds()
        events.emit(KomgaEvent.LibraryAdded(library.id))
        rescan(library.id)
        return AddResult.Added(library.id)
    }

    private suspend fun overlapping(path: String): String? = localLibraries.findAll().firstNotNullOfOrNull { other ->
        val otherPath = access.comparablePath(other.folder)
        if (LocalFolderGuard.isInside(path, otherPath) || LocalFolderGuard.isInside(otherPath, path)) {
            libraries.find(other.libraryId)?.name ?: other.folder
        } else null
    }

    suspend fun rename(libraryId: KomgaLibraryId, name: String) {
        val library = libraries.find(libraryId) ?: return
        if (localLibraries.find(libraryId) == null || name.isBlank()) return
        libraries.save(library.copy(name = name.trim()))
        events.emit(KomgaEvent.LibraryChanged(libraryId))
        rescan(libraryId) // books lying in the library folder make a series named after the library
    }

    /**
     * Forgets a library: its series, books, covers and reading progress leave the app; nothing on disk changes.
     * The folder is forgotten last, so the guards that refuse deleting its files know it the whole time.
     */
    suspend fun remove(libraryId: KomgaLibraryId) = lockFor(libraryId).withLock {
        val local = localLibraries.find(libraryId) ?: return@withLock
        libraryDelete.execute(libraryId)
        localLibraries.delete(libraryId)
        refreshIds()
        withContext(localIoDispatcher) { access.release(local.folder) }
    }

    /** Scans one library in the background; a second request waits for the first. */
    fun rescan(libraryId: KomgaLibraryId): Job = scope.launch {
        lockFor(libraryId).withLock { scanNow(libraryId) }
    }

    /** Checks every library (reachable or not) and scans the reachable ones: run when the app starts. */
    fun rescanAll(): Job = scope.launch {
        localLibraries.findAll().forEach { rescan(it.libraryId).join() }
    }

    private suspend fun scanNow(libraryId: KomgaLibraryId) {
        val local = localLibraries.find(libraryId) ?: return
        if (!access.isReachable(local.folder)) {
            localLibraries.save(local.copy(status = LocalLibraryStatus.UNREACHABLE))
            events.emit(KomgaEvent.LibraryChanged(libraryId))
            return
        }
        localLibraries.save(local.copy(status = LocalLibraryStatus.SCANNING))
        runCatching {
            scanner.scan(local, libraries.find(libraryId)?.name) { done, total ->
                mutableScans.update { it + (libraryId to ScanProgress(done, total)) }
            }
        }.onSuccess { result ->
            logger.info { "Scanned local library ${local.folder}: $result" }
            localLibraries.save(local.copy(status = LocalLibraryStatus.READY, lastScanDate = clock.now()))
        }.onFailure { e ->
            mutableScans.update { it - libraryId }
            if (e is CancellationException) throw e
            logger.warn(e) { "Scan of ${local.folder} failed" }
            val reachable = access.isReachable(local.folder)
            val status = if (reachable) LocalLibraryStatus.READY else LocalLibraryStatus.UNREACHABLE
            localLibraries.save(local.copy(status = status))
        }
        mutableScans.update { it - libraryId }
        events.emit(KomgaEvent.LibraryChanged(libraryId))
        series.findAllByLibraryId(libraryId).forEach { events.emit(KomgaEvent.SeriesChanged(it.id, libraryId)) }
    }

    private suspend fun lockFor(libraryId: KomgaLibraryId): Mutex =
        locksGuard.withLock { scanLocks.getOrPut(libraryId) { Mutex() } }
}

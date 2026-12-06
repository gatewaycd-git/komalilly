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
import snd.komelia.offline.local.model.LocalLibraryGroup
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komelia.offline.local.repository.LocalLibraryRepository
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.sse.KomgaEvent
import kotlin.time.Clock
import kotlin.uuid.Uuid

private val logger = KotlinLogging.logger { }

/**
 * Adding, renaming, removing and scanning local libraries. Removing one only removes it from the app: its files
 * (books and metadata) stay exactly where they are.
 *
 * fork: a folder can also be added as a folder of libraries ([LocalLibraryGroup]): each folder inside it is a library,
 * and its loose book files make one more, named after it. Scans keep the libraries in step with the folders.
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

        /** A folder of libraries was added; its libraries appear as its first scan finds them. */
        data class GroupAdded(val groupId: String) : AddResult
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

    /**
     * How a local library is marked (several servers, step 1): by its own name and colour when it was added on its
     * own, by its folder of libraries' when it's part of one ([inFolder]). A null colour: none chosen yet.
     */
    data class Look(
        val ownerId: String,
        val ownerName: String,
        val ownerColour: Long?,
        val inFolder: Boolean,
    )

    private val mutableLooks = MutableStateFlow<Map<KomgaLibraryId, Look>>(emptyMap())
    val looks: StateFlow<Map<KomgaLibraryId, Look>> = mutableLooks.asStateFlow()

    private suspend fun refreshIds() {
        val all = localLibraries.findAll()
        mutableIds.value = all.map { it.libraryId }.toSet()
        val groups = localLibraries.findAllGroups().associateBy { it.id }
        mutableLooks.value = all.associate { local ->
            val group = local.groupId?.let { groups[it] }
            local.libraryId to when (group) {
                null -> Look(
                    ownerId = local.libraryId.value,
                    ownerName = libraries.find(local.libraryId)?.name ?: folderName(local.folder),
                    ownerColour = local.colour,
                    inFolder = false,
                )

                else -> Look(group.id, groupName(group), group.colour, inFolder = true)
            }
        }
    }

    /** A folder of libraries' name: the one you gave it, else the folder's own. */
    private suspend fun groupName(group: LocalLibraryGroup): String =
        // a folder that can't be read has no name to ask for: its path still ends with it
        group.name ?: access.displayName(group.folder) ?: folderName(group.folder)

    /** Names a library added on its own and sets its colour (null: none chosen). */
    suspend fun setLook(libraryId: KomgaLibraryId, name: String, colour: Long?) {
        val library = libraries.find(libraryId) ?: return
        if (name.isNotBlank() && name.trim() != library.name) rename(libraryId, name)
        localLibraries.setColour(libraryId, colour)
        refreshIds()
    }

    /** Names a folder of libraries (null or blank: its folder's own name) and sets its colour. */
    suspend fun setGroupLook(groupId: String, name: String?, colour: Long?) {
        localLibraries.setGroupLook(groupId, name?.trim()?.ifBlank { null }, colour)
        refreshIds()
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
        /** The folder of libraries it's part of, or null when it was added on its own. */
        val groupId: String? = null,
        /** Its own colour (ARGB) when added on its own; null: none chosen. */
        val colour: Long? = null,
        /** fork (6 Dec): in the app's own storage (a removed server's kept downloads): deleted with the app. */
        val goesWithTheApp: Boolean = false,
    )

    /** A folder of libraries as Settings lists it, with its libraries. */
    data class GroupOverview(
        val id: String,
        val name: String,
        val place: String,
        val status: LocalLibraryStatus,
        val lastScan: kotlin.time.Instant?,
        val libraries: List<Overview>,
        /** Its colour (ARGB); null: none chosen. */
        val colour: Long? = null,
        /** Whether [name] is one you gave it (not the folder's own). */
        val named: Boolean = false,
    )

    /**
     * fork: CBR files in a picked folder, which a scan skips: [readable] tells whether anything else could be a book;
     * [complete] is false when the look stopped at its limit, so [cbr] is a lower bound and [readable] unknown.
     */
    data class CbrLook(val cbr: Int, val readable: Boolean, val complete: Boolean)

    /** What a picked folder holds, for the add sheet. */
    data class FolderLayout(
        /** Series when added as one library: its folders, plus one for loose book files. */
        val seriesAsOneLibrary: Int,
        /** Library names when added as a folder of libraries: its folders, plus its own name for loose book files. */
        val librariesInside: List<String>,
        /** Whether it looks like a folder of libraries (its folders hold series folders, not book files). */
        val looksLikeFolderOfLibraries: Boolean,
        /** Folders directly inside it: with none, it can only be one library. */
        val folders: Int = 0,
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
            groupId = local.groupId,
            colour = local.colour,
            goesWithTheApp = access.goesWithTheApp(local.folder),
        )
    }.sortedBy { it.name.lowercase() }

    /** The folders of libraries, each with its libraries ([overview] lists them too, with their groupId). */
    suspend fun groupOverview(): List<GroupOverview> {
        val all = overview()
        return localLibraries.findAllGroups().map { group ->
            GroupOverview(
                id = group.id,
                name = groupName(group),
                place = access.displayPath(group.folder),
                status = group.status,
                lastScan = group.lastScanDate,
                libraries = all.filter { it.groupId == group.id },
                colour = group.colour,
                named = group.name != null,
            )
        }.sortedBy { it.name.lowercase() }
    }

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
        // a library inside a folder of libraries moves with that folder
        local.groupId?.let { return AddResult.NotAFolder }
        val path = access.comparablePath(key)
        val clash = (localLibraries.findAll().filter { it.libraryId != libraryId }.map { it.folder } +
            localLibraries.findAllGroups().map { it.folder })
            .map { access.comparablePath(it) }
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

    /**
     * fork (6 Dec): a removed server's downloads kept as a local library: [key] is the library's folder, inside the
     * download folder (as a download folder no longer, so it isn't refused for that; nothing lists its books twice).
     */
    suspend fun addKept(key: String, name: String): AddResult =
        overlapping(access.comparablePath(key))?.let { AddResult.Overlaps(it) } ?: addFolder(key, name)

    /**
     * What a picked folder holds, both ways it could be added. It looks like a folder of libraries when most of the
     * folders inside it hold folders with books (series) rather than book files; a few are sampled.
     */
    suspend fun inspect(folder: PlatformFile): FolderLayout? {
        val key = access.keyOf(folder) ?: return null
        val children = access.list(key).filterNot { LocalNames.isHidden(it.name) }
        val folders = children.filter { it.isDirectory }.sortedWith(compareBy(NaturalOrder) { it.name })
        val looseBooks = children.any { !it.isDirectory && LocalNames.bookKind(it.name) != null }
        val ownName = access.displayName(key) ?: ""
        val libraryLike = folders.take(LAYOUT_SAMPLE).count { holdsSeriesFolders(it.key) }
        return FolderLayout(
            seriesAsOneLibrary = folders.size + if (looseBooks) 1 else 0,
            librariesInside = folders.map { it.name } + if (looseBooks) listOf(ownName) else emptyList(),
            looksLikeFolderOfLibraries = folders.isNotEmpty() && libraryLike * 2 > folders.take(LAYOUT_SAMPLE).size,
            folders = folders.size,
        )
    }

    /**
     * fork: counts the CBR files a scan would skip, as deep as books can lie (folder of libraries, library, series,
     * picture-folder book), so the add sheet can say they won't be available. Only lists folders; stops after
     * [CBR_LOOK_FOLDERS] of them so a very large folder can't keep it busy.
     */
    suspend fun lookForCbr(folder: PlatformFile): CbrLook? {
        val key = access.keyOf(folder) ?: return null
        var found = CbrLook(cbr = 0, readable = false, complete = true)
        var listed = 0
        var level = listOf(key)
        repeat(CBR_LOOK_DEPTH) {
            val next = mutableListOf<String>()
            for (dir in level) {
                if (listed++ >= CBR_LOOK_FOLDERS) return found.copy(complete = false)
                found = lookIn(dir, found, next)
            }
            level = next
        }
        return found
    }

    private suspend fun lookIn(dir: String, found: CbrLook, folders: MutableList<String>): CbrLook {
        var cbr = found.cbr
        var readable = found.readable
        for (entry in access.list(dir)) {
            when {
                LocalNames.isHidden(entry.name) -> Unit
                entry.isDirectory -> folders += entry.key
                LocalNames.isCbr(entry.name) -> cbr++
                LocalNames.bookKind(entry.name) != null || LocalNames.imageMediaType(entry.name) != null ->
                    readable = true
            }
        }
        return found.copy(cbr = cbr, readable = readable)
    }

    /**
     * Whether a folder holds series folders (folders with book files or folders of their own) rather than being a
     * series itself. A folder of image-folder books holds folders of images only, so it counts as a series.
     */
    private suspend fun holdsSeriesFolders(key: String): Boolean {
        val children = access.list(key).filterNot { LocalNames.isHidden(it.name) }
        if (children.any { !it.isDirectory && LocalNames.bookKind(it.name) != null }) return false
        return children.filter { it.isDirectory }.take(LAYOUT_SAMPLE).any { inner ->
            access.list(inner.key).any {
                !LocalNames.isHidden(it.name) && (it.isDirectory || LocalNames.bookKind(it.name) != null)
            }
        }
    }

    /** Adds [folder] as a folder of libraries: one per folder inside it, plus one for its loose book files. */
    suspend fun addGroup(folder: PlatformFile): AddResult {
        val key = access.keyOf(folder) ?: return AddResult.NotAFolder
        refusal(key)?.let { return it }
        val group = LocalLibraryGroup(id = Uuid.random().toHexDashString(), folder = key, addedDate = clock.now())
        localLibraries.saveGroup(group)
        rescanGroup(group.id)
        return AddResult.GroupAdded(group.id)
    }

    /**
     * Brings a folder of libraries in step with its folders, then scans its libraries: a new folder gets a library,
     * a library whose folder is gone is removed (its metadata files stay with the folder, so a renamed folder comes
     * back with its edits and progress). After "choose folder again" the libraries are matched by folder name, so
     * they keep their names and switches.
     */
    fun rescanGroup(groupId: String): Job = scope.launch {
        mutableGroupScans.update { it + groupId }
        try {
            val members = groupLock.withLock {
                // a folder that can't be listed right now changes nothing: its libraries stay and scan as usual
                // (each one shows as unreachable if its own folder can't be read)
                runCatching { syncGroup(groupId) }.getOrElse { e ->
                    if (e is CancellationException) throw e
                    logger.warn(e) { "Couldn't list the folder of libraries $groupId" }
                    localLibraries.findAll().filter { it.groupId == groupId }.map { it.libraryId }
                }
            }
            members.forEach { rescan(it).join() }
            localLibraries.findGroup(groupId)?.let { localLibraries.saveGroup(it.copy(lastScanDate = clock.now())) }
        } finally {
            mutableGroupScans.update { it - groupId }
        }
    }

    private val groupLock = Mutex()
    private val mutableGroupScans = MutableStateFlow<Set<String>>(emptySet())

    /** Folders of libraries being scanned (their libraries' own progress is in [scans]). */
    val groupScans: StateFlow<Set<String>> = mutableGroupScans.asStateFlow()

    /** Adds and removes the group's libraries to match its folders; returns the libraries to scan. */
    private suspend fun syncGroup(groupId: String): List<KomgaLibraryId> {
        val group = localLibraries.findGroup(groupId) ?: return emptyList()
        val members = localLibraries.findAll().filter { it.groupId == groupId }
        if (!access.isReachable(group.folder)) {
            localLibraries.saveGroup(group.copy(status = LocalLibraryStatus.UNREACHABLE))
            return members.map { it.libraryId } // each is marked unreachable by its own scan
        }
        localLibraries.saveGroup(group.copy(status = LocalLibraryStatus.READY))
        val children = access.list(group.folder).filterNot { LocalNames.isHidden(it.name) }
        // nothing at all where there were libraries: more likely a storage hiccup than an emptied folder, so
        // nothing is removed (each library shows as unreachable if its folder really is gone)
        if (children.isEmpty() && members.isNotEmpty()) return members.map { it.libraryId }
        val folders = children.filter { it.isDirectory }
        val looseBooks = children.any { !it.isDirectory && LocalNames.bookKind(it.name) != null }

        val unmatched = members.filterNot { it.rootFilesOnly }.toMutableList()
        val kept = listOfNotNull(syncLooseBooks(group, members.firstOrNull { it.rootFilesOnly }, looseBooks))
            .toMutableList()

        val byKey = unmatched.associateBy { it.folder }
        val newFolders = mutableListOf<LocalEntry>()
        for (folder in folders) {
            val member = byKey[folder.key]
            if (member != null) {
                unmatched.remove(member)
                kept += member.libraryId
            } else newFolders += folder
        }
        // the same folder under a new key (the folder was chosen again): match by name
        for (folder in newFolders) {
            val member = unmatched.firstOrNull { folderName(it.folder) == folder.name }
            if (member != null) {
                unmatched.remove(member)
                localLibraries.save(member.copy(folder = folder.key, status = LocalLibraryStatus.READY))
                libraries.find(member.libraryId)?.let { libraries.save(it.copy(root = folder.key)) }
                kept += member.libraryId
            } else kept += addMember(group, folder.key, LocalNames.seriesName(folder.name), rootOnly = false)
        }
        // only a library whose own folder really can't be read is removed: a listing that missed a folder
        // (a slow storage provider) must not take a library with it
        for (member in unmatched) {
            if (access.isReachable(member.folder)) kept += member.libraryId else removeMember(member)
        }
        return kept
    }

    /** The library of the group's loose book files: kept, added or removed; returns it when there is one. */
    private suspend fun syncLooseBooks(
        group: LocalLibraryGroup,
        member: LocalLibrary?,
        looseBooks: Boolean,
    ): KomgaLibraryId? = when {
        !looseBooks -> {
            member?.let { removeMember(it) }
            null
        }

        member == null -> addMember(
            group,
            group.folder,
            access.displayName(group.folder) ?: "Local library",
            rootOnly = true,
        )

        else -> {
            if (member.folder != group.folder) localLibraries.save(member.copy(folder = group.folder))
            member.libraryId
        }
    }

    /** The last part of a folder's path: its name, also for an old key that can't be read any more. */
    private fun folderName(key: String) =
        access.comparablePath(key).trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\')

    private suspend fun addMember(
        group: LocalLibraryGroup,
        key: String,
        name: String,
        rootOnly: Boolean,
    ): KomgaLibraryId {
        val library = LocalDevice.newLibrary(name, key)
        libraries.save(library)
        localLibraries.save(
            LocalLibrary(library.id, key, clock.now(), groupId = group.id, rootFilesOnly = rootOnly)
        )
        refreshIds()
        events.emit(KomgaEvent.LibraryAdded(library.id))
        return library.id
    }

    /** Removes a library of a folder of libraries; the folder's access stays (the group holds it). */
    private suspend fun removeMember(member: LocalLibrary) = lockFor(member.libraryId).withLock {
        libraryDelete.execute(member.libraryId)
        localLibraries.delete(member.libraryId)
        refreshIds()
    }

    /** Forgets a folder of libraries and all its libraries; nothing on disk changes. */
    suspend fun removeGroup(groupId: String) {
        val group = localLibraries.findGroup(groupId) ?: return
        groupLock.withLock {
            localLibraries.findAll().filter { it.groupId == groupId }.forEach { removeMember(it) }
            localLibraries.deleteGroup(groupId)
        }
        withContext(localIoDispatcher) { access.release(group.folder) }
    }

    /** Points an unreachable folder of libraries at a folder picked again; its libraries are matched by name. */
    suspend fun relocateGroup(groupId: String, folder: PlatformFile): AddResult {
        val group = localLibraries.findGroup(groupId)
        val key = access.keyOf(folder)
        if (group == null || key == null) return AddResult.NotAFolder
        val path = access.comparablePath(key)
        val clash = (localLibraries.findAll().filter { it.groupId != groupId }.map { it.folder } +
            localLibraries.findAllGroups().filter { it.id != groupId }.map { it.folder })
            .map { access.comparablePath(it) }
            .firstOrNull { LocalFolderGuard.isInside(path, it) || LocalFolderGuard.isInside(it, path) }
        if (clash != null) return AddResult.Overlaps(clash)
        if (group.folder != key) withContext(localIoDispatcher) { access.release(group.folder) }
        localLibraries.saveGroup(group.copy(folder = key, status = LocalLibraryStatus.READY))
        rescanGroup(groupId)
        return AddResult.GroupAdded(groupId)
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

    private suspend fun overlapping(path: String): String? {
        fun clashes(other: String): Boolean {
            val otherPath = access.comparablePath(other)
            return LocalFolderGuard.isInside(path, otherPath) || LocalFolderGuard.isInside(otherPath, path)
        }
        localLibraries.findAllGroups().firstOrNull { clashes(it.folder) }?.let { group ->
            return access.displayName(group.folder) ?: group.folder
        }
        return localLibraries.findAll().firstNotNullOfOrNull { other ->
            if (clashes(other.folder)) libraries.find(other.libraryId)?.name ?: other.folder else null
        }
    }

    suspend fun rename(libraryId: KomgaLibraryId, name: String) {
        val library = libraries.find(libraryId) ?: return
        if (localLibraries.find(libraryId) == null || name.isBlank()) return
        libraries.save(library.copy(name = name.trim()))
        refreshIds()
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
        // a library of a folder of libraries reads through the group's access, which stays; so does one kept from a
        // removed server (fork, 6 Dec), which reads through the download folder's
        if (local.groupId == null && !isInDownloads(local.folder)) {
            withContext(localIoDispatcher) { access.release(local.folder) }
        }
    }

    private suspend fun isInDownloads(key: String): Boolean = LocalFolderGuard.isInside(
        access.comparablePath(key),
        access.comparablePath(access.locationKey(downloadsDirectory.first())),
    )

    /** Scans one library in the background; a second request waits for the first. */
    fun rescan(libraryId: KomgaLibraryId): Job = scope.launch {
        lockFor(libraryId).withLock { scanNow(libraryId) }
    }

    /** Checks every library (reachable or not) and scans the reachable ones: run when the app starts. */
    fun rescanAll(): Job = scope.launch {
        val onTheirOwn = localLibraries.findAll().filter { it.groupId == null }
        localLibraries.findAllGroups().forEach { rescanGroup(it.id).join() }
        onTheirOwn.forEach { rescan(it.libraryId).join() }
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

    private companion object {
        /** Folders looked into when guessing a picked folder's layout. */
        const val LAYOUT_SAMPLE = 6

        /** fork: how deep [lookForCbr] goes and how many folders it lists at most. */
        const val CBR_LOOK_DEPTH = 4
        const val CBR_LOOK_FOLDERS = 1000
    }
}

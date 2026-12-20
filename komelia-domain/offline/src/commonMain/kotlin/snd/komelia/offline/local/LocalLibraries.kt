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
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.library.actions.LibraryDeleteAction
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.local.model.LocalLibrary
import snd.komelia.offline.local.model.LocalLibraryGroup
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komelia.offline.local.repository.LocalLibraryRepository
import snd.komelia.offline.media.repository.OfflineMediaRepository
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.sse.KomgaEvent
import kotlin.time.Clock
import kotlin.uuid.Uuid

private val logger = KotlinLogging.logger("snd.komelia.offline.local.LocalLibraries")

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
    private val books: OfflineBookRepository,
    private val scanner: LocalLibraryScanner,
    private val libraryDelete: LibraryDeleteAction,
    private val passwords: ArchivePasswords,
    private val media: OfflineMediaRepository,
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

        /** fork (6 Dec): a download folder added: a folder of libraries per server in it. */
        data class DownloadsAdded(val groupIds: List<String>) : AddResult
    }

    private val markers = FolderMarkers(access)

    private val mutableIds = MutableStateFlow<Set<KomgaLibraryId>>(emptySet())

    /** Which libraries are local (the library menu groups them under "Local"). */
    val libraryIds: StateFlow<Set<KomgaLibraryId>> = mutableIds.asStateFlow()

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
        describeLibrary(libraryId)
    }

    /** Names a folder of libraries (null or blank: its folder's own name) and sets its colour. */
    suspend fun setGroupLook(groupId: String, name: String?, colour: Long?) {
        localLibraries.setGroupLook(groupId, name?.trim()?.ifBlank { null }, colour)
        refreshIds()
        describeGroup(groupId)
    }

    /**
     * fork (the user, 6 Dec): a library's name and colour, in its folder's .komalilly folder, so adding the folder
     * again (after a reinstall, on another device) brings them back. What a downloaded library's file says about its
     * server stays. Only the app's own file is written; a failure leaves the library as it is.
     */
    private suspend fun describeLibrary(libraryId: KomgaLibraryId) {
        val local = localLibraries.find(libraryId) ?: return
        // the loose books of a folder of libraries are its own folder: that one is described by the group's file
        if (local.rootFilesOnly) return
        val library = libraries.find(libraryId) ?: return
        runCatching {
            val existing = markers.library(local.folder)
            val marker = existing?.copy(name = library.name, colour = local.colour)
                ?: LibrarySidecar(name = library.name, colour = local.colour)
            markers.writeLibrary(local.folder, marker)
        }.onFailure { e ->
            if (e is CancellationException) throw e
            logger.warn(e) { "Couldn't write the folder file of ${library.name}" }
        }
    }

    /**
     * fork (the user, 6 Dec): a folder of libraries' name and colour, in its .komalilly folder; a server's download
     * folder keeps saying it is that server's, with the new name and colour.
     */
    private suspend fun describeGroup(groupId: String) {
        val group = localLibraries.findGroup(groupId) ?: return
        runCatching {
            val server = markers.server(group.folder)
            if (server != null) markers.writeServer(group.folder, server.copy(name = group.name, colour = group.colour))
            else markers.writeFolder(group.folder, FolderSidecar(name = group.name, colour = group.colour))
        }.onFailure { e ->
            if (e is CancellationException) throw e
            logger.warn(e) { "Couldn't write the folder file of ${group.folder}" }
        }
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
        /** fork (6 Dec): the server a library added on its own was downloaded from (its folder's file says). */
        val cameFrom: String? = null,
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
        /** fork (6 Dec): in the app's own storage (a removed server's kept downloads): deleted with the app. */
        val goesWithTheApp: Boolean = false,
    )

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
            cameFrom = if (local.groupId != null) null else markers.library(local.folder)?.komga?.serverName,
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
                goesWithTheApp = access.goesWithTheApp(group.folder),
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
     * fork (the user, 6 Dec): a removed server's kept download folder ("<name> (kept)", [key]) as one folder of
     * libraries with the server's [name] and [colour], as when that server's folder is picked in Add: each library's
     * folder in it is a library (named from its folder file). Inside the download folder, so not refused for that.
     */
    suspend fun addKeptGroup(key: String, name: String, colour: Long?): AddResult {
        overlapping(access.comparablePath(key))?.let { return AddResult.Overlaps(it) }
        val group = LocalLibraryGroup(id = Uuid.random().toHexDashString(), folder = key, addedDate = clock.now())
        localLibraries.saveGroup(group)
        // the name and colour are kept apart from the rest (saveGroup leaves them as they are)
        localLibraries.setGroupLook(group.id, name, colour)
        refreshIds()
        rescanGroup(group.id)
        return AddResult.GroupAdded(group.id)
    }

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

    /** fork (6 Dec): what a picked folder's own file says it is (see [FolderMarkers]); null for an ordinary one. */
    suspend fun marked(folder: PlatformFile): FolderMarkers.Marked? =
        access.keyOf(folder)?.let { markers.whatIs(it) }

    /**
     * fork (the user, 6 Dec): Komalilly's download folder (from a reinstall, or another device) added: each server's
     * folder in it becomes a folder of libraries, with the server's name and colour, so its libraries are libraries
     * (added as one folder of libraries, they'd be series). Other folders in it are left out.
     */
    suspend fun addDownloads(folder: PlatformFile, servers: List<FolderMarkers.ServerFolder>): AddResult {
        val key = access.keyOf(folder) ?: return AddResult.NotAFolder
        refusal(key)?.let { return it }
        val ids = servers.map { server ->
            val group = LocalLibraryGroup(
                id = Uuid.random().toHexDashString(),
                folder = server.key,
                addedDate = clock.now(),
            )
            localLibraries.saveGroup(group)
            // the name and colour are kept apart from the rest (saveGroup leaves them as they are)
            localLibraries.setGroupLook(group.id, server.name, server.colour)
            group.id
        }
        refreshIds()
        ids.forEach { rescanGroup(it) }
        return AddResult.DownloadsAdded(ids)
    }

    /**
     * Brings a folder of libraries in step with its folders, then scans its libraries: a new folder gets a library,
     * a library whose folder is gone is removed (its metadata files stay with the folder, so a renamed folder comes
     * back with its edits and progress). After "choose folder again" the libraries are matched by folder name, so
     * they keep their names and switches.
     */
    fun rescanGroup(groupId: String): Job = scope.launch { rescanGroupNow(groupId, ScanKind.ASKED) }

    private suspend fun rescanGroupNow(groupId: String, kind: ScanKind) {
        if (!kind.isQuiet) mutableGroupScans.update { it + groupId }
        try {
            val members = groupLock.withLock {
                // a folder that can't be listed right now changes nothing: its libraries stay and scan as usual
                // (each one shows as unreachable if its own folder can't be read)
                runCatching { syncGroup(groupId, kind) }.getOrElse { e ->
                    if (e is CancellationException) throw e
                    logger.warn(e) { "Couldn't list the folder of libraries $groupId" }
                    localLibraries.findAll().filter { it.groupId == groupId }.map { it.libraryId }
                }
            }
            members.forEach { scanLocked(it, kind) }
            if (!kind.isQuiet) localLibraries.findGroup(groupId)
                ?.let { localLibraries.saveGroup(it.copy(lastScanDate = clock.now())) }
        } finally {
            mutableGroupScans.update { it - groupId }
        }
    }

    private val groupLock = Mutex()
    private val mutableGroupScans = MutableStateFlow<Set<String>>(emptySet())

    /** Folders of libraries being scanned (their libraries' own progress is in [scans]). */
    val groupScans: StateFlow<Set<String>> = mutableGroupScans.asStateFlow()

    /** Adds and removes the group's libraries to match its folders; returns the libraries to scan. */
    private suspend fun syncGroup(groupId: String, kind: ScanKind): List<KomgaLibraryId> {
        val group = localLibraries.findGroup(groupId) ?: return emptyList()
        val members = localLibraries.findAll().filter { it.groupId == groupId }
        // each is marked unreachable by its own scan
        if (!noteReachable(group)) return members.map { it.libraryId }
        val children = access.list(group.folder).filterNot { LocalNames.isHidden(it.name) }
        // nothing at all where there were libraries: more likely a storage hiccup than an emptied folder, so
        // nothing is removed (each library shows as unreachable if its folder really is gone)
        if (children.isEmpty() && members.isNotEmpty()) return members.map { it.libraryId }
        val looseBooks = children.any { !it.isDirectory && LocalNames.bookKind(it.name) != null }

        val byKey = members.filterNot { it.rootFilesOnly }.associateBy { it.folder }
        val (known, newFolders) = children.filter { it.isDirectory }.partition { it.key in byKey }
        val unmatched = (byKey.values - known.map { byKey.getValue(it.key) }.toSet()).toMutableList()
        val kept = listOfNotNull(syncLooseBooks(group, members.firstOrNull { it.rootFilesOnly }, looseBooks)) +
            known.map { byKey.getValue(it.key).libraryId }
        // the same folder under a new key: chosen again (the same name), or renamed (the same series in it)
        val chosenAgainOrNew = newFolders.map { folder ->
            val member = unmatched.firstOrNull { folderName(it.folder) == folder.name } ?: renamedTo(folder, unmatched)
            if (member != null) {
                unmatched.remove(member)
                moveMember(member, folder)
            } else addMember(group, folder.key, memberName(folder), rootOnly = false)
        }
        val (staying, gone) = unmatched.partition { staysWithoutFolder(it, kind) }
        gone.forEach { removeMember(it) }
        return kept + chosenAgainOrNew + staying.map { it.libraryId }
    }

    /** Whether the folder of libraries can be read now, kept with it. */
    private suspend fun noteReachable(group: LocalLibraryGroup): Boolean {
        val reachable = access.isReachable(group.folder)
        val status = if (reachable) LocalLibraryStatus.READY else LocalLibraryStatus.UNREACHABLE
        if (group.status != status) localLibraries.saveGroup(group.copy(status = status))
        return reachable
    }

    /** The library [member]'s folder is [folder] now. */
    private suspend fun moveMember(member: LocalLibrary, folder: LocalEntry): KomgaLibraryId {
        localLibraries.save(member.copy(folder = folder.key, status = LocalLibraryStatus.READY))
        libraries.find(member.libraryId)?.let { library ->
            // named after its folder, it goes on being that; a name of your own stays
            val namedAfterFolder = library.name == LocalNames.seriesName(folderName(member.folder))
            val name = if (namedAfterFolder) LocalNames.seriesName(folder.name) else library.name
            libraries.save(library.copy(root = folder.key, name = name))
        }
        return member.libraryId
    }

    /**
     * Whether a library whose folder wasn't listed stays. Only one whose own folder really can't be read is removed:
     * a listing that missed a folder (a slow storage provider) must not take a library with it. And a check made by
     * itself removes nothing that holds anything: the bud says the folder is missing, and it may be back in a moment.
     */
    private suspend fun staysWithoutFolder(member: LocalLibrary, kind: ScanKind): Boolean =
        access.isReachable(member.folder) ||
            (kind.isQuiet && series.findAllByLibraryId(member.libraryId).isNotEmpty())

    /** The missing library that [folder] is, renamed: most of its series are folders in it. */
    private suspend fun renamedTo(folder: LocalEntry, missing: List<LocalLibrary>): LocalLibrary? {
        if (missing.isEmpty()) return null
        val inside = access.list(folder.key).filter { it.isDirectory }.map { it.name }.toSet()
        return missing.firstOrNull { member ->
            val known = series.findAllByLibraryId(member.libraryId).filterNot { it.deleted }.map { folderName(it.url) }
            known.isNotEmpty() && known.count { it in inside } * 2 > known.size && !access.isReachable(member.folder)
        }
    }

    /** A new library's name: its folder's file's (a downloaded library), else its folder's without a download id. */
    private suspend fun memberName(folder: LocalEntry): String =
        markers.library(folder.key)?.name ?: LocalNames.seriesName(folder.name)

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
        // one kept from a removed server reads through the download folder's access, which stays
        if (!isInDownloads(group.folder)) withContext(localIoDispatcher) { access.release(group.folder) }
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
        describeLibrary(library.id)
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
        describeLibrary(libraryId)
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

    /**
     * Opens a protected book with [password] and reads it. False: that isn't its password. One that fits is tried on
     * the other protected books too, in the background, and forgotten when the app is closed, unless it is to be [kept].
     * Throws when the file can't be read.
     */
    suspend fun unlock(bookId: KomgaBookId, password: String, kept: Boolean): Boolean {
        val book = books.get(bookId)
        val library = checkNotNull(localLibraries.find(book.libraryId)) { "Not a book of this device's libraries" }
        if (!withContext(localIoDispatcher) { scanner.opensWith(book, password) }) return false
        passwords.remember(password, kept)
        announce(book.libraryId, withContext(localIoDispatcher) { scanner.readAnew(library, book) })
        scope.launch { scanAll(ScanKind.UNLOCKED) }
        return true
    }

    /** How many passwords of protected books are remembered for the next start. */
    suspend fun rememberedPasswords(): Int {
        passwords.load()
        return passwords.kept.size
    }

    /** Protected books ask for their password again: the libraries are looked through for them. */
    suspend fun forgetPasswords() {
        passwords.forgetAll()
        rescanAll()
    }

    /** Why a scan runs, which decides how much of it is shown. */
    private enum class ScanKind {
        /** Someone asked for it: shown as it goes, and books that couldn't be read are tried again. */
        ASKED,

        /** The app started: shown as it goes. */
        START,

        /** A check the app makes by itself: nothing is shown until it finds something. */
        QUIET,

        /** As [QUIET], and books that needed a password are tried again: one was typed in. */
        UNLOCKED,
        ;

        val isQuiet get() = this == QUIET || this == UNLOCKED
    }

    /** Scans one library in the background; a second request waits for the first. */
    fun rescan(libraryId: KomgaLibraryId): Job = scope.launch { scanLocked(libraryId, ScanKind.ASKED) }

    /** Checks every library (reachable or not) and scans the reachable ones; [atStart]: as the app starts. */
    fun rescanAll(atStart: Boolean = false): Job = scope.launch {
        val locked = if (atStart) lockAgain() else 0
        scanAll(if (atStart) ScanKind.START else ScanKind.ASKED)
        // their password may have been agreed to since
        if (locked > 0 && passwords.kept.isNotEmpty()) scanAll(ScanKind.UNLOCKED)
    }

    /** Books whose password was only to last until the app was closed ask for it again. */
    private suspend fun lockAgain(): Int = try {
        media.lockAgain()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.warn(e) { "Protected books couldn't be locked again" }
        0
    }

    /**
     * fork (11 Dec): looks for files added, changed, renamed or gone since the last look, without showing that it
     * does (see [LocalFolderWatch]). Cheap when nothing is: it lists the folders and reads no file.
     */
    suspend fun checkQuietly() = scanAll(ScanKind.QUIET)

    private suspend fun scanAll(kind: ScanKind) {
        val onTheirOwn = localLibraries.findAll().filter { it.groupId == null }
        localLibraries.findAllGroups().forEach { rescanGroupNow(it.id, kind) }
        onTheirOwn.forEach { scanLocked(it.libraryId, kind) }
    }

    /**
     * A folder added to the app that can't be read now: [id] a library's or a folder of libraries'. [noLeave] (fork,
     * 19 Dec): it may be there, but the system no longer lets the app read it; [chooseAgain] mends that.
     */
    data class MissingFolder(
        val id: String,
        val name: String,
        val colour: Long?,
        val noLeave: Boolean = false,
        /** fork (19 Dec): the folder's key, and the libraries in it (one, or a folder of libraries' members). */
        val key: String? = null,
        val libraryIds: Set<String> = emptySet(),
    )

    /** What came of choosing a folder again whose leave was gone. */
    sealed interface ChosenAgain {
        /** It was the same folder: its books open again, nothing in it changed. */
        data object Restored : ChosenAgain

        /** Another folder was chosen; nothing changed. [expected]: where the right one is, for people. */
        data class NotThatFolder(val expected: String) : ChosenAgain

        /** The library or folder of libraries isn't in the app any more, or the choice wasn't a folder. */
        data object Gone : ChosenAgain
    }

    /**
     * fork (19 Dec, item 7 of the integration-test review): the folder [id] ([MissingFolder.id]) chosen again after the
     * system's leave to read it was lost. Only the same folder is taken: then the leave the picker took is all it
     * needed, and the library (or every library in the folder of libraries) goes on as it was, nothing scanned anew.
     * Another folder changes nothing, and the leave taken for it is given back unless something else uses it. Moving a
     * library to another folder is "Choose folder again" in Settings, on purpose.
     */
    suspend fun chooseAgain(id: String, folder: PlatformFile): ChosenAgain {
        val picked = access.keyOf(folder) ?: return ChosenAgain.Gone
        val group = localLibraries.findGroup(id)
        val library = if (group == null) localLibraries.findAll().firstOrNull { it.libraryId.value == id } else null
        val downloads = if (id == DOWNLOADS_FOLDER_ID) access.locationKey(downloadsDirectory.first()) else null
        val expected = group?.folder ?: library?.folder ?: downloads ?: return ChosenAgain.Gone
        if (access.comparablePath(picked) != access.comparablePath(expected)) {
            if (!isUsed(picked)) withContext(localIoDispatcher) { access.release(picked) }
            return ChosenAgain.NotThatFolder(access.displayPath(expected))
        }
        if (group != null) {
            noteReachable(group)
            val members = localLibraries.findAll().filter { it.groupId == group.id }
            members.forEach { scanLocked(it.libraryId, ScanKind.QUIET) }
        } else if (library != null) scanLocked(library.libraryId, ScanKind.QUIET)
        return ChosenAgain.Restored
    }

    /** Whether a library, a folder of libraries or the downloads use the picked folder [key]. */
    private suspend fun isUsed(key: String): Boolean {
        val path = access.comparablePath(key)
        val used = localLibraries.findAll().map { it.folder } + localLibraries.findAllGroups().map { it.folder } +
            access.locationKey(downloadsDirectory.first())
        return used.any { access.comparablePath(it) == path }
    }

    /** The added folders that can't be read now; a folder of libraries counts once, not with each library in it. */
    suspend fun missingFolders(): List<MissingFolder> {
        val groups = localLibraries.findAllGroups()
        val missingGroups = groups.filterNot { access.isReachable(it.folder) }
        val missingGroupIds = missingGroups.map { it.id }.toSet()
        val all = localLibraries.findAll()
        return missingGroups.map { group ->
            val members = all.filter { it.groupId == group.id }.map { it.libraryId.value }.toSet()
            val noLeave = !access.hasLeave(group.folder)
            MissingFolder(group.id, groupName(group), group.colour, noLeave, group.folder, members)
        } + all.filter { it.groupId !in missingGroupIds && !access.isReachable(it.folder) }.map { local ->
            val colour = local.colour ?: groups.firstOrNull { it.id == local.groupId }?.colour
            val name = libraries.find(local.libraryId)?.name ?: folderName(local.folder)
            val id = local.libraryId.value
            MissingFolder(id, name, colour, !access.hasLeave(local.folder), local.folder, setOf(id))
        }
    }

    private suspend fun scanLocked(libraryId: KomgaLibraryId, kind: ScanKind) =
        lockFor(libraryId).withLock { scanNow(libraryId, kind) }

    private suspend fun scanNow(libraryId: KomgaLibraryId, kind: ScanKind) {
        val local = localLibraries.find(libraryId) ?: return
        val quiet = kind.isQuiet
        if (!access.isReachable(local.folder)) {
            if (quiet && local.status == LocalLibraryStatus.UNREACHABLE) return
            localLibraries.save(local.copy(status = LocalLibraryStatus.UNREACHABLE))
            events.emit(KomgaEvent.LibraryChanged(libraryId))
            return
        }
        if (!quiet) localLibraries.save(local.copy(status = LocalLibraryStatus.SCANNING))
        val found = scanFolder(local, kind)
        val changed = found?.changedSeries.orEmpty().isNotEmpty()
        if (!quiet || changed) logger.info { "Scanned local library ${local.folder}: $found" }
        val after = afterScan(local, found)
        if (!quiet || changed || after.status != local.status) {
            localLibraries.save(after)
            events.emit(KomgaEvent.LibraryChanged(libraryId))
        }
        if (found != null) announce(libraryId, found)
    }

    /** [local] as it is after a scan that [found] something, or failed (null): perhaps its folder went away. */
    private suspend fun afterScan(local: LocalLibrary, found: LocalLibraryScanner.Result?): LocalLibrary = when {
        found != null -> local.copy(status = LocalLibraryStatus.READY, lastScanDate = clock.now())
        access.isReachable(local.folder) -> local.copy(status = LocalLibraryStatus.READY)
        else -> local.copy(status = LocalLibraryStatus.UNREACHABLE)
    }

    /** The scan itself, with its progress shown unless it is a quiet one that finds nothing; null when it failed. */
    private suspend fun scanFolder(local: LocalLibrary, kind: ScanKind): LocalLibraryScanner.Result? {
        val id = local.libraryId
        val name = libraries.find(id)?.name
        return try {
            val readAgain = when (kind) {
                ScanKind.ASKED -> LocalLibraryScanner.ReadAgain.FAILED
                ScanKind.UNLOCKED -> LocalLibraryScanner.ReadAgain.PROTECTED
                else -> LocalLibraryScanner.ReadAgain.NONE
            }
            passwords.load()
            scanner.scan(local, name, readAgain) { done, total, found ->
                if (!kind.isQuiet || found.changedSeries.isNotEmpty())
                    mutableScans.update { it + (id to ScanProgress(done, total)) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // an error too, not only an exception: a broken file must not end the app's other scans
            logger.warn(e) { "Scan of ${local.folder} failed" }
            null
        } finally {
            mutableScans.update { it - id }
        }
    }

    /** Tells the screens, and a reader with one of the books open, what a scan found different. */
    private suspend fun announce(libraryId: KomgaLibraryId, found: LocalLibraryScanner.Result) {
        books.findIn(found.changedBooks).forEach { events.emit(KomgaEvent.BookChanged(it.id, it.seriesId, libraryId)) }
        found.changedSeries.forEach { events.emit(KomgaEvent.SeriesChanged(it, libraryId)) }
    }

    private suspend fun lockFor(libraryId: KomgaLibraryId): Mutex =
        locksGuard.withLock { scanLocks.getOrPut(libraryId) { Mutex() } }

    // Last of all: the first look runs on another thread, and may start before the constructor has finished. Placed
    // further up, it could find the flows below it not made yet and stop: local libraries' names and colours were
    // then missing until one of them changed (seen 19 Dec, on Linux)
    init {
        scope.launch { refreshIds() }
    }

    companion object {
        /** Folders looked into when guessing a picked folder's layout. */
        private const val LAYOUT_SAMPLE = 6

        /** fork (19 Dec): [MissingFolder.id] of the folder downloads are kept in, when its leave is gone. */
        const val DOWNLOADS_FOLDER_ID = "downloads"
    }
}

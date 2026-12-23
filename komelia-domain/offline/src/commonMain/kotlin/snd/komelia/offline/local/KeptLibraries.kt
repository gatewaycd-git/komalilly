// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.local.model.LocalLibrary
import snd.komelia.offline.local.model.LocalLibraryGroup
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komelia.offline.local.repository.LocalLibraryRepository
import snd.komelia.offline.series.model.OfflineSeries
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komelia.offline.sync.safeFileName
import snd.komga.client.library.KomgaLibraryId
import kotlin.time.Instant

private val logger = KotlinLogging.logger("snd.komelia.offline.local.KeptLibraries")

/** fork (6 Dec): the folders a removed server's downloads are kept in: "<name> (kept)", then "(kept 2)" and on. */
object KeptFolders {
    private val pattern = Regex(""".+ \(kept( \d+)?\)""")

    fun isKept(name: String): Boolean = pattern.matches(name)

    /** "<name> (kept)", or the first "(kept N)" not in [taken]. */
    fun freeName(name: String, taken: Set<String>): String {
        val base = safeFileName(name)
        return generateSequence(1) { it + 1 }
            .map { if (it == 1) "$base (kept)" else "$base (kept $it)" }
            .first { it !in taken }
    }

    /** The name a kept folder was made from: "Primrose (kept 2)" -> "Primrose". */
    fun baseName(folderName: String): String = folderName.replace(Regex(""" \(kept( \d+)?\)$"""), "")
}

/**
 * fork (the user, 6 Dec): a removed server's downloads kept as local libraries stay part of the downloads: when the
 * download location changes (with Move downloads on), each kept folder moves too, like the downloads. Only kept
 * folders move: a folder you added yourself is never moved, and can't be in the download location (it's refused).
 *
 * A folder is copied file by file and checked, then its libraries, series and books are pointed at the copies (the
 * same ids, so reading progress and covers stay), and only then is the old folder deleted. When anything fails, the
 * copy is deleted and the library stays where it was, readable.
 */
class KeptLibraries(
    private val access: LocalFolderAccess,
    private val localLibraries: LocalLibraryRepository,
    private val libraries: OfflineLibraryRepository,
    private val series: OfflineSeriesRepository,
    private val books: OfflineBookRepository,
    private val rescan: suspend (KomgaLibraryId) -> Unit,
) {
    data class Result(val moved: Int, val failed: Int)

    /** A kept folder and the local libraries in it. */
    class Kept(
        val folder: LocalEntry,
        val libraries: List<LocalLibrary>,
        /** fork (6 Dec): the folder of libraries it is (since Keep makes one), or any in it. */
        val groups: List<LocalLibraryGroup> = emptyList(),
    )

    private val markers = FolderMarkers(access)

    /**
     * The kept folders directly in [rootKey] that hold local libraries. A folder is kept when its own file says so
     * (also after being renamed); one without a file (made before there were any) by its "(kept)" name.
     */
    suspend fun keptIn(rootKey: String): List<Kept> {
        val folders = withContext(localIoDispatcher) { access.list(rootKey) }
            .filter { it.isDirectory && !LocalNames.isHidden(it.name) }
            .filter { folder -> markers.server(folder.key)?.kept ?: KeptFolders.isKept(folder.name) }
        if (folders.isEmpty()) return emptyList()
        val all = localLibraries.findAll()
        val allGroups = localLibraries.findAllGroups()
        return folders.mapNotNull { folder ->
            val path = access.comparablePath(folder.key)
            val inside = all.filter { LocalFolderGuard.isInside(access.comparablePath(it.folder), path) }
            val groups = allGroups.filter { LocalFolderGuard.isInside(access.comparablePath(it.folder), path) }
            // a folder of libraries counts before its first scan has found its libraries
            if (inside.isEmpty() && groups.isEmpty()) null else Kept(folder, inside, groups)
        }
    }

    /** Whether [key] is a kept library's folder, or inside one, in the download location [rootKey]. */
    suspend fun isKeptLibrary(rootKey: String, key: String): Boolean {
        val path = access.comparablePath(key)
        return keptIn(rootKey).any { kept -> LocalFolderGuard.isInside(path, access.comparablePath(kept.folder.key)) }
    }

    /** Why a folder can't be the download location: it is in one of your local libraries, or holds one. */
    data class Clash(val libraryName: String, val holdsIt: Boolean)

    /**
     * fork (the user, 6 Dec): the download location can't be in a local library (the library would list the
     * downloads as its own books too) or hold one (the downloads and the library would mix). Kept libraries in the
     * [current] location don't count when [keptMove], as they move along. Null: [folder] can be the location.
     */
    suspend fun downloadLocationClash(folder: PlatformFile, current: PlatformFile, keptMove: Boolean): Clash? {
        val path = access.comparablePath(access.locationKey(folder))
        val movingKept = if (!keptMove) emptyList()
        else runCatching { keptIn(access.locationKey(current)) }.getOrElse { e ->
            if (e is CancellationException) throw e
            emptyList()
        }
        // never into a kept folder that is about to move (it would be moved into itself)
        movingKept.firstOrNull { LocalFolderGuard.isInside(path, access.comparablePath(it.folder.key)) }?.let { into ->
            val name = into.libraries.firstOrNull()?.let { libraries.find(it.libraryId)?.name }
                ?: into.groups.firstNotNullOfOrNull { it.name } ?: into.folder.name
            return Clash(name, holdsIt = true)
        }
        val moving = movingKept.map { access.comparablePath(it.folder.key) }
        val groups = localLibraries.findAllGroups().map { group ->
            group.folder to (group.name ?: access.displayName(group.folder) ?: group.folder)
        }
        val singles = localLibraries.findAll().filter { it.groupId == null }.map { local ->
            local.folder to (libraries.find(local.libraryId)?.name ?: local.folder)
        }
        for ((folderKey, name) in groups + singles) {
            val libraryPath = access.comparablePath(folderKey)
            if (LocalFolderGuard.isInside(path, libraryPath)) return Clash(name, holdsIt = false)
            val movesAlong = moving.any { LocalFolderGuard.isInside(libraryPath, it) }
            if (LocalFolderGuard.isInside(libraryPath, path) && !movesAlong) return Clash(name, holdsIt = true)
        }
        return null
    }

    /** Moves every kept folder in [from] into [to]. */
    suspend fun moveAll(from: PlatformFile, to: PlatformFile): Result {
        val fromKey = access.locationKey(from)
        val toKey = access.locationKey(to)
        if (access.comparablePath(fromKey) == access.comparablePath(toKey)) return Result(0, 0)
        val kept = runCatching { keptIn(fromKey) }.getOrElse { e ->
            if (e is CancellationException) throw e
            // the old location can't be read: nothing of it can be moved, and nothing is lost
            logger.warn(e) { "Can't look for kept libraries in $fromKey" }
            return Result(0, 0)
        }
        var moved = 0
        var failed = 0
        for (folder in kept) if (moveOne(folder, toKey)) moved++ else failed++
        return Result(moved, failed)
    }

    private suspend fun moveOne(kept: Kept, toKey: String): Boolean {
        val copied = mutableMapOf<String, LocalEntry>()
        val target = try {
            withContext(localIoDispatcher) {
                val taken = access.list(toKey).map { it.name }.toSet()
                val name = KeptFolders.freeName(KeptFolders.baseName(kept.folder.name), taken)
                val target = checkNotNull(access.childFolder(toKey, name, create = true)) { "Can't make $name" }
                // only a folder made just now is ever filled (and removed again when copying fails): one with
                // anything in it already isn't ours, and is left alone
                check(access.list(target).isEmpty()) { "$name is already there with files in it" }
                copied[access.comparablePath(kept.folder.key)] = LocalEntry(target, name, true, 0, 0)
                copyTree(kept.folder.key, target, copied, listOf(access.realPath(target)))
                target
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Couldn't copy ${kept.folder.name}: it stays where it is" }
            copied[access.comparablePath(kept.folder.key)]?.let { removeQuietly(it.key) }
            return false
        }

        val before = kept.libraries.map { snapshot(it) }
        try {
            before.forEach { point(it, copied) }
            for (group in kept.groups) {
                val copy = checkNotNull(copied[access.comparablePath(group.folder)]) { "${group.folder} wasn't copied" }
                localLibraries.saveGroup(group.copy(folder = copy.key, status = LocalLibraryStatus.READY))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Couldn't point ${kept.folder.name}'s libraries at the copy: they stay where they were" }
            runCatching {
                before.forEach { restore(it) }
                kept.groups.forEach { localLibraries.saveGroup(it) }
            }.onFailure { logger.warn(it) { "Couldn't restore them" } }
            removeQuietly(target)
            return false
        }
        kept.libraries.forEach { library ->
            runCatching { rescan(library.libraryId) }.onFailure { e ->
                if (e is CancellationException) throw e
                logger.warn(e) { "Couldn't rescan ${library.libraryId} after moving it" }
            }
        }
        // the books are read from the copy now: the old folder only takes space. It goes only when, looked at again
        // now, everything in it has a copy of the same size (a file can't be listed, or came in meanwhile: both stay)
        withContext(localIoDispatcher) {
            val whole = runCatching { allCopied(kept.folder.key, copied) }.getOrElse { e ->
                if (e is CancellationException) throw e
                logger.warn(e) { "Couldn't check the copy of ${kept.folder.name}" }
                false
            }
            if (!whole) {
                logger.warn { "Moved ${kept.folder.name}, but not everything in the old folder has a copy: it stays" }
                return@withContext
            }
            runCatching { access.deleteFolder(kept.folder.key) }
                .onFailure { logger.warn(it) { "Moved ${kept.folder.name}, but the old folder couldn't be deleted" } }
        }
        return true
    }

    /** fork (6 Dec): whether every file and folder now in [fromKey] has a copy in [copied], files of the same size. */
    private suspend fun allCopied(fromKey: String, copied: Map<String, LocalEntry>): Boolean {
        for (child in access.list(fromKey)) {
            val copy = copied[access.comparablePath(child.key)] ?: return false
            val same = if (child.isDirectory) copy.isDirectory && allCopied(child.key, copied)
            else !copy.isDirectory && copy.size == child.size
            if (!same) return false
        }
        return true
    }

    /**
     * Copies everything in [fromKey] into [toKey], checking each file's size; [copied]: old path -> new entry.
     *
     * fork (23 Dec): what a link in it leads to is copied like the rest (the library lists the books there), but not
     * a link leading back to a folder it is in, or to one that holds the copy: that would go on until the storage is
     * full. [openFolders]: where the copy and the folders being copied really are.
     */
    private suspend fun copyTree(
        fromKey: String,
        toKey: String,
        copied: MutableMap<String, LocalEntry>,
        openFolders: List<String>,
    ) {
        val place = access.realPath(fromKey)
        check(openFolders.none { LocalFolderGuard.isInside(it, place) }) { "A link in $fromKey leads back to itself" }
        val children = access.list(fromKey)
        for (child in children.filter { !it.isDirectory }) access.copyFile(child.key, toKey, child.name)
        for (child in children.filter { it.isDirectory }) {
            val folder = access.childFolder(toKey, child.name, create = true)
            checkNotNull(folder) { "Can't make ${child.name}" }
            copyTree(child.key, folder, copied, openFolders + place)
        }
        // the copies as the storage lists them: their keys and times are what the rows get
        val made = access.list(toKey).associateBy { it.name }
        for (child in children) {
            val copy = checkNotNull(made[child.name]) { "${child.name} wasn't copied" }
            check(child.isDirectory || copy.size == child.size) {
                "${child.name} was copied short: ${copy.size} of ${child.size} bytes"
            }
            copied[access.comparablePath(child.key)] = copy
        }
    }

    /** A library with its series and books as they are, to point at the copy (or back, when that fails). */
    private class Snapshot(
        val local: LocalLibrary,
        val series: List<OfflineSeries>,
        val books: List<OfflineBook>,
    )

    private suspend fun snapshot(local: LocalLibrary): Snapshot {
        val all = series.findAllByLibraryId(local.libraryId)
        return Snapshot(local, all, all.flatMap { books.findAll(it.id) })
    }

    private suspend fun point(before: Snapshot, copied: Map<String, LocalEntry>) {
        fun copyOf(key: String) = copied[access.comparablePath(key)]
        val folder = checkNotNull(copyOf(before.local.folder)) { "${before.local.folder} wasn't copied" }.key
        localLibraries.save(before.local.copy(folder = folder, status = LocalLibraryStatus.READY))
        libraries.find(before.local.libraryId)?.let { libraries.save(it.copy(root = folder)) }
        // a series or book whose file was already gone stays as it was: the rescan marks it missing
        for (one in before.series) copyOf(one.url)?.let { series.save(one.copy(url = it.key)) }
        for (book in before.books) {
            val copy = copyOf(book.url) ?: continue
            books.save(
                book.copy(
                    url = copy.key,
                    fileDownloadPath = access.fileOf(copy.key),
                    // the copy's own time: the rescan then sees the same book, not a changed one
                    localFileLastModified = Instant.fromEpochMilliseconds(copy.lastModified),
                )
            )
        }
    }

    private suspend fun restore(before: Snapshot) {
        localLibraries.save(before.local)
        libraries.find(before.local.libraryId)?.let { libraries.save(it.copy(root = before.local.folder)) }
        before.series.forEach { series.save(it) }
        before.books.forEach { books.save(it) }
    }

    private suspend fun removeQuietly(key: String) = withContext(localIoDispatcher) {
        runCatching { access.deleteFolder(key) }.onFailure { logger.warn(it) { "Couldn't remove the copy $key" } }
    }
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import snd.komelia.offline.isDeviceFull

/** The copy a new download takes the place of, while it does (see [putInPlace]). */
internal const val REPLACED_DOWNLOAD_SUFFIX = ".komalilly-old"

/** Files are put into the download folders one at a time, and a copy left aside isn't put back in the middle of it. */
internal val downloadPlacingMutex = Mutex()

/** The folder a download is in, as far as [putInPlace] needs it. */
internal interface DownloadFolder<F : Any> {
    fun find(name: String): F?

    /** Gives [file] the name [name], which no other file here has; the file as it is now, or null when refused. */
    fun rename(file: F, name: String): F?
    fun delete(file: F): Boolean
}

/**
 * fork (23 Dec): makes the finished [part] the file [name], where the storage can't replace a file in one step (the
 * folder picked on Android). The old copy is only moved aside, and deleted once the new one has its name; when that
 * fails it gets its name back. It used to be deleted first, and then the new one too when it couldn't be renamed.
 */
internal fun <F : Any> DownloadFolder<F>.putInPlace(part: F, name: String): F {
    val old = find(name)
    if (old == null) return rename(part, name) ?: throw DownloadNotSavedException()

    // one an app ended in between left behind: the copy at [name] is newer
    find(name + REPLACED_DOWNLOAD_SUFFIX)?.let { delete(it) }
    val aside = rename(old, name + REPLACED_DOWNLOAD_SUFFIX) ?: throw DownloadNotSavedException()
    val placed = rename(part, name)
    if (placed == null) {
        // refused as well: it stays aside, for putBackLeftAside
        rename(aside, name)
        throw DownloadNotSavedException()
    }
    delete(aside)
    return placed
}

/**
 * Gives the copy that was moved aside its name back when nothing took its place: the app was ended in between, or the
 * storage refused it then. Whether it did.
 */
internal fun <F : Any> DownloadFolder<F>.putBackLeftAside(name: String): Boolean {
    if (find(name) != null) return false
    val aside = find(name + REPLACED_DOWNLOAD_SUFFIX) ?: return false
    return rename(aside, name) != null
}

/**
 * A finished download that couldn't be put in its place. Not an IOException: those are taken for the network's, and
 * the user would read that the server can't be reached. The book isn't named: wherever this is told, its title is too.
 */
class DownloadNotSavedException(cause: Throwable? = null) : Exception(
    "It couldn't be saved in the download folder. If you had a copy before, it is still there.",
    cause,
)

/**
 * fork (23 Dec): the download folder can't be written to: a card taken out, a drive not connected, a folder Komalilly
 * may no longer use. As [DownloadNotSavedException], not an IOException.
 */
class DownloadFolderException(cause: Throwable) : Exception(
    "The download folder can't be used right now. If it's on a memory card or a drive, connect it again. " +
        "You can also choose another folder in Settings › Downloads & offline.",
    cause,
)

/** What fails in [action] is this device's folder, not the server: said so. A full device has words of its own. */
internal inline fun <T> inDownloadFolder(action: () -> T): T = try {
    action()
} catch (e: CancellationException) {
    throw e
} catch (e: DownloadNotSavedException) {
    throw e
} catch (e: Exception) {
    throw if (isDeviceFull(e)) e else DownloadFolderException(e)
}

/**
 * Downloaded files that are still there after they were to be deleted. [isOutOfReach]: the folder they are in can't be
 * reached (a card taken out, a drive not connected, a folder Komalilly may no longer use).
 */
class DownloadNotDeletedException(val names: List<String>, val isOutOfReach: Boolean = false) :
    Exception(notDeletedWords(names, isOutOfReach))

private fun notDeletedWords(names: List<String>, isOutOfReach: Boolean): String {
    val listed = names.take(NAMES_LISTED).joinToString(", ") { "“$it”" } + if (names.size > NAMES_LISTED) ", …" else ""
    val what = if (names.size == 1) listed else "${names.size} files"
    val why =
        if (isOutOfReach) "couldn't be deleted, as the download folder can't be reached right now."
        else "couldn't be deleted and ${if (names.size == 1) "is" else "are"} still in your download folder."
    return if (names.size == 1) "$what $why" else "$what $why $listed"
}

private const val NAMES_LISTED = 3

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.heartbeat

import snd.komelia.offline.local.LocalFolderWatch
import snd.komelia.heartbeat.HeartbeatState
import snd.komelia.offline.server.ServerConnection
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.ui.common.looks.Flowers

/**
 * fork: what the bud's marks say (the user's design, 5 Dec 2026): one mark per server with something going on, in
 * that server's colour; the kind of icon says what it is.
 */
enum class ServerIssue {
    /** A check failed and it is being asked again; nothing is decided yet (the bud breathes). */
    RETRYING,

    /** It answers but turned the sign-in down. */
    SIGN_IN,

    /** Decided: it hasn't answered for a while. */
    UNREACHABLE,

    /** fork (10 Dec): it answers, but slowly (the hourglass): pages and covers take longer. */
    SLOW,

    /** fork (the user, 11 Dec): decided: a folder on the device the app uses can't be found ([ServerMark.folder]). */
    FOLDER_MISSING,
}

/** fork (11 Dec): what a mark about a folder on the device is about, instead of a server. */
typealias FolderKind = LocalFolderWatch.Trouble.Kind

/**
 * One server's mark beside the bud, or one [folder]'s (then [url] is only its key). [shown]: the server the app is
 * showing (its downloads can stand in for it).
 */
data class ServerMark(
    val url: String,
    val name: String,
    val colour: Long,
    val issue: ServerIssue,
    val shown: Boolean = false,
    val folder: FolderKind? = null,
    /** How many, when it is about downloaded books that can't be found. */
    val books: Int = 0,
    /**
     * fork (19 Dec): the folder is there, but the system no longer lets the app read it: "Choose it again" mends it.
     * [folderKey]: where its picker opens; [libraryIds]: the libraries whose books are in it.
     */
    val noLeave: Boolean = false,
    val folderKey: String? = null,
    val libraryIds: Set<String> = emptySet(),
) {
    /** The folder's own id, for a mark about a folder ([url] is "folder:" and it). */
    val folderId: String get() = url.removePrefix(FOLDER_MARK)

    val decided: Boolean get() = issue != ServerIssue.RETRYING

    /** Decided: the server can't be reached, or the folder found. */
    val isOutOfReach: Boolean get() = issue == ServerIssue.UNREACHABLE || issue == ServerIssue.FOLDER_MISSING
}

/**
 * The marks for the server shown ([shownState], from its heartbeat) and the others ([others], from their own
 * connections), named and coloured as saved; none in offline mode (its own bar says so). Sorted by name, so they don't
 * swap places as their states change.
 */
fun serverMarks(
    shownUrl: String,
    shownState: HeartbeatState?,
    others: Map<String, ServerConnection.Trouble>,
    saved: List<OfflineMediaServer>,
    offline: Boolean,
    /** fork (10 Dec): the other servers that answer slowly (see `ServerConnections.slowServers`). */
    slowOthers: Set<String> = emptySet(),
    /** fork (11 Dec): the other servers that missed an answer, not confirmed yet: undecided, like the one shown. */
    unsureOthers: Set<String> = emptySet(),
): List<ServerMark> {
    if (offline) return emptyList()
    fun mark(url: String, issue: ServerIssue, shown: Boolean = false) = serverMark(url, issue, saved, shown)

    val shownIssue = shownState?.let {
        when {
            it.signInNeeded -> ServerIssue.SIGN_IN
            it.serverDown -> ServerIssue.UNREACHABLE
            it.reconnecting -> ServerIssue.RETRYING
            it.slow -> ServerIssue.SLOW
            else -> null
        }
    }
    val shownMark = shownIssue?.takeIf { shownUrl.isNotBlank() }?.let { mark(shownUrl, it, shown = true) }
    val otherMarks = (others - unsureOthers).filterKeys { it != shownUrl }.mapNotNull { (url, trouble) ->
        when (trouble) {
            ServerConnection.Trouble.NOT_ANSWERING -> mark(url, ServerIssue.UNREACHABLE)
            ServerConnection.Trouble.SIGN_IN_AGAIN -> mark(url, ServerIssue.SIGN_IN)
            // fetching its list is ordinary work, not trouble
            ServerConnection.Trouble.GETTING_ITS_LIST -> null
        }
    }
    val unsureMarks = (unsureOthers - shownUrl).map { mark(it, ServerIssue.RETRYING) }
    val troubled = (otherMarks + unsureMarks).map { it.url }.toSet() + shownUrl
    val slowMarks = (slowOthers - troubled).map { mark(it, ServerIssue.SLOW) }
    val all = listOfNotNull(shownMark) + otherMarks + unsureMarks + slowMarks
    return all.sortedWith(compareBy({ it.name.lowercase() }, { it.url }))
}

/**
 * fork (the user, 11 Dec): the marks for folders that can't be found: local libraries', and the downloads'. Offline
 * mode has them too: a folder has nothing to do with the network.
 */
fun folderMarks(troubles: List<LocalFolderWatch.Trouble>): List<ServerMark> = troubles.map { trouble ->
    val folder = trouble.folder
    ServerMark(
        url = FOLDER_MARK + folder.id,
        name = folder.name,
        colour = folder.colour ?: Flowers.fallbackColour(folder.id),
        issue = if (trouble.confirmed) ServerIssue.FOLDER_MISSING else ServerIssue.RETRYING,
        folder = folder.kind,
        books = folder.books,
        noLeave = folder.noLeave,
        folderKey = folder.key,
        libraryIds = folder.libraryIds,
    )
}.sortedWith(compareBy({ it.name.lowercase() }, { it.url }))

private const val FOLDER_MARK = "folder:"

/** The mark for the server at [url], named and coloured as saved in [saved]. */
fun serverMark(url: String, issue: ServerIssue, saved: List<OfflineMediaServer>, shown: Boolean = false): ServerMark {
    val server = saved.firstOrNull { it.url == url }
    val host = url.substringAfter("://").substringBefore("/")
    return ServerMark(
        url = url,
        name = server?.name ?: host,
        colour = server?.colour ?: Flowers.fallbackColour(server?.id?.value ?: host),
        issue = issue,
        shown = shown,
    )
}

/** The servers newly decided unreachable, and folders newly decided missing, since [before]: the message names them. */
fun newlyUnreachable(before: List<ServerMark>, now: List<ServerMark>): List<ServerMark> {
    val known = before.filter { it.isOutOfReach }.map { it.url }.toSet()
    return now.filter { it.isOutOfReach && it.url !in known }
}

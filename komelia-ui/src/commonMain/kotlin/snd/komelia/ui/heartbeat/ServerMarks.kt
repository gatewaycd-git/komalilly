// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.heartbeat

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
}

/** One server's mark beside the bud. [shown]: the server the app is showing (its downloads can stand in for it). */
data class ServerMark(
    val url: String,
    val name: String,
    val colour: Long,
    val issue: ServerIssue,
    val shown: Boolean = false,
) {
    val decided: Boolean get() = issue != ServerIssue.RETRYING

    /**
     * Its part of the bud's ring breathes: still being asked, or slow (the user, 10 Dec: on the button a slow server
     * is just its colour and some breathing, no icon and no ping).
     */
    val breathes: Boolean get() = issue == ServerIssue.RETRYING || issue == ServerIssue.SLOW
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
    val otherMarks = others.filterKeys { it != shownUrl }.mapNotNull { (url, trouble) ->
        when (trouble) {
            ServerConnection.Trouble.NOT_ANSWERING -> mark(url, ServerIssue.UNREACHABLE)
            ServerConnection.Trouble.SIGN_IN_AGAIN -> mark(url, ServerIssue.SIGN_IN)
            // fetching its list is ordinary work, not trouble
            ServerConnection.Trouble.GETTING_ITS_LIST -> null
        }
    }
    val troubled = otherMarks.map { it.url }.toSet() + shownUrl
    val slowMarks = (slowOthers - troubled).map { mark(it, ServerIssue.SLOW) }
    val all = listOfNotNull(shownMark) + otherMarks + slowMarks
    return all.sortedWith(compareBy({ it.name.lowercase() }, { it.url }))
}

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

/** The servers newly decided unreachable since [before]: the ones the message names. */
fun newlyUnreachable(before: List<ServerMark>, now: List<ServerMark>): List<ServerMark> {
    val known = before.filter { it.issue == ServerIssue.UNREACHABLE }.map { it.url }.toSet()
    return now.filter { it.issue == ServerIssue.UNREACHABLE && it.url !in known }
}

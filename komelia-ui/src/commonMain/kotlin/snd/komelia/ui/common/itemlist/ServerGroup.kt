// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.itemlist

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import snd.komelia.ui.common.looks.LookPill
import snd.komelia.ui.common.looks.lookColour
import snd.komelia.ui.library.LocalLibraryKinds

/** Items of one server in a list of every server's; [url] null: no heading (one server only). */
class ServerGroup<T>(val url: String?, val items: List<T>)

/** Collections and read lists by server, in the order they come (several servers, step 7). */
@Composable
fun <T> byServer(items: List<T>, serverOf: (T) -> String?): List<ServerGroup<T>> {
    val kinds = LocalLibraryKinds.current
    if (kinds.servers.size < 2) return listOf(ServerGroup(null, items))
    return items.groupBy { serverOf(it) ?: kinds.serverUrl }.map { (url, group) -> ServerGroup(url, group) }
}

/** A server's pill over its items. */
@Composable
fun ServerGroupHeading(url: String) {
    val server = LocalLibraryKinds.current.servers.firstOrNull { it.url == url }
    val host = url.substringAfter("://").substringBefore("/")
    Row(Modifier.padding(top = 8.dp)) {
        LookPill(
            label = server?.name ?: host,
            colour = lookColour(server?.colour, server?.id?.value ?: host),
            filled = true,
            icon = Icons.Default.Dns,
        )
    }
}

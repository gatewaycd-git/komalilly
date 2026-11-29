// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.server

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.common.looks.LookPill
import snd.komelia.ui.common.looks.lookColour

/** The server the admin pages and dialogs under it are about, by address; null: the one shown. */
val LocalAdminServer = compositionLocalOf<String?> { null }

/** The servers you're an admin on that answer, and the one the admin pages are on (several servers, step 7). */
class ServerAdminState(
    admins: Flow<Set<String>>,
    saved: Flow<List<OfflineMediaServer>>,
    private val shownUrl: () -> String,
) {
    private val choice = MutableStateFlow<String?>(null)

    val servers: Flow<List<OfflineMediaServer>> = combine(admins, saved) { urls, all ->
        all.filter { it.signedIn && it.url in urls }.sortedBy { (it.name ?: it.url).lowercase() }
    }

    /** The one chosen while it can be administered; else the one shown, else the first. */
    val chosen: Flow<String?> = combine(servers, choice) { all, chosen ->
        val urls = all.map { it.url }
        chosen?.takeIf { it in urls } ?: shownUrl().takeIf { it in urls } ?: urls.firstOrNull()
    }

    fun choose(url: String) {
        choice.value = url
    }
}

/**
 * An admin page: with several servers you're an admin on, their pills first; [content] is about the one picked, whose
 * address is its key and [LocalAdminServer].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ServerAdminPage(content: @Composable (serverUrl: String?) -> Unit) {
    val state = LocalViewModelFactory.current.serverAdmin
    val servers = state.servers.collectAsState(emptyList()).value
    val chosen = state.chosen.collectAsState(null).value
    if (servers.size > 1) FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(bottom = 12.dp),
    ) {
        servers.forEach { server ->
            LookPill(
                label = server.name ?: server.url.substringAfter("://"),
                colour = lookColour(server.colour, server.id.value),
                filled = server.url == chosen,
                icon = Icons.Default.Dns,
                modifier = Modifier
                    .semantics { selected = server.url == chosen }
                    .clip(CircleShape)
                    .clickable(role = Role.Tab) { state.choose(server.url) }
                    .heightIn(min = 40.dp),
            )
        }
    }
    CompositionLocalProvider(LocalAdminServer provides chosen) { content(chosen) }
}

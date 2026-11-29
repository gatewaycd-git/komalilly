// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.server

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.common.looks.LookPill
import snd.komelia.ui.common.looks.lookColour

/** The server the admin pages and dialogs under it are about, by address; null: the one shown. */
val LocalAdminServer = compositionLocalOf<String?> { null }

/**
 * An admin page about one server, opened from its card in Accounts & libraries: says which one when there are several,
 * and is its [LocalAdminServer].
 */
@Composable
fun ServerAdminPage(serverUrl: String?, content: @Composable () -> Unit) {
    val factory = LocalViewModelFactory.current
    val signedIn = remember { factory.getSignedInServers() }.collectAsState(emptyList()).value
    val server = signedIn.firstOrNull { it.url == serverUrl }
    if (server != null && signedIn.size > 1) LookPill(
        label = server.name ?: server.url.substringAfter("://"),
        colour = lookColour(server.colour, server.id.value),
        filled = true,
        icon = Icons.Default.Dns,
        modifier = Modifier.padding(bottom = 12.dp),
    )
    CompositionLocalProvider(LocalAdminServer provides serverUrl) { content() }
}

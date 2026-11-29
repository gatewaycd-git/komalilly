// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.error

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import io.ktor.client.plugins.ResponseException
import io.ktor.http.Url
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.ui.LocalViewModelFactory

/** Opens the sign-in form for the server an error came from (null: the one shown); provided by the app's root. */
val LocalSignInAgain = staticCompositionLocalOf<((OfflineMediaServer?) -> Unit)?> { null }

private fun originOf(url: Url) = "${url.protocol.name}://${url.host.lowercase()}:${url.port}"

/** The address of the server that gave this answer, without a path; null for errors that aren't a server's answer. */
fun serverAddressOf(e: Throwable): String? = (e as? ResponseException)?.let { originOf(it.response.call.request.url) }

/** [serverAddressOf]'s server among [servers]. */
fun serverOf(e: Throwable, servers: List<OfflineMediaServer>): OfflineMediaServer? {
    val address = serverAddressOf(e) ?: return null
    return servers.firstOrNull { server -> runCatching { originOf(Url(server.url)) }.getOrNull() == address }
}

@Composable
fun rememberServerOf(e: Throwable): OfflineMediaServer? {
    val factory = LocalViewModelFactory.current
    val servers = remember { factory.getSignedInServers() }.collectAsState(emptyList()).value
    return remember(e, servers) { serverOf(e, servers) }
}

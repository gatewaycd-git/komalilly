// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_plain_http_off
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_server_not_secure
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_server_unreachable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_unexpected_response
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.plugins.ClientRequestException
import org.jetbrains.compose.resources.getString
import snd.komelia.heartbeat.isPlainHttpOnlyServer
import snd.komelia.heartbeat.isServerUnreachable
import snd.komelia.http.CertificateChecks
import snd.komelia.http.PlainHttpNotAllowedException
import snd.komelia.ui.error.certificateWordsText
import snd.komelia.ui.error.plainErrorText

/** Why the server at [address] couldn't be signed in to, in words, at start and from the form alike. */
internal suspend fun serverErrorText(e: Throwable, address: String, certificate: Boolean): String = when {
    e is PlainHttpNotAllowedException -> getString(Res.string.login_plain_http_off)
    e is NoTransformationFoundException -> getString(Res.string.login_unexpected_response, address)
    e is ClientRequestException -> plainErrorText(e)
    // fork (19 Dec, the user): why the secure connection failed ("The server's certificate expired on …"), not
    // "can't reach"
    certificate -> certificateWordsText(CertificateChecks.check(address))
    // fork: the address is https:// but the server only does http://
    isPlainHttpOnlyServer(e) -> getString(Res.string.login_server_not_secure)
    isServerUnreachable(e) -> getString(Res.string.login_server_unreachable, address)
    else -> plainErrorText(e)
}

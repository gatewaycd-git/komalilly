// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_already_added
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_api_key_refused
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_invalid_credentials
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_still_on_device
import io.ktor.http.HttpStatusCode.Companion.NotFound
import io.ktor.http.HttpStatusCode.Companion.Unauthorized
import snd.komelia.offline.server.model.OfflineMediaServer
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

/** The same for a sign-in from the form. [withKey]: with an API key, not a username and password. */
internal suspend fun signInErrorText(
    e: Throwable,
    address: String,
    withKey: Boolean,
    certificate: Boolean,
): String = when {
    e is AlreadyAddedException ->
        getString(Res.string.login_already_added, e.server.name ?: e.server.url, e.server.url)

    e is StillOnDeviceException -> getString(Res.string.login_still_on_device)
    // fork (19 Dec): no username was given: it was the key Komga refused
    e is ClientRequestException && e.response.status == Unauthorized ->
        getString(if (withKey) Res.string.login_api_key_refused else Res.string.login_invalid_credentials)

    // fork (12 Dec): something answers there, but not a Komga: the address is wrong
    e is ClientRequestException && e.response.status == NotFound ->
        getString(Res.string.login_unexpected_response, address)

    else -> serverErrorText(e, address, certificate)
}

/** A server that's signed in to already, reached by another address. */
internal class AlreadyAddedException(val server: OfflineMediaServer) : RuntimeException()

/** The app goes on reading from this device, although it left offline mode: the server can't be asked. */
internal class StillOnDeviceException : IllegalStateException("Still reading from this device")

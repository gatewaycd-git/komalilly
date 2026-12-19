// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.heartbeat

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import snd.komelia.http.CertificateChecks

/**
 * fork (19 Dec): when this check is refused for the certificate of the server at [url], that certificate is read once
 * ([CertificateChecks]), so the bud and pages can say why in a few words; answering again takes it away.
 */
fun ServerHeartbeat.readRefusedCertificates(url: StateFlow<String>, scope: CoroutineScope) {
    url.combine(state) { address, state ->
        val refused = when {
            state.certificateRefused -> true
            state.serverReachable == true -> false
            else -> null
        }
        address to refused
    }
        .distinctUntilChanged()
        .onEach { (address, refused) ->
            when (refused) {
                true -> CertificateChecks.check(address)
                false -> CertificateChecks.clear(address)
                null -> Unit
            }
        }
        .launchIn(scope)
}

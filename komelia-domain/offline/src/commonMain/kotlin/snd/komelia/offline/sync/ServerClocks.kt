// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import io.ktor.http.fromHttpToGmtDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * fork (19 Dec): how far each server's clock is from this device's, learnt from the Date every answer of it carries.
 * Reading progress made offline is stamped with the device's time, and Komga's with the server's: a phone set a few
 * hours ahead used to overwrite progress made later on another device, and one set behind lost what was read offline.
 * Differences under [SMALL] are taken as none: Date is to the second, and the answer took a while to come.
 */
class ServerClocks(
    /** The device's own time; only tests give another one, for a device whose clock is wrong. */
    var deviceNow: () -> Instant = { Clock.System.now() },
) {
    private val offsets = MutableStateFlow<Map<String, Duration>>(emptyMap())

    /** An answer from [url] said its time was [date] (an HTTP date; nothing when there is none or it can't be read). */
    fun heard(url: Url, date: String?) {
        val serverTime = date?.let { runCatching { it.fromHttpToGmtDate().timestamp }.getOrNull() } ?: return
        val offset = Instant.fromEpochMilliseconds(serverTime) - deviceNow()
        offsets.update { it + (originOf(url) to offset) }
    }

    /** The server's time minus the device's, for the server at [serverUrl]; zero when not known or small. */
    fun offset(serverUrl: String): Duration {
        val origin = runCatching { originOf(Url(serverUrl)) }.getOrNull() ?: return Duration.ZERO
        val offset = offsets.value[origin] ?: return Duration.ZERO
        return if (offset.absoluteValue < SMALL) Duration.ZERO else offset
    }

    companion object {
        val SMALL = 2.minutes

        /** The app's one record, filled by [ServerClockWatch] on its HTTP clients. */
        val shared = ServerClocks()

        private fun originOf(url: Url) = "${url.protocol.name}://${url.host}:${url.port}"
    }
}

class ServerClockWatchConfig {
    var clocks: ServerClocks = ServerClocks.shared
}

/** fork (19 Dec): notes each server's time from its answers, for [ServerClocks]. */
val ServerClockWatch = createClientPlugin("ServerClockWatch", ::ServerClockWatchConfig) {
    val clocks = pluginConfig.clocks
    onResponse { response -> clocks.heard(response.call.request.url, response.headers[HttpHeaders.Date]) }
}

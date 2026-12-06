// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komga.client.series.KomgaSeriesId
import kotlin.coroutines.cancellation.CancellationException

private val logger = KotlinLogging.logger("snd.komelia.api.LocalFirstSeriesApi")

/**
 * A series Komga no longer has (its trash emptied) but whose downloaded books are still on this device: its details
 * come from the device's copy, where Komga only says "not found". Without it, reading such a book and the series'
 * own page both stopped at "This isn't on the server any more." Everything else goes to Komga as before.
 */
class LocalFirstSeriesApi(
    private val remote: KomgaSeriesApi,
    private val local: KomgaSeriesApi,
) : KomgaSeriesApi by remote {

    /** Served from the device, the series is marked deleted (Komga's Unavailable): its page then lists downloads. */
    override suspend fun getOneSeries(seriesId: KomgaSeriesId): KomeliaSeries =
        fromDeviceWhenGone(
            seriesId,
            deviceCall = { local.getOneSeries(seriesId).copy(deleted = true) },
            serverCall = { remote.getOneSeries(seriesId) },
        )

    // Komga answers a gone series' cover with nothing rather than "not found": the device's cover then
    override suspend fun getDefaultThumbnail(seriesId: KomgaSeriesId): ByteArray? =
        fromDeviceWhenGone(seriesId, { local.getDefaultThumbnail(seriesId) }, { remote.getDefaultThumbnail(seriesId) })
            ?: deviceOrNull(seriesId) { local.getDefaultThumbnail(seriesId) }

    private suspend fun <T> deviceOrNull(seriesId: KomgaSeriesId, deviceCall: suspend () -> T): T? = try {
        deviceCall()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.debug { "No device copy of series $seriesId (${e.message})" }
        null
    }

    /** Komga's answer; on its "not found", the device's copy, and when the device has none either, Komga's error. */
    private suspend fun <T> fromDeviceWhenGone(
        seriesId: KomgaSeriesId,
        deviceCall: suspend () -> T,
        serverCall: suspend () -> T,
    ): T {
        return try {
            serverCall()
        } catch (gone: ClientRequestException) {
            if (gone.response.status != HttpStatusCode.NotFound) throw gone
            try {
                deviceCall()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.info { "Series $seriesId is gone from the server and not kept on this device (${e.message})" }
                throw gone
            }
        }
    }
}

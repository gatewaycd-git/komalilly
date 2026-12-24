// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.series

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.callContext
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.client.request.get
import io.ktor.http.Headers
import io.ktor.http.HttpProtocolVersion
import io.ktor.http.HttpStatusCode
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.runBlocking
import snd.komelia.api.LocalFirstSeriesApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.ui.fake
import snd.komelia.ui.suspending
import snd.komelia.ui.vm.TestData
import snd.komga.client.series.KomgaSeriesId
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A series Komga no longer has, of which books are still on the device: its page and cover come from the device. */
class SeriesGoneFromKomgaTest {
    private val id = KomgaSeriesId("s")
    private val cover = byteArrayOf(1, 2, 3)
    private val nothingHere: suspend () -> Any? = { throw IllegalStateException("no such series on the device") }

    /** Komga's and the device's answer to every question. */
    private fun api(komga: suspend () -> Any?, device: suspend () -> Any?) =
        LocalFirstSeriesApi(remote = answering(komga), local = answering(device))

    private fun answering(answer: suspend () -> Any?) =
        fake<KomgaSeriesApi> { _, args -> suspending(args) { answer() } }

    private suspend fun refuses(status: HttpStatusCode): Nothing {
        HttpClient(RefusingEngine(status)) { expectSuccess = true }.get("http://komga/")
        error("expected ${status.value}")
    }

    private class RefusingEngine(private val status: HttpStatusCode) : HttpClientEngineBase("refusing") {
        override val config = HttpClientEngineConfig()

        @InternalAPI
        override suspend fun execute(data: HttpRequestData) = HttpResponseData(
            status, GMTDate(), Headers.Empty, HttpProtocolVersion.HTTP_1_1, ByteReadChannel(ByteArray(0)),
            callContext(),
        )
    }

    @Test
    fun `Komga's own answer comes first`() = runBlocking {
        val api = api({ TestData.series("s", title = "Komga's") }, { TestData.series("s", title = "the device's") })
        assertEquals("Komga's", api.getOneSeries(id).metadata.title)
        assertFalse(api.getOneSeries(id).deleted)
    }

    @Test
    fun `gone from Komga it comes from the device, marked as deleted`() = runBlocking {
        val api = api({ refuses(HttpStatusCode.NotFound) }, { TestData.series("s", title = "the device's") })
        val series = api.getOneSeries(id)
        assertEquals("the device's", series.metadata.title)
        assertTrue(series.deleted, "its page lists the downloads then")
    }

    @Test
    fun `gone from both it is Komga's not found, not the device's error`() = runBlocking {
        val api = api({ refuses(HttpStatusCode.NotFound) }, nothingHere)
        val error = assertFailsWith<ClientRequestException> { api.getOneSeries(id) }
        assertEquals(HttpStatusCode.NotFound, error.response.status)
    }

    @Test
    fun `any other refusal or no answer is passed on`() = runBlocking {
        val device: suspend () -> Any? = { TestData.series("s") }
        val refused = assertFailsWith<ClientRequestException> {
            api({ refuses(HttpStatusCode.Forbidden) }, device).getOneSeries(id)
        }
        assertEquals(HttpStatusCode.Forbidden, refused.response.status)
        assertFailsWith<IOException> { api({ throw IOException("no server") }, device).getOneSeries(id) }
        Unit
    }

    @Test
    fun `left while it is looked up, nothing is made of it`() = runBlocking {
        val left: suspend () -> Any? = { throw CancellationException("left") }
        assertFailsWith<CancellationException> { api({ refuses(HttpStatusCode.NotFound) }, left).getOneSeries(id) }
        assertFailsWith<CancellationException> { api({ null }, left).getDefaultThumbnail(id) }
        Unit
    }

    @Test
    fun `its cover is the device's when Komga has none, and otherwise Komga's`() = runBlocking {
        val devices = byteArrayOf(9)
        assertContentEquals(cover, api({ cover }, { devices }).getDefaultThumbnail(id))
        assertContentEquals(devices, api({ null }, { devices }).getDefaultThumbnail(id))
        assertContentEquals(
            devices, api({ refuses(HttpStatusCode.NotFound) }, { devices }).getDefaultThumbnail(id)
        )
        assertNull(api({ null }, nothingHere).getDefaultThumbnail(id))
    }
}

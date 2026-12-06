// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.HttpClient
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val logger = KotlinLogging.logger("snd.komelia.finder.SourceHttp")

/** An answer that came back from the source itself (not a login page), already read as JSON. */
class SourceAnswer(val status: Int, val json: JsonElement)

/**
 * Sends one request to a source the careful way: waits for its turn at the [RequestGate], gives up after [timeout],
 * and turns everything that can go wrong into a [SourceProblem]:
 * - no connection, unknown address, connection dropped: [SourceProblem.Offline]
 * - a Wi-Fi login page (HTML, or anything that isn't JSON): [SourceProblem.Offline], never read as results
 * - "too many requests" (429, or ComicVine's 420): the gate is blocked for as long as the source asks; when that's
 *   a few seconds it waits and tries once more, otherwise [SourceProblem.RateLimited]
 * - 5xx: [SourceProblem.ServerDown]
 * Other statuses (401, 404...) come back as a [SourceAnswer] for the source to interpret.
 * Nothing here logs or reports the request's address: a ComicVine address holds the user's key.
 */
/** The biggest cover taken from a source (theirs are well under 1 MB). */
const val MAX_IMAGE_BYTES = 15 * 1024 * 1024

class SourceHttp(
    private val client: HttpClient,
    private val userAgent: String,
    private val timeout: Duration = 15.seconds,
    private val shortRetryLimit: Duration = 5.seconds,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun send(source: FinderSource, gate: RequestGate, configure: HttpRequestBuilder.() -> Unit): SourceAnswer {
        repeat(2) { attempt ->
            gate.enter()
            val response = exchange(source, configure)
            val status = response.first.status.value
            if (status == 429 || status == 420) {
                val retryAfter = response.first.headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull()
                val wait = retryAfter?.seconds ?: 1.minutes
                gate.blockFor(wait)
                logger.info { "${source.displayName}: too many requests (status $status, retry after $retryAfter s)" }
                if (attempt == 0 && wait <= shortRetryLimit) {
                    delay(wait)
                    return@repeat
                }
                throw SourceProblem.RateLimited(retryAfter)
            }
            if (status >= 500) throw SourceProblem.ServerDown(status)
            return SourceAnswer(status, readJson(source, response.first, response.second))
        }
        throw SourceProblem.RateLimited(null)
    }

    /**
     * A cover image from [url] (the sources' image servers, which have no request limit of their own). Anything that
     * isn't an image (a Wi-Fi login page) is [SourceProblem.Offline]; one over [maxImageBytes] is refused.
     */
    suspend fun image(source: FinderSource, url: String, maxImageBytes: Int = MAX_IMAGE_BYTES): ByteArray {
        try {
            return withTimeout(timeout * 2) {
                val response = client.request(url) {
                    expectSuccess = false
                    header(HttpHeaders.UserAgent, userAgent)
                    header(HttpHeaders.Accept, "image/*")
                }
                checkImageAnswer(source, response, maxImageBytes)
                readImage(response, maxImageBytes)
            }
        } catch (_: TimeoutCancellationException) {
            throw SourceProblem.TimedOut()
        } catch (e: CancellationException) {
            throw e
        } catch (e: SourceProblem) {
            throw e
        } catch (e: Exception) {
            throw transportProblem(source, e)
        }
    }

    private suspend fun readImage(response: HttpResponse, maxImageBytes: Int): ByteArray {
        val bytes = response.bodyAsBytes()
        if (bytes.isEmpty() || bytes.size > maxImageBytes) throw SourceProblem.BadAnswer("cover of ${bytes.size} bytes")
        return bytes
    }

    /** A cover answer that isn't a usable image becomes the matching [SourceProblem]. */
    private fun checkImageAnswer(source: FinderSource, response: HttpResponse, maxImageBytes: Int) {
        val status = response.status.value
        if (status >= 500) throw SourceProblem.ServerDown(status)
        if (status !in 200..299) throw SourceProblem.BadAnswer("cover status $status")
        val type = response.headers[HttpHeaders.ContentType]?.lowercase() ?: ""
        if (!type.startsWith("image/")) {
            logger.info { "${source.displayName}: cover isn't an image ($type), treated as no connection" }
            throw SourceProblem.Offline()
        }
        val length = response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
        if (length != null && length > maxImageBytes) throw SourceProblem.BadAnswer("cover too big")
    }

    private suspend fun exchange(
        source: FinderSource,
        configure: HttpRequestBuilder.() -> Unit,
    ): Pair<HttpResponse, String> {
        try {
            return withTimeout(timeout) {
                val response = client.request {
                    configure(this)
                    expectSuccess = false
                    header(HttpHeaders.UserAgent, userAgent)
                    header(HttpHeaders.Accept, "application/json")
                }
                response to response.bodyAsText()
            }
        } catch (_: TimeoutCancellationException) {
            throw SourceProblem.TimedOut()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw transportProblem(source, e)
        }
    }

    private fun transportProblem(source: FinderSource, e: Exception): SourceProblem {
        val problem = when (e) {
            is HttpRequestTimeoutException, is ConnectTimeoutException, is SocketTimeoutException ->
                SourceProblem.TimedOut()
            else -> SourceProblem.Offline()
        }
        // the exception's own message can contain the address (and so the key): only its kind is logged
        logger.info { "${source.displayName}: ${e::class.simpleName} -> ${problem::class.simpleName}" }
        return problem
    }

    /** A hotel or café Wi-Fi page answers every address with its own HTML, whatever it claims to be. */
    private fun looksLikeLoginPage(contentType: String, text: String): Boolean {
        if (text.startsWith("<")) return true
        val claimsOther = contentType.isNotEmpty() && "json" !in contentType
        return claimsOther && !text.startsWith("{")
    }

    private fun readJson(source: FinderSource, response: HttpResponse, body: String): JsonElement {
        val type = response.headers[HttpHeaders.ContentType]?.lowercase() ?: ""
        val text = body.trimStart()
        if (looksLikeLoginPage(type, text)) {
            logger.info { "${source.displayName}: answer isn't JSON ($type), treated as no connection" }
            throw SourceProblem.Offline()
        }
        return try {
            json.parseToJsonElement(text)
        } catch (e: Exception) {
            throw SourceProblem.BadAnswer("not readable: ${e::class.simpleName}")
        }
    }
}

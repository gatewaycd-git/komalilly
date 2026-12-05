// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.ktor.client.plugins.ServerResponseException
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.statement.HttpResponse
import io.ktor.client.call.HttpClientCall
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.io.IOException

/**
 * Covers come through the HTTP client's disk cache. Komga marks them "check with me before reusing" (max-age=0,
 * must-revalidate), so each cover shown costs a short "has it changed?" request and is reused when it hasn't.
 * When the server doesn't answer, that check fails and the card would stay blank. This plugin then asks the cache
 * alone for the saved copy, however old ("only-if-cached, max-stale"), so cards keep their covers while the server
 * is down. With no saved copy, the original error stands.
 *
 * Only thumbnail requests: everything else (lists, progress) must fail as usual, so the app notices the server is
 * down instead of quietly showing old data. Needs an engine that honours request Cache-Control (OkHttp does) and
 * covers saved without "must-revalidate" (see [savedCoverCacheControl]).
 *
 * fork: for a server not known to answer ([ServerAnswering]) the saved copy is asked first, without waiting for the
 * server.
 */
val SavedCoverFallback = createClientPlugin("SavedCoverFallback") {
    on(Send) { request ->
        if (!isCoverRequest(request)) return@on proceed(request)
        // fork: a server not known to answer: the saved copy at once, the server only for a cover never saved
        if (ServerAnswering.cacheFirst(request.url.buildString())) {
            savedCopy(request)?.let { return@on it }
            request.headers.remove(HttpHeaders.CacheControl)
        }

        val failure: Throwable = try {
            val call = proceed(request)
            val status = call.response.status
            // fork: "not found" is the item itself gone (a downloaded book Komga deleted): its last cover stays
            if (status == HttpStatusCode.NotFound) return@on savedCopy(request) ?: call
            if (status.value < 500) return@on call
            ServerResponseException(call.response, "")
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            e
        } catch (e: ServerResponseException) {
            e
        }

        savedCopy(request) ?: throw failure
    }
}

/** The cover the cache holds for [request], however old; null when it has none (OkHttp answers 504). */
private suspend fun Send.Sender.savedCopy(request: HttpRequestBuilder): HttpClientCall? {
    request.headers.remove(HttpHeaders.CacheControl)
    request.headers.append(HttpHeaders.CacheControl, CACHE_ONLY)
    val saved: HttpResponse? = try {
        proceed(request).response.takeIf { it.status.value in 200..299 }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
    return saved?.call
}

private const val CACHE_ONLY = "only-if-cached, max-stale=2147483647"

/** A cover image: ".../thumbnail" (series, book, collection, read list, page) or ".../thumbnails/<id>". */
internal fun isCoverRequest(request: HttpRequestBuilder): Boolean =
    request.method == HttpMethod.Get && isCoverPath(request.url.encodedPathSegments)

fun isCoverPath(encodedPath: String): Boolean = isCoverPath(encodedPath.split('/'))

private fun isCoverPath(pathSegments: List<String>): Boolean {
    val segments = pathSegments.filter { it.isNotEmpty() }
    return segments.lastOrNull() == "thumbnail" || segments.getOrNull(segments.size - 2) == "thumbnails"
}

/**
 * The Cache-Control a cover answer is saved with, or null to keep the server's. [cacheControl] is all of the answer's
 * Cache-Control headers joined with commas. Komga sends "max-age=0, must-revalidate, private"; "must-revalidate"
 * forbids handing out a saved copy without asking the server, even when the server can't be asked, so
 * [SavedCoverFallback] would find nothing. It is dropped from cover answers only. Collection and read-list covers
 * also come with a second header, "max-age=3600", which kept a changed cover old on screen for an hour, restarts
 * included; so every cover is saved with "max-age=0" alone, and while the server answers each one is checked with it
 * every time (a short "not changed" answer when it hasn't).
 * Error answers for covers are saved with "no-store", so they never replace a saved cover.
 * Used by the HTTP client's network interceptor (Android and desktop).
 */
fun savedCoverCacheControl(encodedPath: String, cacheControl: String?, status: Int = 200): String? {
    if (!isCoverPath(encodedPath)) return null
    // an error answer (a deleted item's "not found") is never saved: it would replace the cover kept from before
    if (status !in 200..399) return "no-store"
    if (cacheControl == null) return null
    val all = cacheControl.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    val kept = all.filterNot {
        it.equals("must-revalidate", true) || it.equals("proxy-revalidate", true) || it.startsWith("max-age", true)
    }.distinctBy { it.lowercase() }
    val saved = (listOf("max-age=0") + kept).joinToString(", ")
    return if (saved == all.joinToString(", ")) null else saved
}

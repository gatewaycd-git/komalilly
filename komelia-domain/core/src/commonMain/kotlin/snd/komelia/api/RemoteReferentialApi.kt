// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import snd.komelia.komga.api.KomgaReferentialApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.Page
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.referential.KomgaReferentialClient
import snd.komga.client.series.KomgaSeriesId

/**
 * The lookups behind filters and edit suggestions (genres, tags, publishers, languages, age ratings, sharing labels,
 * release years, author names and roles).
 *
 * Fork: komga-client (0.11.0, the latest) still calls the /api/v1 lookups, which Komga 2.0 removes. Their /api/v2
 * replacements exist since Komga 1.26.0, so with [useNewLookups] on (the default) this class calls those itself
 * through [ktor], and the client's v1 calls when the setting is off. A server without the ones asked for first (older
 * than 1.26.0; or Komga 2.0 with the setting off, say for another server's sake) answers "not found": the others are
 * then used there for the rest of the session. [onOldServer] hears of a server older than 1.26.0, with its address.
 */
class RemoteReferentialApi(
    private val referentialClient: KomgaReferentialClient,
    private val ktor: HttpClient? = null,
    private val useNewLookups: () -> Boolean = { false },
    private val serverUrl: () -> String = { "" },
    private val onOldServer: (url: String) -> Unit = {},
) : KomgaReferentialApi {
    private enum class Lookups { NEW, OLD }

    /** What servers said they don't have, by address (the server shown changes): not asked again this session. */
    private val lacking = MutableStateFlow<Set<Pair<String, Lookups>>>(emptySet())

    // already on /api/v2 in komga-client
    override suspend fun getAuthors(
        search: String?,
        role: String?,
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?,
        seriesId: KomgaSeriesId?,
        readListId: KomgaReadListId?,
        pageRequest: KomgaPageRequest?
    ) = referentialClient.getAuthors(
        search = search,
        role = role,
        libraryIds = libraryIds,
        collectionId = collectionId,
        seriesId = seriesId,
        readListId = readListId,
        pageRequest = pageRequest
    )

    override suspend fun getAuthorsNames(search: String?) = lookup(
        new = { strings("api/v2/authors/names") { search?.let { parameter("search", it) } } },
        old = { referentialClient.getAuthorsNames(search) },
    )

    override suspend fun getAuthorsRoles() = lookup(
        new = { strings("api/v2/authors/roles") },
        old = { referentialClient.getAuthorsRoles() },
    )

    override suspend fun getGenres(libraryIds: List<KomgaLibraryId>, collectionId: KomgaCollectionId?) = lookup(
        new = { strings("api/v2/genres") { scope(libraryIds, collectionId) } },
        old = { referentialClient.getGenres(libraryIds, collectionId) },
    )

    override suspend fun getSharingLabels(libraryIds: List<KomgaLibraryId>, collectionId: KomgaCollectionId?) = lookup(
        new = { strings("api/v2/sharing-labels") { scope(libraryIds, collectionId) } },
        old = { referentialClient.getSharingLabels(libraryIds, collectionId) },
    )

    // v2 has one tags lookup; "include" picks what v1 had three endpoints for
    override suspend fun getTags(libraryIds: List<KomgaLibraryId>, collectionId: KomgaCollectionId?) = lookup(
        new = { strings("api/v2/tags") { scope(libraryIds, collectionId); parameter("include", "BOTH") } },
        old = { referentialClient.getTags(libraryIds, collectionId) },
    )

    override suspend fun getBookTags(
        seriesId: KomgaSeriesId?,
        readListId: KomgaReadListId?,
        libraryIds: List<KomgaLibraryId>
    ) = lookup(
        new = {
            strings("api/v2/tags") {
                scope(libraryIds, null)
                seriesId?.let { parameter("series_id", it.value) }
                readListId?.let { parameter("readlist_id", it.value) }
                parameter("include", "BOOK")
            }
        },
        old = { referentialClient.getBookTags(seriesId, readListId, libraryIds) },
    )

    override suspend fun getSeriesTags(libraryId: KomgaLibraryId?, collectionId: KomgaCollectionId?) = lookup(
        new = {
            strings("api/v2/tags") {
                scope(listOfNotNull(libraryId), collectionId)
                parameter("include", "SERIES")
            }
        },
        old = { referentialClient.getSeriesTags(libraryId, collectionId) },
    )

    override suspend fun getLanguages(libraryIds: List<KomgaLibraryId>, collectionId: KomgaCollectionId?) = lookup(
        new = { strings("api/v2/languages") { scope(libraryIds, collectionId) } },
        old = { referentialClient.getLanguages(libraryIds, collectionId) },
    )

    override suspend fun getPublishers(libraryIds: List<KomgaLibraryId>, collectionId: KomgaCollectionId?) = lookup(
        new = { strings("api/v2/publishers") { scope(libraryIds, collectionId) } },
        old = { referentialClient.getPublishers(libraryIds, collectionId) },
    )

    // v2 returns numbers where v1 returned text
    override suspend fun getAgeRatings(libraryIds: List<KomgaLibraryId>, collectionId: KomgaCollectionId?) = lookup(
        new = {
            page<Page<Int?>>("api/v2/age-ratings") { scope(libraryIds, collectionId) }
                .content.map { it?.toString() ?: "None" }
        },
        old = { referentialClient.getAgeRatings(libraryIds, collectionId) },
    )

    override suspend fun getSeriesReleaseDates(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?
    ) = lookup(
        new = { strings("api/v2/series/release-years") { scope(libraryIds, collectionId) } },
        old = { referentialClient.getSeriesReleaseDates(libraryIds, collectionId) },
    )

    private suspend fun <T> lookup(new: suspend () -> T, old: suspend () -> T): T {
        if (ktor == null) return old()
        val url = serverUrl()
        val first = if (useNewLookups()) Lookups.NEW else Lookups.OLD
        val second = if (first == Lookups.NEW) Lookups.OLD else Lookups.NEW
        suspend fun ask(lookups: Lookups) = if (lookups == Lookups.NEW) new() else old()

        if (url to first in lacking.value) return ask(second)
        return try {
            ask(first)
        } catch (e: ClientRequestException) {
            if (e.response.status != HttpStatusCode.NotFound) throw e
            val found = ask(second)
            // only once the others did answer: a server with neither, or something that isn't there, says nothing
            lacking.update { it + (url to first) }
            if (first == Lookups.NEW) onOldServer(url)
            found
        }
    }

    private fun HttpRequestBuilder.scope(libraryIds: List<KomgaLibraryId>, collectionId: KomgaCollectionId?) {
        libraryIds.forEach { parameter("library_id", it.value) }
        collectionId?.let { parameter("collection_id", it.value) }
    }

    private suspend fun strings(path: String, block: HttpRequestBuilder.() -> Unit = {}): List<String> =
        page<Page<String>>(path, block).content

    /** One unpaged v2 lookup. A "not found" is raised as [ClientRequestException] whether or not the client does. */
    private suspend inline fun <reified T> page(path: String, block: HttpRequestBuilder.() -> Unit): T {
        val response = ktor!!.get(path) {
            parameter("unpaged", true)
            block()
        }
        if (!response.status.isSuccess()) throw ClientRequestException(response, "")
        return response.body()
    }
}

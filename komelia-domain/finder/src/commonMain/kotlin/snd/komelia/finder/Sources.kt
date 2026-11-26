// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import io.ktor.client.request.parameter
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** One place series details come from. */
interface SeriesSource {
    val source: FinderSource

    /** Series whose name matches [query], best first as the source ranks them. Throws [SourceProblem]. */
    suspend fun search(query: String): List<SourceSeries>

    /** The entry [ref] names (a link), or null when the source has no such entry. Throws [SourceProblem]. */
    suspend fun byRef(ref: SourceRef): SourceSeries?
}

// ---- small helpers for reading answers whose shape may change: anything missing is null, never a crash

internal fun JsonElement?.obj(): JsonObject? = this as? JsonObject
internal fun JsonElement?.arr(): JsonArray? = this as? JsonArray
internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
internal fun JsonElement?.str(): String? =
    (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.trim()?.ifEmpty { null }
internal fun JsonElement?.int(): Int? =
    (this as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.trim()?.toIntOrNull() }

/** The list an answer must contain; when it isn't there the source changed its answers. */
internal fun JsonElement?.requireList(what: String): JsonArray =
    this.arr() ?: throw SourceProblem.BadAnswer("no $what")

/**
 * AniList: one GraphQL request brings back every name, the year, format, volume count, country and the main
 * writers and artists.
 */
class AniListSource(
    private val http: SourceHttp,
    private val gate: RequestGate = RequestGate.aniList(),
    private val endpoint: String = "https://graphql.anilist.co",
) : SeriesSource {
    override val source = FinderSource.ANILIST

    override suspend fun search(query: String): List<SourceSeries> {
        val gql = "query (\$search: String) { Page(perPage: 10) { media(search: \$search, type: MANGA) { $FIELDS } } }"
        val json = graphQl(gql) { put("search", query) }
        return json["data"]["Page"]["media"].requireList("media").mapNotNull { parse(it) }
    }

    override suspend fun byRef(ref: SourceRef): SourceSeries? {
        val id = ref.id.toIntOrNull() ?: return null
        val json = graphQl("query (\$id: Int) { Media(id: \$id, type: MANGA) { $FIELDS } }") { put("id", id) }
        return parse(json["data"]["Media"])
    }

    private suspend fun graphQl(query: String, variables: JsonObjectBuilder.() -> Unit): JsonElement {
        val body = buildJsonObject {
            put("query", query)
            putJsonObject("variables", variables)
        }
        val answer = http.send(source, gate) {
            method = HttpMethod.Post
            url(endpoint)
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        val notFound = answer.status == 404 && answer.json["errors"].arr() != null
        if (notFound) return JsonNull
        if (answer.status !in 200..299 || answer.json["data"] == null) {
            throw SourceProblem.BadAnswer("status ${answer.status}")
        }
        return answer.json
    }

    private fun parse(m: JsonElement?): SourceSeries? {
        if (m !is JsonObject) return null
        val title = m["title"]
        val names = (listOfNotNull(title["english"].str(), title["romaji"].str(), title["native"].str()) +
            (m["synonyms"].arr()?.mapNotNull { it.str() } ?: emptyList())).distinct()
        val main = names.firstOrNull() ?: return null
        return SourceSeries(
            source = source,
            id = m["id"].str() ?: return null,
            title = main,
            alternativeTitles = names.drop(1),
            startYear = m["startDate"]["year"].int(),
            count = m["volumes"].int(),
            format = m["format"].str(),
            coverUrl = m["coverImage"]["large"].str(),
            url = m["siteUrl"].str(),
            people = m["staff"]["edges"].arr()?.mapNotNull { it["node"]["name"]["full"].str() } ?: emptyList(),
        )
    }

    private companion object {
        const val FIELDS = "id siteUrl format volumes countryOfOrigin startDate { year } " +
            "title { english romaji native } synonyms coverImage { large } " +
            "staff(perPage: 4) { edges { role node { name { full } } } }"
    }
}

/** MangaUpdates: its search covers every associated name, so translated titles are found too. */
class MangaUpdatesSource(
    private val http: SourceHttp,
    private val gate: RequestGate = RequestGate.mangaUpdates(),
    private val base: String = "https://api.mangaupdates.com/v1",
) : SeriesSource {
    override val source = FinderSource.MANGAUPDATES

    override suspend fun search(query: String): List<SourceSeries> {
        val body = buildJsonObject {
            put("search", query)
            put("perpage", 10)
        }
        val answer = http.send(source, gate) {
            method = HttpMethod.Post
            url("$base/series/search")
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        if (answer.status !in 200..299) throw SourceProblem.BadAnswer("status ${answer.status}")
        return answer.json["results"].requireList("results").mapNotNull { hit ->
            parse(hit["record"], hit["hit_title"].str()?.let { listOf(it) } ?: emptyList())
        }
    }

    override suspend fun byRef(ref: SourceRef): SourceSeries? {
        val id = ref.id.toLongOrNull() ?: return null
        val answer = http.send(source, gate) {
            method = HttpMethod.Get
            url("$base/series/$id")
        }
        if (answer.status == 404) return null
        if (answer.status !in 200..299) throw SourceProblem.BadAnswer("status ${answer.status}")
        val associated = answer.json["associated"].arr()?.mapNotNull { it["title"].str() } ?: emptyList()
        return parse(answer.json, associated)
    }

    private fun parse(r: JsonElement?, otherNames: List<String>): SourceSeries? {
        val title = r["title"].str() ?: return null
        return SourceSeries(
            source = source,
            id = r["series_id"].str() ?: return null,
            title = title,
            alternativeTitles = otherNames.filter { it != title }.distinct(),
            startYear = r["year"].int(),
            format = r["type"].str(),
            coverUrl = r["image"]["url"]["original"].str(),
            url = r["url"].str(),
        )
    }
}

/**
 * ComicVine: searches "volumes" (its word for a series), asking only for the fields needed. Needs the user's own
 * key ([apiKey]); the key goes to ComicVine only and is never logged or put in an error message.
 */
class ComicVineSource(
    private val http: SourceHttp,
    private val apiKey: suspend () -> String?,
    private val gate: RequestGate = RequestGate.comicVine(),
    private val base: String = "https://comicvine.gamespot.com/api",
) : SeriesSource {
    override val source = FinderSource.COMICVINE

    /**
     * Whether ComicVine accepts [key]: one small request (its list of resource types). Returns normally when it
     * works; throws [SourceProblem.BadKey] when refused, or the problem that stopped the check.
     */
    suspend fun checkKey(key: String) {
        val k = key.trim().ifEmpty { null } ?: throw SourceProblem.BadKey(missing = true)
        get("types/", k, "id")
    }

    override suspend fun search(query: String): List<SourceSeries> {
        val json = get("search/", key(), FIELDS) {
            parameter("resources", "volume")
            parameter("query", query)
            parameter("limit", LIMIT)
        }
        return json["results"].requireList("results").mapNotNull { parse(it) }
    }

    override suspend fun byRef(ref: SourceRef): SourceSeries? {
        val key = key()
        val volumeId = when (ref.kind) {
            SourceRef.Kind.SERIES -> ref.id
            // an issue (ComicTagger's link) leads to its series
            SourceRef.Kind.COMICVINE_ISSUE ->
                get("issue/4000-${ref.id}/", key, "id,volume", notFoundIsNull = true)
                    ?.let { it["results"]["volume"]["id"].str() } ?: return null
        }
        val json = get("volume/4050-$volumeId/", key, FIELDS, notFoundIsNull = true) ?: return null
        return parse(json["results"])
    }

    private suspend fun key(): String = apiKey()?.trim()?.ifEmpty { null } ?: throw SourceProblem.BadKey(missing = true)

    private suspend fun get(
        path: String,
        key: String,
        fields: String,
        notFoundIsNull: Boolean = false,
        extra: io.ktor.client.request.HttpRequestBuilder.() -> Unit = {},
    ): JsonElement? {
        val answer = http.send(source, gate) {
            method = HttpMethod.Get
            url("$base/$path")
            parameter("api_key", key)
            parameter("format", "json")
            parameter("field_list", fields)
            extra()
        }
        val code = answer.json["status_code"].int()
        // 100: "Invalid API Key" (sent with HTTP 401); 101: "Object Not Found"
        if (code == 100 || answer.status == 401) throw SourceProblem.BadKey(missing = false)
        if (code == 101 || answer.status == 404) {
            if (notFoundIsNull) return null
            throw SourceProblem.BadAnswer("not found")
        }
        if (answer.status !in 200..299) throw SourceProblem.BadAnswer("status ${answer.status}")
        if (code != 1) throw SourceProblem.BadAnswer("status code $code")
        return answer.json
    }

    private fun parse(v: JsonElement?): SourceSeries? {
        val name = v["name"].str() ?: return null
        return SourceSeries(
            source = source,
            id = v["id"].str() ?: return null,
            title = name,
            alternativeTitles = v["aliases"].str()?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }
                ?: emptyList(),
            startYear = v["start_year"].int(),
            publisher = v["publisher"]["name"].str(),
            count = v["count_of_issues"].int(),
            format = "Volume",
            coverUrl = v["image"]["medium_url"].str() ?: v["image"]["small_url"].str(),
            url = v["site_detail_url"].str(),
        )
    }

    private companion object {
        const val FIELDS = "id,name,aliases,start_year,publisher,count_of_issues,image,site_detail_url"
        /** Twenty: same-name editions in other languages often come first. */
        const val LIMIT = 20
    }
}

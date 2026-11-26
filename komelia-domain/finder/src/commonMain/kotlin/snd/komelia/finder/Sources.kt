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

/** AniList: one GraphQL request brings back every name, the year, format, volume count and country. */
class AniListSource(
    private val http: SourceHttp,
    private val gate: RequestGate = RequestGate.aniList(),
    private val endpoint: String = "https://graphql.anilist.co",
) : SeriesSource {
    override val source = FinderSource.ANILIST

    override suspend fun search(query: String): List<SourceSeries> {
        val body = buildJsonObject {
            put("query", QUERY)
            putJsonObject("variables") { put("search", query) }
        }
        val answer = http.send(source, gate) {
            method = HttpMethod.Post
            url(endpoint)
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        val errors = answer.json["errors"].arr()
        if (answer.status !in 200..299 || (errors != null && answer.json["data"]["Page"] == null)) {
            throw SourceProblem.BadAnswer("status ${answer.status}")
        }
        return answer.json["data"]["Page"]["media"].requireList("media").mapNotNull { m ->
            val title = m["title"]
            val names = (listOfNotNull(title["english"].str(), title["romaji"].str(), title["native"].str()) +
                (m["synonyms"].arr()?.mapNotNull { it.str() } ?: emptyList())).distinct()
            val main = names.firstOrNull() ?: return@mapNotNull null
            SourceSeries(
                source = source,
                id = m["id"].str() ?: return@mapNotNull null,
                title = main,
                alternativeTitles = names.drop(1),
                startYear = m["startDate"]["year"].int(),
                count = m["volumes"].int(),
                format = m["format"].str(),
                coverUrl = m["coverImage"]["large"].str(),
                url = m["siteUrl"].str(),
            )
        }
    }

    private companion object {
        const val QUERY = "query (\$search: String) { Page(perPage: 10) { media(search: \$search, type: MANGA) { " +
            "id siteUrl format volumes countryOfOrigin startDate { year } " +
            "title { english romaji native } synonyms coverImage { large } } } }"
    }
}

/** MangaUpdates: its search covers every associated name, so translated titles are found too. */
class MangaUpdatesSource(
    private val http: SourceHttp,
    private val gate: RequestGate = RequestGate.mangaUpdates(),
    private val endpoint: String = "https://api.mangaupdates.com/v1/series/search",
) : SeriesSource {
    override val source = FinderSource.MANGAUPDATES

    override suspend fun search(query: String): List<SourceSeries> {
        val body = buildJsonObject {
            put("search", query)
            put("perpage", 10)
        }
        val answer = http.send(source, gate) {
            method = HttpMethod.Post
            url(endpoint)
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        if (answer.status !in 200..299) throw SourceProblem.BadAnswer("status ${answer.status}")
        return answer.json["results"].requireList("results").mapNotNull { hit ->
            val r = hit["record"]
            val title = r["title"].str() ?: return@mapNotNull null
            SourceSeries(
                source = source,
                id = r["series_id"].str() ?: return@mapNotNull null,
                title = title,
                alternativeTitles = listOfNotNull(hit["hit_title"].str()).filter { it != title },
                startYear = r["year"].int(),
                format = r["type"].str(),
                coverUrl = r["image"]["url"]["original"].str(),
                url = r["url"].str(),
            )
        }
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
    private val endpoint: String = "https://comicvine.gamespot.com/api/search/",
    private val keyCheckEndpoint: String = "https://comicvine.gamespot.com/api/types/",
) : SeriesSource {
    override val source = FinderSource.COMICVINE

    /**
     * Whether ComicVine accepts [key]: one small request (its list of resource types). Returns normally when it
     * works; throws [SourceProblem.BadKey] when refused, or the problem that stopped the check.
     */
    suspend fun checkKey(key: String) {
        val k = key.trim().ifEmpty { null } ?: throw SourceProblem.BadKey(missing = true)
        val answer = http.send(source, gate) {
            method = HttpMethod.Get
            url(keyCheckEndpoint)
            parameter("api_key", k)
            parameter("format", "json")
            parameter("field_list", "id")
        }
        if (answer.json["status_code"].int() == 100 || answer.status == 401) throw SourceProblem.BadKey(missing = false)
        val code = answer.json["status_code"].int()
        if (code != 1) throw SourceProblem.BadAnswer("status code $code")
    }

    override suspend fun search(query: String): List<SourceSeries> {
        val key = apiKey()?.trim()?.ifEmpty { null } ?: throw SourceProblem.BadKey(missing = true)
        val answer = http.send(source, gate) {
            method = HttpMethod.Get
            url(endpoint)
            parameter("api_key", key)
            parameter("format", "json")
            parameter("resources", "volume")
            parameter("query", query)
            parameter("limit", 10)
            parameter("field_list", "id,name,aliases,start_year,publisher,count_of_issues,image,site_detail_url")
        }
        // status_code 100: "Invalid API Key" (sent with HTTP 401)
        if (answer.json["status_code"].int() == 100 || answer.status == 401) throw SourceProblem.BadKey(missing = false)
        if (answer.status !in 200..299) throw SourceProblem.BadAnswer("status ${answer.status}")
        val code = answer.json["status_code"].int()
        if (code != 1) throw SourceProblem.BadAnswer("status code $code")
        return answer.json["results"].requireList("results").mapNotNull { v ->
            val name = v["name"].str() ?: return@mapNotNull null
            SourceSeries(
                source = source,
                id = v["id"].str() ?: return@mapNotNull null,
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
    }
}

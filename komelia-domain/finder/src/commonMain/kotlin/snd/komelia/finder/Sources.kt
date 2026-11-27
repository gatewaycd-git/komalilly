// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import io.ktor.client.request.parameter
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlin.time.Duration.Companion.minutes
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

    /** Everything the source says about [series] (one request), for the comparison. Throws [SourceProblem]. */
    suspend fun details(series: SourceSeries): SeriesDetails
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

    override suspend fun details(series: SourceSeries): SeriesDetails {
        val id = series.id.toIntOrNull() ?: throw SourceProblem.BadAnswer("not an AniList id")
        val gql = "query (\$id: Int) { Media(id: \$id, type: MANGA) { $DETAILS } }"
        val m = graphQl(gql) { put("id", id) }["data"]["Media"]
        if (m !is JsonObject) throw SourceProblem.BadAnswer("no such entry")
        val found = parse(m) ?: throw SourceProblem.BadAnswer("no title")
        return SeriesDetails(
            series = found,
            title = found.title,
            alternativeTitles = found.alternativeTitles,
            summary = SummaryText.plain(m["description"].str()),
            status = statusOf(m["status"].str()),
            year = found.startYear,
            totalCount = found.count,
            genres = m["genres"].arr()?.mapNotNull { it.str() } ?: emptyList(),
            tags = tagsOf(m),
            people = creatorsOf(m),
            coverUrl = m["coverImage"]["extraLarge"].str() ?: found.coverUrl,
            readingDirection = when (m["countryOfOrigin"].str()) {
                "JP" -> "RIGHT_TO_LEFT"
                "KR" -> "WEBTOON"
                else -> null
            },
            adult = m["isAdult"].str() == "true",
        )
    }

    private fun statusOf(status: String?) = when (status) {
        "RELEASING", "NOT_YET_RELEASED" -> DetailsStatus.ONGOING
        "FINISHED" -> DetailsStatus.ENDED
        "HIATUS" -> DetailsStatus.HIATUS
        "CANCELLED" -> DetailsStatus.ABANDONED
        else -> null
    }

    /** AniList ranks how well each tag fits: the strongest, without spoilers. */
    private fun tagsOf(m: JsonElement): List<String> = m["tags"].arr().orEmpty()
        .filter { it["isMediaSpoiler"].str() != "true" && (it["rank"].int() ?: 0) >= TAG_RANK }
        .sortedByDescending { it["rank"].int() ?: 0 }.take(MAX_TAGS)
        .mapNotNull { it["name"].str() }

    /** The people who made it (not translators, letterers or editors). */
    private fun creatorsOf(m: JsonElement): List<Person> = m["staff"]["edges"].arr().orEmpty().mapNotNull { e ->
        val role = e["role"].str()
        val name = e["node"]["name"]["full"].str()
        name?.takeIf { role == null || CREATOR.containsMatchIn(role) }?.let { Person(it, role) }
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
            sensitive = m["isAdult"].str() == "true",
        )
    }

    private companion object {
        const val FIELDS = "id siteUrl format volumes countryOfOrigin isAdult startDate { year } " +
            "title { english romaji native } synonyms coverImage { large } " +
            "staff(perPage: 4) { edges { role node { name { full } } } }"
        const val DETAILS = "id siteUrl format status volumes countryOfOrigin isAdult startDate { year } " +
            "title { english romaji native } synonyms description(asHtml: false) genres " +
            "tags { name rank isMediaSpoiler isAdult } coverImage { extraLarge large } " +
            "staff(perPage: 10) { edges { role node { name { full } } } }"
        const val TAG_RANK = 60
        const val MAX_TAGS = 12

        /** Roles that made the series (not translators, letterers or editors). */
        val CREATOR = Regex("(?i)story|art|original|author|illustrat")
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

    override suspend fun details(series: SourceSeries): SeriesDetails {
        val answer = http.send(source, gate) {
            method = HttpMethod.Get
            url("$base/series/${series.id}")
        }
        if (answer.status !in 200..299) throw SourceProblem.BadAnswer("status ${answer.status}")
        val r = answer.json
        val associated = r["associated"].arr()?.mapNotNull { it["title"].str() } ?: emptyList()
        val found = parse(r, associated) ?: throw SourceProblem.BadAnswer("no title")
        val statusText = r["status"].str() ?: ""
        val completed = r["completed"].str() == "true"
        val publishers = r["publishers"].arr().orEmpty()
        val genres = r["genres"].arr()?.mapNotNull { it["genre"].str() } ?: emptyList()
        return SeriesDetails(
            series = found,
            title = found.title,
            alternativeTitles = found.alternativeTitles,
            summary = SummaryText.plain(r["description"].str()),
            status = statusOf(statusText, completed),
            // the English edition's publisher when there is one, else the original's
            publisher = (publishers.firstOrNull { it["type"].str() == "English" } ?: publishers.firstOrNull())
                ?.let { it["publisher_name"].str() },
            year = found.startYear,
            totalCount = if (completed) VOLUMES.find(statusText)?.groupValues?.get(1)?.toIntOrNull() else null,
            genres = genres,
            // MangaUpdates' readers vote on categories; the most agreed ones become tags
            tags = r["categories"].arr()?.sortedByDescending { it["votes"].int() ?: 0 }?.take(MAX_TAGS)
                ?.mapNotNull { it["category"].str() } ?: emptyList(),
            people = r["authors"].arr()?.mapNotNull { a -> a["name"].str()?.let { Person(it, a["type"].str()) } }
                ?: emptyList(),
            coverUrl = found.coverUrl,
            readingDirection = directionOf(found.format),
            adult = genres.any { it.lowercase() in SENSITIVE_GENRES },
        )
    }

    private fun directionOf(format: String?) = when (format) {
        "Manga" -> "RIGHT_TO_LEFT"
        "Manhwa" -> "WEBTOON"
        else -> null
    }

    /** MangaUpdates says it in words ("15 Volumes (Complete)", "On Hiatus") plus a "completed" flag. */
    private fun statusOf(text: String, completed: Boolean) = when {
        completed -> DetailsStatus.ENDED
        HIATUS.containsMatchIn(text) -> DetailsStatus.HIATUS
        DROPPED.containsMatchIn(text) -> DetailsStatus.ABANDONED
        text.isNotBlank() -> DetailsStatus.ONGOING
        else -> null
    }

    private companion object {
        val HIATUS = Regex("(?i)hiatus")
        val DROPPED = Regex("(?i)discontinued|cancell?ed|dropped")
        val VOLUMES = Regex("(?i)(\\d+)\\s+volumes?")
        const val MAX_TAGS = 8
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
            sensitive = r["genres"].arr().orEmpty().any { it["genre"].str()?.lowercase() in SENSITIVE_GENRES },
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
) : SeriesSource, IssueSource {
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

    override suspend fun details(series: SourceSeries): SeriesDetails {
        val json = get("volume/4050-${series.id}/", key(), DETAILS) ?: throw SourceProblem.BadAnswer("no such entry")
        val v = json["results"]
        val found = parse(v) ?: throw SourceProblem.BadAnswer("no name")
        return SeriesDetails(
            series = found,
            title = found.title,
            alternativeTitles = found.alternativeTitles,
            summary = SummaryText.plain(v["description"].str()) ?: SummaryText.plain(v["deck"].str()),
            publisher = found.publisher,
            year = found.startYear,
            totalCount = found.count,
            // the large size (about 1000 px tall), not the original: originals run to several MB, more than
            // Komga takes as an upload
            coverUrl = v["image"]["super_url"].str() ?: v["image"]["original_url"].str() ?: found.coverUrl,
        )
    }

    override suspend fun issues(seriesId: String): List<SourceIssue> {
        val key = key()
        val found = mutableListOf<SourceIssue>()
        // a hundred an answer; a long run (a thousand issues) is ten requests, and no more are made
        for (page in 0 until MAX_ISSUE_PAGES) {
            val json = get("issues/", key, ISSUE_FIELDS) {
                parameter("filter", "volume:$seriesId")
                parameter("sort", "cover_date:asc")
                parameter("limit", ISSUES_PER_PAGE)
                parameter("offset", page * ISSUES_PER_PAGE)
            } ?: break
            val results = json["results"].requireList("results")
            results.mapNotNullTo(found) { parseIssue(it, seriesId) }
            val total = json["number_of_total_results"].int() ?: 0
            if (results.size < ISSUES_PER_PAGE || (page + 1) * ISSUES_PER_PAGE >= total) break
        }
        return found
    }

    override suspend fun issueDetails(issue: SourceIssue): IssueDetails {
        val json = get("issue/4000-${issue.id}/", key(), ISSUE_DETAILS)
            ?: throw SourceProblem.BadAnswer("no such entry")
        val v = json["results"]
        val found = parseIssue(v, issue.seriesId) ?: throw SourceProblem.BadAnswer("no issue")
        val variants = v["associated_images"].arr().orEmpty().mapNotNull { largeSize(it["original_url"].str()) }
        val main = v["image"]["super_url"].str() ?: largeSize(v["image"]["original_url"].str())
        return IssueDetails(
            issue = found,
            title = found.title,
            summary = SummaryText.plain(v["description"].str()) ?: SummaryText.plain(v["deck"].str()),
            releaseDate = found.storeDate ?: found.coverDate,
            people = v["person_credits"].arr().orEmpty().mapNotNull { p ->
                p["name"].str()?.let { Person(it, p["role"].str()) }
            },
            covers = (listOfNotNull(main) + variants).distinct(),
        )
    }

    private fun parseIssue(v: JsonElement?, seriesId: String): SourceIssue? = SourceIssue(
        source = source,
        id = v["id"].str() ?: return null,
        seriesId = v["volume"]["id"].str() ?: seriesId,
        number = v["issue_number"].str()?.trim()?.ifEmpty { null },
        title = v["name"].str()?.trim()?.ifEmpty { null },
        coverDate = v["cover_date"].str(),
        storeDate = v["store_date"].str(),
        coverUrl = v["image"]["medium_url"].str() ?: v["image"]["small_url"].str(),
        url = v["site_detail_url"].str(),
    )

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
        // 107: "Rate limit exceeded", whatever the HTTP status says (it comes with 420, handled before this; with an
        // ordinary OK it would otherwise be an unexpected answer). ComicVine doesn't say for how long: a minute, then
        // the gate's own count of the hour
        if (code == RATE_LIMITED) {
            gate.blockFor(1.minutes)
            throw SourceProblem.RateLimited(null)
        }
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
        /** ComicVine's own code for "Rate limit exceeded". */
        const val RATE_LIMITED = 107
        const val FIELDS = "id,name,aliases,start_year,publisher,count_of_issues,image,site_detail_url"
        const val DETAILS = "$FIELDS,deck,description"
        const val ISSUE_FIELDS = "id,issue_number,name,cover_date,store_date,image,site_detail_url,volume"
        const val ISSUE_DETAILS = "$ISSUE_FIELDS,deck,description,person_credits,associated_images"
        const val ISSUES_PER_PAGE = 100
        const val MAX_ISSUE_PAGES = 10

        /**
         * ComicVine's large size of an image it only gives as the original (the variant covers): the same address
         * with "scale_large" for "original". Originals can be several MB, more than Komga takes as an upload.
         */
        internal fun largeSize(original: String?): String? =
            original?.replace("/uploads/original/", "/uploads/scale_large/")

        /** Twenty: same-name editions in other languages often come first. */
        const val LIMIT = 20
    }
}

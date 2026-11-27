// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

/**
 * Where "Find details" looks. The names are shown in the app with a link back to each site (their terms ask for it).
 */
enum class FinderSource(val displayName: String, val homepage: String, val needsKey: Boolean) {
    ANILIST("AniList", "https://anilist.co", needsKey = false),
    MANGAUPDATES("MangaUpdates", "https://www.mangaupdates.com", needsKey = false),
    COMICVINE("ComicVine", "https://comicvine.gamespot.com", needsKey = true),
}

/** One series as a source describes it: what the results list and the comparison need. */
data class SourceSeries(
    val source: FinderSource,
    /** The source's own id (AniList and ComicVine: a number; MangaUpdates: its series id). */
    val id: String,
    val title: String,
    /** Every other name the source knows (English, romaji, native, synonyms, aliases). */
    val alternativeTitles: List<String> = emptyList(),
    val startYear: Int? = null,
    val publisher: String? = null,
    /** Issues (ComicVine) or volumes (AniList); null when the source doesn't say. */
    val count: Int? = null,
    /** The source's own word: "MANGA", "NOVEL", "ONE_SHOT", "Manhwa", "Volume"... */
    val format: String? = null,
    val coverUrl: String? = null,
    /** The series' page on the source's site (shown as the link back). */
    val url: String? = null,
    /** Main writers and artists, when the source lists them with its search results (AniList). */
    val people: List<String> = emptyList(),
    /** The source marks it as adult (sexual content): hidden unless "Show sensitive results" is on. */
    val sensitive: Boolean = false,
)

/** MangaUpdates' genres that mark a series as adult ("Mature" alone doesn't: it's on many ordinary seinen). */
internal val SENSITIVE_GENRES = setOf("adult", "hentai", "smut")

/**
 * Why a source gave no results. Messages are written for people and never contain the request's address
 * (a ComicVine address holds the user's key).
 */
sealed class SourceProblem(message: String) : Exception(message) {
    /** No connection, the address can't be found, or a Wi-Fi login page answered instead of the source. */
    class Offline : SourceProblem("No internet connection")

    class TimedOut : SourceProblem("The source didn't answer in time")

    /** The source said "too many requests"; [retryAfterSeconds] when it said how long to wait. */
    class RateLimited(val retryAfterSeconds: Long?) : SourceProblem("Too many requests; try again in a moment")

    /** The key was refused (ComicVine), or no key is set. */
    class BadKey(val missing: Boolean) : SourceProblem(if (missing) "No key set" else "The key was refused")

    class ServerDown(val status: Int) : SourceProblem("The source is having trouble (error $status)")

    /** The answer wasn't what this app understands: the source probably changed something. */
    class BadAnswer(detail: String) : SourceProblem("Unexpected answer from the source ($detail)")
}

/** What one source returned for a search: its series, or why there are none. */
sealed interface SourceResult {
    val source: FinderSource

    data class Found(override val source: FinderSource, val series: List<SourceSeries>) : SourceResult
    data class Failed(override val source: FinderSource, val problem: SourceProblem) : SourceResult
}

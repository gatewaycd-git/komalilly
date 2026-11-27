// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

/**
 * One book as a source lists it: a single issue, or a collected edition (ComicVine keeps each trade paperback as a
 * series of its own with one issue). Enough to match it to a book; [IssueDetails] has the rest.
 */
data class SourceIssue(
    val source: FinderSource,
    /** The source's own id for the issue. */
    val id: String,
    /** The source's id for the series it belongs to. */
    val seriesId: String,
    /** As the source writes it: "1", "1.5", "0", "Annual 1"; null when it has none. */
    val number: String? = null,
    /** Single issues often have none; collected editions do ("Los Angeles"). */
    val title: String? = null,
    /** "2019-08-01": the month on the cover (ComicVine puts the 1st). */
    val coverDate: String? = null,
    /** "2019-07-17": the day it went on sale, when known. */
    val storeDate: String? = null,
    /** A small cover for the list. */
    val coverUrl: String? = null,
    /** The issue's page on the source's site (the link back). */
    val url: String? = null,
)

/** Everything a source says about one book, for the comparison. */
data class IssueDetails(
    val issue: SourceIssue,
    val title: String? = null,
    val summary: String? = null,
    /** "2019-07-17": the sale date when known, else the cover date. */
    val releaseDate: String? = null,
    val people: List<Person> = emptyList(),
    /** The main cover first, then the variants; every one in the large size (never the multi-MB original). */
    val covers: List<String> = emptyList(),
)

/** A source that knows books one by one. Only ComicVine does: AniList and MangaUpdates stop at the series. */
interface IssueSource {
    val source: FinderSource

    /** Every book of the series [seriesId], in order. Throws [SourceProblem]. */
    suspend fun issues(seriesId: String): List<SourceIssue>

    /** Everything the source says about [issue] (one request). Throws [SourceProblem]. */
    suspend fun issueDetails(issue: SourceIssue): IssueDetails
}

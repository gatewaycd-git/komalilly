// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

/** Whether a series is still coming out, as the sources say it. */
enum class DetailsStatus { ONGOING, ENDED, HIATUS, ABANDONED }

/** A writer or artist and what they did ("Story & Art", "Author", "Artist"). */
data class Person(val name: String, val role: String?)

/**
 * Everything a source says about one series, for the comparison: what the series has now beside what was found,
 * field by field. [series] is the result it came from (its link back).
 */
data class SeriesDetails(
    val series: SourceSeries,
    val title: String,
    val alternativeTitles: List<String> = emptyList(),
    val summary: String? = null,
    val status: DetailsStatus? = null,
    val publisher: String? = null,
    val year: Int? = null,
    /** Issues (ComicVine) or volumes when the source knows the total. */
    val totalCount: Int? = null,
    val genres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val people: List<Person> = emptyList(),
    val coverUrl: String? = null,
    /** Manga and manhwa read right to left or as a webtoon; null when the source doesn't say. */
    val readingDirection: String? = null,
    /** The source marks it for adults. */
    val adult: Boolean = false,
)

/**
 * Turns the sources' summaries into plain text: HTML from ComicVine and AniList, BBCode-ish marks from MangaUpdates.
 */
object SummaryText {
    private val breaks = Regex("""(?i)<br\s*/?>|</p>|</h\d>|</li>|</div>""")
    private val tags = Regex("""<[^>]+>""")
    private val bbCode = Regex("""(?i)\[/?(?:b|i|u|url[^\]]*|spoiler|quote)\]""")
    private val entities = mapOf(
        "&amp;" to "&", "&quot;" to "\"", "&#39;" to "'", "&apos;" to "'", "&lt;" to "<", "&gt;" to ">",
        "&nbsp;" to " ", "&rsquo;" to "’", "&lsquo;" to "‘", "&ldquo;" to "“", "&rdquo;" to "”", "&hellip;" to "…",
        "&mdash;" to "—", "&ndash;" to "–",
    )
    private val numeric = Regex("""&#(x?)([0-9a-fA-F]+);""")

    // "[Official English Translation](https://...)" in MangaUpdates' summaries: the words stay, the address goes
    private val markdownLink = Regex("""\[([^\]]+)\]\(https?://[^)\s]+\)""")

    fun plain(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var t = breaks.replace(raw, "\n")
        t = markdownLink.replace(t) { it.groupValues[1] }
        t = tags.replace(t, "")
        t = bbCode.replace(t, "")
        entities.forEach { (k, v) -> t = t.replace(k, v) }
        t = numeric.replace(t) { m ->
            val code = m.groupValues[2].toIntOrNull(if (m.groupValues[1].isNotEmpty()) 16 else 10)
            code?.let { c -> if (c in 1..0xFFFF) c.toChar().toString() else "" } ?: ""
        }
        val lines = t.lines().map { it.trim() }
        // no more than one empty line in a row
        val kept = lines.filterIndexed { i, line -> line.isNotEmpty() || (i > 0 && lines[i - 1].isNotEmpty()) }
        return kept.joinToString("\n").trim().ifEmpty { null }
    }
}

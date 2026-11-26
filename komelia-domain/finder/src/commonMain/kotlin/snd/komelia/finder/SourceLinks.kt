// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

/** A source's own entry, named by a link or an id. */
data class SourceRef(val source: FinderSource, val id: String, val kind: Kind = Kind.SERIES) {
    /** A ComicVine issue (as ComicTagger writes into ComicInfo's Web field) leads to its series. */
    enum class Kind { SERIES, COMICVINE_ISSUE }
}

/**
 * Reads links to the sources: on a series (Komga's links, or ones Find details saved), in a book's ComicInfo, or
 * pasted into the search box. Anything else is ignored.
 * - AniList: `anilist.co/manga/30002/...`
 * - MangaUpdates: `mangaupdates.com/series/njeqwry/berserk` (the short id is the API id in base 36)
 * - ComicVine: `.../4050-46568/` (a series, "volume") or `.../4000-338695/` (an issue); also a bare `4050-46568`
 */
object SourceLinks {
    private val aniList = Regex("""(?i)anilist\.co/manga/(\d+)""")
    private val mangaUpdates = Regex("""(?i)mangaupdates\.com/series/([0-9a-z]{4,12})(?:[/?#]|$)""")
    private val comicVine = Regex("""(?i)(?:comicvine\.gamespot\.com/.*?/|^\s*)(4050|4000)-(\d+)""")

    fun parse(text: String): SourceRef? {
        val t = text.trim()
        return aniListRef(t) ?: mangaUpdatesRef(t) ?: comicVineRef(t)
    }

    private fun aniListRef(t: String) = aniList.find(t)?.let { SourceRef(FinderSource.ANILIST, it.groupValues[1]) }

    private fun mangaUpdatesRef(t: String): SourceRef? {
        val shortId = mangaUpdates.find(t)?.groupValues?.get(1) ?: return null
        val id = shortId.lowercase().toLongOrNull(36) ?: return null
        return SourceRef(FinderSource.MANGAUPDATES, id.toString())
    }

    private fun comicVineRef(t: String): SourceRef? = comicVine.find(t)?.let { m ->
        val kind = if (m.groupValues[1] == "4000") SourceRef.Kind.COMICVINE_ISSUE else SourceRef.Kind.SERIES
        SourceRef(FinderSource.COMICVINE, m.groupValues[2], kind)
    }

    /** Every source entry named in [links], each once, series before issues. */
    fun parseAll(links: List<String>): List<SourceRef> =
        links.mapNotNull { parse(it) }.distinct().sortedBy { it.kind.ordinal }
}

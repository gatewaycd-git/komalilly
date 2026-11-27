// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

/** What the app knows about one of the series' books before matching it. */
data class BookClues(
    /** The app's id for the book (handed back unchanged). */
    val id: String,
    /** Its number as the library has it ("1", "001", "1.5"); null when it has none. */
    val number: String? = null,
    /** Its title ("Blade Runner 2019: Volume 1: Los Angeles"), or the file name when it has no title. */
    val title: String? = null,
    val year: Int? = null,
    val pages: Int? = null,
)

/** What a book can be matched to. */
sealed interface BookCandidate {
    val number: String?
    val title: String?
    val year: Int?
    val coverUrl: String?
    val url: String?

    /** One issue of the series. */
    data class Issue(val issue: SourceIssue) : BookCandidate {
        override val number get() = issue.number
        override val title get() = issue.title
        override val year get() = issue.coverDate?.take(4)?.toIntOrNull()
        override val coverUrl get() = issue.coverUrl
        override val url get() = issue.url
    }

    /**
     * A collected edition: ComicVine keeps each trade paperback as a series of its own with one issue
     * ("Blade Runner 2019: Los Angeles"). [number] is its place among the series' collected editions by year.
     */
    data class Collected(val edition: SourceSeries, override val number: String?) : BookCandidate {
        override val title get() = edition.title
        override val year get() = edition.startYear
        override val coverUrl get() = edition.coverUrl
        override val url get() = edition.url
    }
}

/** Why a book was matched to a candidate, shown beside it. */
enum class BookReason { SAME_NUMBER, SAME_TITLE, SIMILAR_TITLE, SAME_YEAR }

data class BookMatch(
    val book: BookClues,
    /** Null: nothing fits; the book is left as it is unless one is picked by hand. */
    val candidate: BookCandidate?,
    val quality: Confidence?,
    val reasons: List<BookReason> = emptyList(),
)

data class BookMatches(
    /** The books were matched to collected editions rather than single issues. */
    val collected: Boolean,
    val matches: List<BookMatch>,
    /** Everything a book could be matched to by hand ("Pick another"), in order. */
    val candidates: List<BookCandidate>,
)

/**
 * Matches a series' books to what a source lists: by number first, then title words, then year. A "good" match
 * needs the number and one more thing to agree; the number or the title alone is a "maybe". No candidate is given
 * to two books.
 */
object BookMatching {
    private val volumeWord = Regex("""(?i)\b(?:volume|vol\.?|tpb|book|tome|band)\s*#?\s*(\d+(?:\.\d+)?)""")
    private val ignoredWords = setOf("volume", "vol", "tpb", "issue", "book", "the", "a", "an", "of", "and")

    /** "001" → "1", "#1" → "1", "1.0" → "1", "1.50" → "1.5"; text that isn't a number is kept, lower case. */
    fun normalNumber(raw: String?): String? {
        val t = raw?.trim()?.removePrefix("#")?.trim()?.ifEmpty { null } ?: return null
        val n = t.toDoubleOrNull() ?: return t.lowercase()
        return if (n == kotlin.math.floor(n)) n.toLong().toString() else n.toString().trimEnd('0')
    }

    /** The books look like collected editions: named "Volume 2", "TPB 3"..., or long (80 pages and more). */
    fun looksCollected(books: List<BookClues>): Boolean {
        if (books.isEmpty()) return false
        val named = books.count { b -> b.title?.let { volumeWord.containsMatchIn(it) } == true }
        val long = books.mapNotNull { it.pages }.let { p -> p.isNotEmpty() && p.average() >= COLLECTED_PAGES }
        return named * 2 >= books.size || long
    }

    /**
     * The collected editions of [series] among [searchResults] (the same search that found the series): the
     * series' name followed by a subtitle, from the same publisher, with one or two issues. Numbered by year.
     */
    fun collectedEditions(series: SourceSeries, searchResults: List<SourceSeries>): List<BookCandidate.Collected> {
        val prefix = series.title.trim().lowercase()
        return searchResults
            .filter { it.source == series.source && it.id != series.id }
            .filter { it.title.trim().lowercase().startsWith("$prefix:") }
            .filter { series.publisher == null || it.publisher == null || it.publisher.equals(series.publisher, true) }
            .filter { (it.count ?: 1) in 1..2 }
            .sortedWith(compareBy({ it.startYear ?: Int.MAX_VALUE }, { it.id.toLongOrNull() ?: Long.MAX_VALUE }))
            .mapIndexed { i, edition -> BookCandidate.Collected(edition, (i + 1).toString()) }
    }

    fun match(seriesTitle: String, books: List<BookClues>, candidates: List<BookCandidate>): List<BookMatch> {
        val nameWords = words(seriesTitle)
        // every pairing that fits at all, best first; each book and each candidate used once
        val pairs = books.flatMap { book ->
            candidates.mapNotNull { c -> score(book, c, nameWords)?.let { Triple(book, c, it) } }
        }.sortedByDescending { it.third.points }
        val taken = mutableSetOf<BookCandidate>()
        val chosen = mutableMapOf<String, Pair<BookCandidate, Score>>()
        for ((book, c, s) in pairs) {
            if (book.id in chosen || c in taken) continue
            chosen[book.id] = c to s
            taken += c
        }
        return books.map { book ->
            val (c, s) = chosen[book.id] ?: return@map BookMatch(book, null, null)
            BookMatch(book, c, s.quality, s.reasons)
        }
    }

    private class Score(val points: Int, val quality: Confidence, val reasons: List<BookReason>)

    /** What agrees between a book and a candidate. */
    private class Agreement(
        val sameNumber: Boolean,
        val title: BookReason?,
        val sameYear: Boolean,
        val noTitles: Boolean,
    ) {
        val reasons = listOfNotNull(
            BookReason.SAME_NUMBER.takeIf { sameNumber },
            title,
            BookReason.SAME_YEAR.takeIf { sameYear },
        )
    }

    private fun score(book: BookClues, c: BookCandidate, nameWords: Set<String>): Score? {
        val bookWords = book.title?.let { words(it) - nameWords }.orEmpty()
        val candidateWords = c.title?.let { words(it) - nameWords }.orEmpty()
        val a = Agreement(
            sameNumber = bookNumber(book).let { it != null && it == normalNumber(c.number) },
            title = titleAgreement(bookWords, candidateWords),
            sameYear = book.year != null && book.year == c.year,
            noTitles = bookWords.isEmpty() && candidateWords.isEmpty(),
        )
        if (!a.sameNumber && a.title == null) return null
        return if (c is BookCandidate.Collected) editionScore(a) else issueScore(a)
    }

    /** A single issue: the number first; a title or the year agreeing too makes it good. */
    private fun issueScore(a: Agreement): Score {
        val good = a.sameNumber && (a.title != null || a.sameYear || a.noTitles)
        var points = if (a.sameNumber) 4 else 0
        points += when (a.title) {
            BookReason.SAME_TITLE -> 3
            null -> 0
            else -> 2
        }
        if (a.sameYear) points += 1
        return Score(points, if (good) Confidence.GOOD else Confidence.MAYBE, a.reasons)
    }

    /**
     * A collected edition: the subtitle decides; its place by year is only a hint (one-shots such as a Free Comic
     * Book Day issue are editions of their own too).
     */
    private fun editionScore(a: Agreement): Score {
        val good = a.title == BookReason.SAME_TITLE || (a.title != null && a.sameNumber)
        var points = when (a.title) {
            BookReason.SAME_TITLE -> 6
            null -> 0
            else -> 4
        }
        if (a.sameNumber) points += 2
        if (a.sameYear) points += 1
        return Score(points, if (good) Confidence.GOOD else Confidence.MAYBE, a.reasons)
    }

    /** The book's number, or the one in its title ("Volume 2") when it has none. */
    private fun bookNumber(book: BookClues): String? =
        normalNumber(book.number)
            ?: book.title?.let { volumeWord.find(it) }?.groupValues?.get(1)?.let { normalNumber(it) }

    private fun titleAgreement(bookWords: Set<String>, candidateWords: Set<String>): BookReason? {
        val common = bookWords intersect candidateWords
        val shorter = minOf(bookWords.size, candidateWords.size)
        return when {
            shorter == 0 -> null
            common.size == shorter && bookWords.size == candidateWords.size -> BookReason.SAME_TITLE
            common.size * 2 >= shorter && common.isNotEmpty() -> BookReason.SIMILAR_TITLE
            else -> null
        }
    }

    private fun words(text: String): Set<String> =
        text.lowercase().split(Regex("""[^\p{L}\p{N}]+"""))
            .filter { it.isNotEmpty() && it !in ignoredWords && it.toDoubleOrNull() == null }
            .toSet()

    private const val COLLECTED_PAGES = 80
}

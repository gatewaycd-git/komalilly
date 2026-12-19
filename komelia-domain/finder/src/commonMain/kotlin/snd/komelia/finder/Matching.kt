// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import kotlin.math.abs
import kotlin.math.roundToInt

/** What the app knows about a series before searching: the strongest clues first. */
data class SeriesClues(
    /** Its names: title first, then the folder name, alternative titles, ComicInfo's series name. */
    val names: List<String>,
    /** Links on the series and in its books (AniList, MangaUpdates or ComicVine ones are used). */
    val links: List<String> = emptyList(),
    val year: Int? = null,
    /** How many books the series has here. */
    val bookCount: Int? = null,
    val publisher: String? = null,
    val writers: List<String> = emptyList(),
    val kind: Kind = Kind.UNKNOWN,
    /** Its books are EPUBs: probably light novels. */
    val novels: Boolean = false,
    /**
     * Its books look like collected editions (named "Volume 2", "TPB 3"..., or long): a source's count of single
     * issues is then no count of these books, so it isn't offered as the series' total.
     */
    val collectedBooks: Boolean = false,
) {
    /** A hint, never a filter: every source switched on is still asked. */
    enum class Kind { UNKNOWN, MANGA, WESTERN }
}

/** Why a result is ranked where it is; shown under it in small text. */
sealed interface MatchReason {
    data object Linked : MatchReason
    data object SameTitle : MatchReason
    data object SimilarTitle : MatchReason
    data class SameYear(val year: Int) : MatchReason
    data class CloseYear(val year: Int) : MatchReason
    data class OtherYear(val year: Int) : MatchReason
    data class Count(val have: Int, val total: Int) : MatchReason
    data class TooFew(val have: Int, val total: Int) : MatchReason
    data object SamePublisher : MatchReason
    data object SameWriter : MatchReason
    data object LikelyTranslation : MatchReason
    data class Format(val format: String, val fits: Boolean) : MatchReason
    /** fork (19 Dec): the name says it's a collected edition ("… - The Collected Edition", "Omnibus"), so does this. */
    data object CollectedEdition : MatchReason
}

enum class Confidence { LINKED, GOOD, MAYBE }

/** One result as the sheet shows it. */
data class Match(
    val series: SourceSeries,
    val score: Int,
    val confidence: Confidence,
    val reasons: List<MatchReason>,
)

/**
 * Scores results against the clues. Points, not magic: the title counts most, then the year and the count, then
 * publisher, writer and format; editions in other languages and fan works lose points. "Good match" only when the
 * title is the same after clean-up, nothing contradicts it, and it's clearly ahead of the next result.
 */
object MatchScorer {
    private const val GOOD_MARGIN = 12
    private const val EXACT_COUNT_POINTS = 10
    private const val MAIN_TITLE_SHARE = 0.8
    private const val COLLECTED_POINTS = 10

    fun rank(clues: SeriesClues, found: List<SourceSeries>): List<Match> {
        val cleaned = clues.names.map { SeriesNames.clean(it) }
        val names = cleaned.flatMap { listOfNotNull(it.text, it.withoutYear) }
            .map { SeriesNames.normalize(it) }.filter { it.isNotEmpty() }.distinct()
        // fork (19 Dec): the names without their subtitle only come close, never the same title: "Batman" isn't
        // "Batman - The Long Halloween" (a "Good match" to another Batman was seen)
        val mains = cleaned.mapNotNull { SeriesNames.mainTitle(it.text) }
            .map { SeriesNames.normalize(it) }.filter { it.isNotEmpty() && it !in names }.distinct()
        val year = clues.year ?: clues.names.firstNotNullOfOrNull { SeriesNames.clean(it).year }
        val collected = cleaned.any { it.collected }
        val manga = mangaConsensus(names, found)
        // fork (19 Dec): each result's place among its OWN source's answers: counted in the list of all sources,
        // ComicVine's first answer (after AniList's and MangaUpdates') lost its tie-break points and with them a
        // clear "Good match" that ComicVine alone gave
        val placeInSource = mutableMapOf<FinderSource, Int>()
        val scored = found.map { s ->
            val place = placeInSource[s.source] ?: 0
            placeInSource[s.source] = place + 1
            score(s, place, Wanted(names, mains, year, collected), clues, manga)
        }.sortedByDescending { it.score }
        return scored.mapIndexed { i, m ->
            // the same series on another source (same name and year) isn't a rival
            val next = scored.drop(i + 1).firstOrNull { !sameSeries(it.series, m.series) }?.score ?: Int.MIN_VALUE
            val clear = i == 0 && m.score - next >= GOOD_MARGIN
            val contradicted = m.reasons.any { it is MatchReason.OtherYear || it is MatchReason.TooFew } ||
                m.reasons.any { it is MatchReason.Format && !it.fits }
            val good = clear && MatchReason.SameTitle in m.reasons && !contradicted
            m.copy(confidence = if (good) Confidence.GOOD else Confidence.MAYBE)
        }
    }

    /**
     * AniList and MangaUpdates both list a series with one of these names and the same year: it's manga, and
     * ComicVine's entries of that name are other editions (the Japanese original, translations).
     */
    private fun mangaConsensus(names: List<String>, found: List<SourceSeries>): Boolean {
        fun named(s: SourceSeries) = (listOf(s.title) + s.alternativeTitles).any { SeriesNames.normalize(it) in names }
        val aniList = found.filter { it.source == FinderSource.ANILIST && named(it) }
        val mangaUpdates = found.filter { it.source == FinderSource.MANGAUPDATES && named(it) }
        return aniList.any { a -> mangaUpdates.any { m -> a.startYear != null && a.startYear == m.startYear } }
    }

    private fun sameSeries(a: SourceSeries, b: SourceSeries): Boolean =
        a.source != b.source && a.startYear == b.startYear &&
            (listOf(a.title) + a.alternativeTitles).map { SeriesNames.normalize(it) }
                .intersect((listOf(b.title) + b.alternativeTitles).map { SeriesNames.normalize(it) }.toSet())
                .isNotEmpty()

    /** An entry named by a link: no guessing, shown first. */
    fun linked(series: SourceSeries) = Match(series, Int.MAX_VALUE, Confidence.LINKED, listOf(MatchReason.Linked))

    /** What the series' names ask for, cleaned: its names, their main titles, the year, a collected edition or not. */
    private class Wanted(val names: List<String>, val mains: List<String>, val year: Int?, val collected: Boolean)

    /** One result's points: each clue adds or takes away, and says why (see [MatchReason]). */
    private fun score(
        s: SourceSeries,
        position: Int,
        wanted: Wanted,
        clues: SeriesClues,
        mangaKnown: Boolean,
    ): Match {
        val reasons = mutableListOf<MatchReason>()
        val points = titlePoints(s, wanted, reasons) +
            collectedPoints(s, wanted.collected, reasons) +
            yearPoints(s, wanted.year, reasons) +
            countPoints(s, clues.bookCount, reasons) +
            publisherPoints(s, clues.publisher, mangaKnown, reasons) +
            writerPoints(s, clues.writers, reasons) +
            formatPoints(s, clues, reasons) +
            kindPoints(s, clues) +
            // the source's own order breaks ties
            maxOf(0, 5 - position) -
            translationCountTakenBack(reasons)
        return Match(s, points.roundToInt(), Confidence.MAYBE, reasons)
    }

    private fun titlePoints(s: SourceSeries, wanted: Wanted, reasons: MutableList<MatchReason>): Double {
        val names = wanted.names
        val mains = wanted.mains
        // fork (19 Dec): a collected edition is looked for when the name says so ("… - The Collected Edition"):
        // the edition words came off the name, so they come off this result's name too, else it's only "similar"
        val theirNames = (listOf(s.title) + s.alternativeTitles).let { all ->
            if (wanted.collected) all + collectedNames(s) else all
        }
        val theirs = theirNames.map { SeriesNames.normalize(it) }.filter { it.isNotEmpty() }
        // their names without a subtitle count a little less: "Frieren" is close to "Frieren: Beyond Journey's End"
        val theirMain = theirNames.mapNotNull { SeriesNames.mainTitle(it) }.map { SeriesNames.normalize(it) }
        val title = names.maxOfOrNull { mine ->
            maxOf(
                theirs.maxOfOrNull { titleSimilarity(mine, it) } ?: 0.0,
                (theirMain.maxOfOrNull { titleSimilarity(mine, it) } ?: 0.0) * 0.9,
            )
        } ?: 0.0
        val byMain = mains.maxOfOrNull { mine -> theirs.maxOfOrNull { titleSimilarity(mine, it) } ?: 0.0 } ?: 0.0
        if (byMain * MAIN_TITLE_SHARE > title) {
            if (byMain >= 0.6) reasons += MatchReason.SimilarTitle
            return byMain * MAIN_TITLE_SHARE * 60
        }
        when {
            title >= 0.999 -> reasons += MatchReason.SameTitle
            title >= 0.6 -> reasons += MatchReason.SimilarTitle
        }
        return title * 60
    }

    /** [s]'s names that say it's a collected edition, without the words that say so. */
    private fun collectedNames(s: SourceSeries): List<String> =
        (listOf(s.title) + s.alternativeTitles).map { SeriesNames.clean(it) }.filter { it.collected }.map { it.text }

    /**
     * fork (19 Dec, the owner: "if it's explicitly called a collected edition in the title it should look for
     * that"): the name says collected edition and so does this result. A name that doesn't say so changes nothing.
     */
    private fun collectedPoints(s: SourceSeries, wanted: Boolean, reasons: MutableList<MatchReason>): Double {
        if (!wanted || collectedNames(s).isEmpty()) return 0.0
        reasons += MatchReason.CollectedEdition
        return COLLECTED_POINTS.toDouble()
    }

    private fun yearPoints(s: SourceSeries, year: Int?, reasons: MutableList<MatchReason>): Double {
        val theirs = s.startYear
        if (year == null || theirs == null) return 0.0
        return when (abs(year - theirs)) {
            0 -> { reasons += MatchReason.SameYear(theirs); 20.0 }
            1 -> { reasons += MatchReason.CloseYear(theirs); 8.0 }
            else -> { reasons += MatchReason.OtherYear(theirs); -30.0 }
        }
    }

    private fun countPoints(s: SourceSeries, have: Int?, reasons: MutableList<MatchReason>): Double {
        val total = s.count
        if (have == null || total == null || total <= 0) return 0.0
        if (have > total + 1) {
            reasons += MatchReason.TooFew(have, total)
            return -25.0
        }
        reasons += MatchReason.Count(have, total)
        // among editions with the same name, the fuller run is usually the original
        val fuller = 5 + minOf(total, 100) / 25.0
        // fork (10 Dec): unless one has exactly as many issues as the books you have: that's most likely it (a
        // one-issue entry was the user's book while a five-issue one of the year before ranked first)
        // fork (19 Dec): worth more than the source's own order and the fuller run: of several series of one name
        // (Batman 1940, 2011, 2016) the one with exactly as many issues as your books is most likely yours
        return if (have == total) fuller + EXACT_COUNT_POINTS else fuller
    }

    /**
     * fork (19 Dec): a translation has as many volumes as the original: the exact count says nothing there, and its
     * points are taken back.
     */
    private fun translationCountTakenBack(reasons: List<MatchReason>): Double {
        val exact = reasons.any { it is MatchReason.Count && it.have == it.total }
        return if (exact && MatchReason.LikelyTranslation in reasons) EXACT_COUNT_POINTS.toDouble() else 0.0
    }

    private fun publisherPoints(
        s: SourceSeries,
        cluePublisher: String?,
        mangaKnown: Boolean,
        reasons: MutableList<MatchReason>,
    ): Double {
        val mine = cluePublisher?.let { SeriesNames.normalize(it) }?.ifEmpty { null }
        val theirs = s.publisher?.let { SeriesNames.normalize(it) }?.ifEmpty { null }
        var points = 0.0
        if (mine != null && theirs != null && overlaps(mine, theirs)) {
            reasons += MatchReason.SamePublisher
            points += 15
        } else if (mine == null && theirs != null && Translations.isTranslator(theirs)) {
            reasons += MatchReason.LikelyTranslation
            points -= 12
        }
        val mangaOnComicVine = s.source == FinderSource.COMICVINE &&
            (mangaKnown || (theirs != null && Translations.isMangaPublisher(theirs)))
        if (mangaOnComicVine) {
            // manga on ComicVine (a Japanese original or a translation): AniList and MangaUpdates know manga better
            if (MatchReason.LikelyTranslation !in reasons) reasons += MatchReason.LikelyTranslation
            points -= 15
        }
        return points
    }

    private fun overlaps(a: String, b: String) = a in b || b in a

    private fun writerPoints(s: SourceSeries, clueWriters: List<String>, reasons: MutableList<MatchReason>): Double {
        val writers = clueWriters.map { SeriesNames.normalize(it) }.filter { it.isNotEmpty() }
        if (writers.isEmpty() || s.people.none { SeriesNames.normalize(it) in writers }) return 0.0
        reasons += MatchReason.SameWriter
        return 15.0
    }

    private fun formatPoints(s: SourceSeries, clues: SeriesClues, reasons: MutableList<MatchReason>): Double {
        val format = s.format?.uppercase() ?: return 0.0
        val novel = format == "NOVEL" || format == "LIGHT NOVEL"
        val fan = format == "DOUJINSHI"
        val oneShot = format == "ONE_SHOT"
        return when {
            fan -> { reasons += MatchReason.Format(s.format, fits = false); -40.0 }
            clues.novels && novel -> { reasons += MatchReason.Format(s.format, fits = true); 10.0 }
            clues.novels && !novel && s.source != FinderSource.COMICVINE -> -8.0
            !clues.novels && novel -> { reasons += MatchReason.Format(s.format, fits = false); -15.0 }
            oneShot && (clues.bookCount ?: 1) > 1 -> { reasons += MatchReason.Format(s.format, fits = false); -15.0 }
            else -> 0.0
        }
    }

    private fun kindPoints(s: SourceSeries, clues: SeriesClues): Double = when (clues.kind) {
        SeriesClues.Kind.UNKNOWN -> 0.0
        SeriesClues.Kind.MANGA -> if (s.source == FinderSource.COMICVINE) -10.0 else 5.0
        SeriesClues.Kind.WESTERN -> if (s.source == FinderSource.COMICVINE) 5.0 else -10.0
    }

    /**
     * How alike two normalized names are, 0 to 1, measured both ways: every word of each must be in the other for
     * a high score, so "batman" is far from "batman beyond". Word overlap, softened by letter pairs for small typos.
     */
    fun titleSimilarity(a: String, b: String): Double {
        if (a == b) return 1.0
        val wa = a.split(' ').toSet()
        val wb = b.split(' ').toSet()
        val common = wa.intersect(wb).size.toDouble()
        val words = 2 * common / (wa.size + wb.size)
        val pairs = bigramDice(a.replace(" ", ""), b.replace(" ", ""))
        return (0.7 * words + 0.3 * pairs).coerceAtMost(0.98)
    }

    private fun bigramDice(a: String, b: String): Double {
        if (a.length < 2 || b.length < 2) return if (a == b) 1.0 else 0.0
        val ba = a.windowed(2).groupingBy { it }.eachCount().toMutableMap()
        var hits = 0
        for (g in b.windowed(2)) {
            val n = ba[g] ?: 0
            if (n > 0) { hits++; ba[g] = n - 1 }
        }
        return 2.0 * hits / (a.length - 1 + b.length - 1)
    }
}

/**
 * Publishers that bring out translations or reprints of English-language comics (and their own). Their editions
 * carry the same title and year as the original, so without other clues they're ranked a little lower. Not applied
 * when the series' own publisher is known.
 */
object Translations {
    private val translators = listOf(
        "panini", "cross cult", "urban comics", "planeta", "abril", "zinco", "ecc ediciones", "novaro", "glenat",
        "delcourt", "saldapress", "bonnier", "tokyopop gmbh", "astiberri", "darkwood", "asukashinsha", "silvester",
        "apart forlag", "interpresse", "epucol", "editorial vid", "elvifrance", "europe comics", "dargaud", "dupuis",
        "egmont", "carlsen", "norma editorial", "rw edizioni", "bao publishing", "mondadori", "semic", "kana",
        "pika", "kurokawa", "ki oon", "egmont ehapa", "splitter", "salvat", "levoir", "eaglemoss", "hachette",
        // fork (19 Dec, the deep dive): reprints in English, as like the original as a translation (Titan's UK
        // Batman/Superman, Gemstone's and Russ Cochran's EC books), and Garbo's Spanish Vampirella
        "titan", "gemstone", "russ cochran", "garbo",
    )

    fun isTranslator(normalizedPublisher: String): Boolean = translators.any { it in normalizedPublisher }

    /** Publishers of manga, in Japan, Korea and China and in translation. */
    private val mangaPublishers = listOf(
        "shueisha", "kodansha", "shogakukan", "hakusensha", "square enix", "kadokawa", "akita shoten", "futabasha",
        "houbunsha", "media factory", "ichijinsha", "mag garden", "tokuma", "viz", "yen press", "seven seas",
        "tokyopop", "del rey manga", "vertical", "digital manga", "go comi", "kodansha comics", "udon",
        "punainen jattilainen", "carlsen manga", "egmont manga", "panini manga", "planeta manga", "norma editorial",
        "ivrea", "j pop", "star comics", "chuang yi", "tong li", "daiwon", "haksan", "seoul munhwasa", "ki oon",
        "kurokawa", "kaze", "tonkam", "soleil manga", "ponent mon", "kana", "pika", "glenat manga", "jbc",
    )

    fun isMangaPublisher(normalizedPublisher: String): Boolean = mangaPublishers.any { it in normalizedPublisher }
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

/**
 * A book's title made ready for finding its own ComicVine entry, when its series isn't one entry (an event collected
 * as one series, like "Swords of Sorrow - The Complete Saga"): "Swords of Sorrow: Dejah Thoris and Irene Adler 1 of
 * Three" searches "Swords of Sorrow: Dejah Thoris and Irene Adler" for issue 1.
 */
data class BookSearchName(
    /** What to search for. */
    val text: String,
    /** The issue within its entry, when the title says ("1 of Three", "#2"). */
    val number: String? = null,
    val year: Int? = null,
)

object BookNames {
    private val numberWords = listOf(
        "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve",
    )
    private val countWord = "(?:\\d{1,3}|${numberWords.joinToString("|")})"

    /** "One Shot", "One-Shot", "OS" at the end. */
    private val oneShot = Regex("""(?i)\s*[-:]?\s*\b(?:one[\s-]?shot|os)\s*$""")

    /** "1 of Six", "2 of 4" at the end: the issue, and how many there are. */
    private val ofCount = Regex("""(?i)\s+(\d{1,3})\s+of\s+$countWord\s*$""")

    /** "#2" at the end. */
    private val hashNumber = Regex("""\s*#\s*(\d{1,4}(?:\.\d+)?)\s*$""")

    fun forSearch(title: String): BookSearchName {
        var text = title.trim()
        var number: String? = null
        repeat(2) {
            text = oneShot.replace(text, "").trim()
            for (mark in listOf(ofCount, hashNumber)) {
                mark.find(text)?.let { number = number ?: it.groupValues[1]; text = text.substring(0, it.range.first) }
            }
            text = text.trim()
        }
        val clean = SeriesNames.clean(text)
        return BookSearchName(clean.text, number?.trimStart('0')?.ifEmpty { "0" }, clean.year)
    }
}

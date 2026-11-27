// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

/**
 * A series name made ready for searching, with what was taken out kept as clues: "Batman v3 (2016-2021) [Digital]"
 * searches "Batman", with 2016 as the year.
 */
data class CleanName(
    /** What to search for. */
    val text: String,
    /** A year found in the name ("(2016)", "(2016-2021)"). */
    val year: Int? = null,
    /** "Omnibus", "TPB", "Deluxe Edition" and the like were in the name: a collected edition. */
    val collected: Boolean = false,
)

object SeriesNames {
    // every bracket escaped: Android's regex engine refuses a bare "]" or "}" (the desktop one allows it)
    private val brackets = Regex("""\[[^\]]*\]|\{[^\}]*\}""")
    private val parens = Regex("""\(([^)]*)\)""")
    /** "2016", "2016-2021", "2016-", "2016-present" */
    private val yearOnly = Regex(
        """^\s*((?:19|20)\d\d)(?:\s*-\s*(?:(?:19|20)\d\d|present|now)?)?\s*$""",
        RegexOption.IGNORE_CASE,
    )

    /** "Vol. 3", "Volume 1-10", "v01-v12", "#1-12", "001-054" at the end */
    private val volumeMarks = Regex(
        """(?i)\s+(?:vol(?:ume)?\.?\s*\d+(?:\s*-\s*\d+)?|v\d+(?:\s*-\s*v?\d+)?""" +
            """|#\s*\d+(?:\s*-\s*\d+)?|\d{1,4}\s*-\s*\d{1,4})\s*$"""
    )
    private val trailingNumber = Regex("""\s+\d{1,4}$""")
    private val editions = Regex(
        """(?i)\s*[-:]?\s*\b(?:tpb|hc|gn|omnibus|compendium|deluxe(?:\s+edition)?|master\s+edition""" +
            """|complete(?:\s+edition)?|collected(?:\s+edition)?)\s*$"""
    )
    private val articleAtEnd = Regex("""(?i)^(.+),\s*(the|a|an)$""")

    /** The cleaned name and the clues taken out of it. Never empty when [raw] isn't: worst case it's [raw] trimmed. */
    fun clean(raw: String): CleanName {
        var text = raw.trim()
        if (text.isEmpty()) return CleanName("")
        // file-name habits
        text = text.replace('_', ' ')
        text = Regex("""(?<=\p{L})\.(?=\p{L}{2})""").replace(text, " ")
        text = brackets.replace(text, " ")
        var year: Int? = null
        text = parens.replace(text) { m ->
            yearOnly.find(m.groupValues[1])?.let { if (year == null) year = it.groupValues[1].toInt() }
            " "
        }
        text = text.replace(Regex("""\s+"""), " ").trim()

        var collected = false
        repeat(3) {
            val before = text
            editions.find(text)?.let { collected = true; text = text.substring(0, it.range.first).trim() }
            text = volumeMarks.replace(text, "").trim()
            if (text == before) return@repeat
        }
        text = trailingNumber.replace(text, "").trim().trimEnd('-', ':', ',').trim()
        articleAtEnd.matchEntire(text)?.let { text = "${it.groupValues[2]} ${it.groupValues[1]}" }
        if (text.isEmpty()) text = raw.trim()
        return CleanName(text, year, collected)
    }

    /** The name before a subtitle ("Locke & Key: Head Games" -> "Locke & Key"), or null when there's none. */
    fun mainTitle(name: String): String? {
        val cut = listOf(": ", " - ", " – ").mapNotNull { sep -> name.indexOf(sep).takeIf { it > 0 } }.minOrNull()
            ?: return null
        return name.substring(0, cut).trim().takeIf { it.length >= 2 }
    }

    /**
     * The form names are compared in: lower case, accents folded, "&" as "and", punctuation dropped, a leading "the"
     * dropped, full-width letters made normal. "The Walking Dead!" and "walking dead" compare equal.
     */
    fun normalize(name: String): String {
        val sb = StringBuilder(name.length)
        for (ch in name.lowercase()) {
            val c = fullWidth(ch)
            when {
                c == '&' -> sb.append(" and ")
                c.isLetterOrDigit() -> sb.append(fold(c))
                else -> sb.append(' ')
            }
        }
        val words = sb.toString().split(' ').filter { it.isNotEmpty() }
        return (if (words.size > 1 && words.first() == "the") words.drop(1) else words).joinToString(" ")
    }

    /** Full-width forms (Ａ, ｂ, ３) as their usual letters and digits. */
    private fun fullWidth(c: Char): Char = if (c in '！'..'～') (c - 0xFEE0) else c

    /** Accented Latin letters and their plain ones (Pokémon = Pokemon). */
    private val folds: Map<Char, Char> = mapOf(
        'à' to 'a', 'á' to 'a', 'â' to 'a', 'ã' to 'a', 'ä' to 'a', 'å' to 'a', 'ā' to 'a', 'ă' to 'a', 'ą' to 'a',
        'ç' to 'c', 'ć' to 'c', 'č' to 'c',
        'ď' to 'd', 'đ' to 'd',
        'è' to 'e', 'é' to 'e', 'ê' to 'e', 'ë' to 'e', 'ē' to 'e', 'ė' to 'e', 'ę' to 'e', 'ě' to 'e',
        'ì' to 'i', 'í' to 'i', 'î' to 'i', 'ï' to 'i', 'ī' to 'i', 'į' to 'i', 'ı' to 'i',
        'ñ' to 'n', 'ń' to 'n', 'ň' to 'n',
        'ò' to 'o', 'ó' to 'o', 'ô' to 'o', 'õ' to 'o', 'ö' to 'o', 'ø' to 'o', 'ō' to 'o', 'ő' to 'o',
        'ù' to 'u', 'ú' to 'u', 'û' to 'u', 'ü' to 'u', 'ū' to 'u', 'ů' to 'u', 'ű' to 'u', 'ų' to 'u',
        'ý' to 'y', 'ÿ' to 'y',
        'ž' to 'z', 'ź' to 'z', 'ż' to 'z',
        'ś' to 's', 'š' to 's', 'ş' to 's',
        'ř' to 'r',
        'ł' to 'l',
    )

    private fun fold(c: Char): Char = folds[c] ?: c
}

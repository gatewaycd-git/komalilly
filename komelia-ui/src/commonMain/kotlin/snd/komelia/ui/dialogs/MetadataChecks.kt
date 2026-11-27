// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs

import androidx.compose.runtime.Composable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.edit_check_age_rating
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.edit_check_isbn
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.edit_check_language
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.edit_check_link_url
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.edit_check_needed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.edit_check_number
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.edit_check_total
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import snd.komga.client.common.KomgaWebLink
import snd.komga.client.series.KomgaAlternativeTitle

/**
 * What the edit dialogs accept, field by field, so nothing is sent that Komga (or a local library's files) would
 * refuse. Each check gives the problem, or null when the value is fine; an empty optional field is always fine.
 */
object MetadataChecks {
    enum class Problem(val message: StringResource) {
        NEEDED(Res.string.edit_check_needed),
        NUMBER(Res.string.edit_check_number),
        ISBN(Res.string.edit_check_isbn),
        LANGUAGE(Res.string.edit_check_language),
        AGE_RATING(Res.string.edit_check_age_rating),
        TOTAL(Res.string.edit_check_total),
        LINK_URL(Res.string.edit_check_link_url),
    }

    /** Title, book number, a link's label, another title: can't be left empty. */
    fun needed(text: String): Problem? = if (text.isBlank()) Problem.NEEDED else null

    /** The sort number: a number such as 3 or 3.5. */
    fun sortNumber(text: String): Problem? = when {
        text.isBlank() -> Problem.NEEDED
        text.trim().toFloatOrNull()?.takeIf { it.isFinite() } == null -> Problem.NUMBER
        else -> null
    }

    /** An ISBN-10 or ISBN-13 with a correct check digit; dashes and spaces are fine. */
    fun isbn(text: String): Problem? {
        if (text.isBlank()) return null
        val s = text.filterNot { it == '-' || it == ' ' }.uppercase()
        val ok = when (s.length) {
            13 -> s.all { it.isDigit() } && isbn13Sum(s) % 10 == 0
            10 -> s.take(9).all { it.isDigit() } && (s[9].isDigit() || s[9] == 'X') && isbn10Sum(s) % 11 == 0
            else -> false
        }
        return if (ok) null else Problem.ISBN
    }

    // ISBN-13: digits weighted 1, 3, 1, 3...; ISBN-10: weighted 10 down to 1, X standing for 10
    private fun isbn13Sum(s: String) = s.mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 1 else 3 }.sum()
    private fun isbn10Sum(s: String) = s.mapIndexed { i, c -> (if (c == 'X') 10 else c - '0') * (10 - i) }.sum()

    private val languageTag = Regex("^[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})*$")

    /** A language code (BCP 47) such as en, ja or zh-Hant. */
    fun language(text: String): Problem? =
        if (text.isBlank() || languageTag.matches(text.trim())) null else Problem.LANGUAGE

    /** Age rating: 0 or more. */
    fun ageRating(value: Int?): Problem? = if (value != null && value < 0) Problem.AGE_RATING else null

    /** Total number of books: 1 or more. */
    fun totalBookCount(value: Int?): Problem? = if (value != null && value < 1) Problem.TOTAL else null

    /** A link's address: a web address (http or https) with a host. */
    fun linkUrl(text: String): Problem? {
        if (text.isBlank()) return Problem.NEEDED
        val t = text.trim()
        val rest = when {
            t.startsWith("https://", ignoreCase = true) -> t.substring(8)
            t.startsWith("http://", ignoreCase = true) -> t.substring(7)
            else -> return Problem.LINK_URL
        }
        val host = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        return if (host.isNotBlank() && ' ' !in t) null else Problem.LINK_URL
    }

    fun linksOk(links: List<KomgaWebLink>) = links.all { needed(it.label) == null && linkUrl(it.url) == null }

    fun titlesOk(titles: List<KomgaAlternativeTitle>) =
        titles.all { needed(it.label) == null && needed(it.title) == null }
}

/** The message for [problem], or null for none. */
@Composable
fun problemText(problem: MetadataChecks.Problem?): String? = problem?.let { stringResource(it.message) }

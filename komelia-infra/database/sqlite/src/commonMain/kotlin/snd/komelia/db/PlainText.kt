// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import io.github.oshai.kotlinlogging.KotlinLogging
import org.jetbrains.exposed.v1.core.CustomFunction
import org.jetbrains.exposed.v1.core.ExpressionWithColumnType
import org.jetbrains.exposed.v1.core.TextColumnType
import java.sql.Connection
import java.sql.SQLException
import java.text.Normalizer

private val logger = KotlinLogging.logger {}

private val marks = Regex("\\p{Mn}+")

/** Letters with a stroke, which aren't a letter and a mark to Unicode. */
private val strokes = mapOf('ł' to 'l', 'ø' to 'o', 'đ' to 'd', 'ħ' to 'h')

/**
 * fork (23 Dec): [text] in small letters and without accents: how Komga compares and orders titles. SQLite's own
 * lower() knows a to z only, so offline "Élan" came after "Zot", wasn't among the E's and wasn't found by "elan".
 */
internal fun plain(text: String): String {
    val small = text.lowercase()
    if (small.all { it.code < 128 }) return small
    val letters = Normalizer.normalize(small, Normalizer.Form.NFD).replace(marks, "")
    return if (letters.any(strokes::containsKey)) letters.map { strokes[it] ?: it }.joinToString("") else letters
}

/**
 * [plain] in the database: every connection is taught it ([teach]). Should one not learn it, titles are compared by
 * SQLite's own lower() as before: accents count then, but every list still opens.
 */
internal class PlainText private constructor() : org.sqlite.Function() {
    override fun xFunc() {
        value_text(0).let { text -> if (text == null) result() else result(plain(text)) }
    }

    companion object {
        private const val NAME = "plain"

        @Volatile
        internal var isKnown = true

        fun teach(connection: Connection) {
            try {
                create(connection, NAME, PlainText(), 1, FLAG_DETERMINISTIC)
            } catch (e: SQLException) {
                logger.warn(e) { "The database couldn't learn to compare titles without their accents" }
                isKnown = false
            }
        }

        operator fun invoke(text: ExpressionWithColumnType<out String?>) =
            CustomFunction<String>(if (isKnown) NAME else "lower", TextColumnType(), text)
    }
}

/** This text as [plain] has it, to compare or order by. */
internal fun ExpressionWithColumnType<out String?>.plain(): CustomFunction<String> = PlainText(this)

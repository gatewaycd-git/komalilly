// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import kotlin.test.Test
import kotlin.test.assertEquals

/** Book titles from an event collected as one series (your Swords of Sorrow), made into searches. */
class BookNamesTest {
    private fun check(title: String, text: String, number: String? = null, year: Int? = null) =
        assertEquals(BookSearchName(text, number, year), BookNames.forSearch(title))

    @Test
    fun `a mini-series issue says which issue of how many`() {
        check("Swords of Sorrow 1 of Six", "Swords of Sorrow", "1")
        check(
            "Swords of Sorrow: Dejah Thoris and Irene Adler 1 of Three",
            "Swords of Sorrow: Dejah Thoris and Irene Adler",
            "1",
        )
        check("Swords of Sorrow 4 of 6", "Swords of Sorrow", "4")
    }

    @Test
    fun `a one-shot loses the words that say so`() {
        check("Swords of Sorrow: Chaos! Prequel One Shot", "Swords of Sorrow: Chaos! Prequel")
        check(
            "Swords of Sorrow: Vampirella and Jennifer Blood One-Shot",
            "Swords of Sorrow: Vampirella and Jennifer Blood",
        )
        check(
            "Swords of Sorrow - Masquerade & Kato (2015) Volume 01 OS",
            "Swords of Sorrow - Masquerade & Kato",
            year = 2015,
        )
    }

    @Test
    fun `a hash number is the issue`() {
        check("Witchblade: Red Sonja #2", "Witchblade: Red Sonja", "2")
        check("Lady Death #003", "Lady Death", "3")
    }

    @Test
    fun `a plain title is searched as it is`() {
        check("Swords of Sorrow: Black Sparrow & Lady Zorro", "Swords of Sorrow: Black Sparrow & Lady Zorro")
    }
}

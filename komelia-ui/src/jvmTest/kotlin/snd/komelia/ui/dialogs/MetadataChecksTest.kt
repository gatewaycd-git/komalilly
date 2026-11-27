// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs

import snd.komelia.ui.dialogs.MetadataChecks.Problem
import snd.komga.client.common.KomgaWebLink
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the edit dialogs accept before Save turns on. */
class MetadataChecksTest {
    @Test
    fun `empty is refused only where a value is needed`() {
        assertEquals(Problem.NEEDED, MetadataChecks.needed("  "))
        assertNull(MetadataChecks.needed("Bone"))
        assertNull(MetadataChecks.isbn(""))
        assertNull(MetadataChecks.language(""))
        assertNull(MetadataChecks.ageRating(null))
        assertNull(MetadataChecks.totalBookCount(null))
    }

    @Test
    fun `sort numbers are numbers`() {
        assertNull(MetadataChecks.sortNumber("3"))
        assertNull(MetadataChecks.sortNumber(" 3.5 "))
        assertEquals(Problem.NEEDED, MetadataChecks.sortNumber(""))
        assertEquals(Problem.NUMBER, MetadataChecks.sortNumber("3a"))
        assertEquals(Problem.NUMBER, MetadataChecks.sortNumber("NaN"))
    }

    @Test
    fun `ISBNs need a correct check digit`() {
        assertNull(MetadataChecks.isbn("978-0-306-40615-7"))
        assertNull(MetadataChecks.isbn("9780306406157"))
        assertNull(MetadataChecks.isbn("1-888963-14-X"))
        assertNull(MetadataChecks.isbn("0306406152"))
        assertEquals(Problem.ISBN, MetadataChecks.isbn("9780306406158"), "wrong check digit")
        assertEquals(Problem.ISBN, MetadataChecks.isbn("12345"))
        assertEquals(Problem.ISBN, MetadataChecks.isbn("ISBN 978"))
    }

    @Test
    fun `languages are language codes`() {
        listOf("en", "ja", "eng", "zh-Hant", "en-US", "pt-BR").forEach { assertNull(MetadataChecks.language(it), it) }
        listOf("English", "e", "en_US", "en-", "日本語").forEach {
            assertEquals(Problem.LANGUAGE, MetadataChecks.language(it), it)
        }
    }

    @Test
    fun `age rating and book count ranges`() {
        assertNull(MetadataChecks.ageRating(0))
        assertEquals(Problem.AGE_RATING, MetadataChecks.ageRating(-1))
        assertNull(MetadataChecks.totalBookCount(1))
        assertEquals(Problem.TOTAL, MetadataChecks.totalBookCount(0))
    }

    @Test
    fun `links need a label and a web address`() {
        assertNull(MetadataChecks.linkUrl("https://anilist.co/manga/30002"))
        assertNull(MetadataChecks.linkUrl("http://example.com"))
        assertEquals(Problem.NEEDED, MetadataChecks.linkUrl(""))
        assertEquals(Problem.LINK_URL, MetadataChecks.linkUrl("anilist.co/manga/1"))
        assertEquals(Problem.LINK_URL, MetadataChecks.linkUrl("https://"))
        assertEquals(Problem.LINK_URL, MetadataChecks.linkUrl("https://a b.com"))
        assertTrue(MetadataChecks.linksOk(listOf(KomgaWebLink("AniList", "https://anilist.co"))))
        assertFalse(MetadataChecks.linksOk(listOf(KomgaWebLink("", "https://anilist.co"))))
    }
}

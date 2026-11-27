// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SeriesNamesTest {
    private fun clean(raw: String) = SeriesNames.clean(raw)

    @Test
    fun `file-name habits are cleaned and the year kept`() {
        assertEquals(CleanName("Saga", 2012), clean("Saga (2012)"))
        assertEquals(CleanName("Batman", 2016), clean("Batman v3 (2016-2021) [Digital] (Zone-Empire)"))
        assertEquals(CleanName("Batman", 2016), clean("Batman (2016-) (of 6)"))
        assertEquals(CleanName("The Walking Dead", null), clean("Walking Dead, The"))
        assertEquals(CleanName("Y - The Last Man", 2002), clean("Y_-_The_Last_Man_(2002)"))
        assertEquals(CleanName("One Piece", null), clean("One Piece Vol. 01-10"))
        assertEquals(CleanName("Berserk", null), clean("Berserk v01-v41"))
        assertEquals(CleanName("Hellboy", null), clean("Hellboy #1-12"))
        assertEquals(CleanName("Saga", null), clean("Saga 001-054"))
        assertEquals(CleanName("Bone", null), clean("Bone 01"))
    }

    @Test
    fun `collected editions are noticed`() {
        assertEquals(CleanName("Attack on Titan", null, collected = true), clean("Attack on Titan Omnibus"))
        assertEquals(CleanName("Berserk", null, collected = true), clean("Berserk Deluxe Edition"))
        assertEquals(CleanName("East of West", 2013, collected = true), clean("East of West (2013) TPB"))
        // a title that only looks like one stays
        assertEquals("Bone Collection", clean("Bone Collection").text)
    }

    @Test
    fun `names that are only numbers or brackets are kept rather than emptied`() {
        assertEquals("1984", clean("1984").text)
        assertEquals("20th Century Boys", clean("20th Century Boys").text)
        assertEquals("Mr. Miracle", clean("Mr. Miracle").text)
        assertEquals("[Digital]", clean("[Digital]").text)
    }

    @Test
    fun `names compare equal however they are written`() {
        assertEquals(SeriesNames.normalize("walking dead"), SeriesNames.normalize("The Walking Dead!"))
        assertEquals(SeriesNames.normalize("Pokemon"), SeriesNames.normalize("Pokémon"))
        assertEquals(SeriesNames.normalize("Locke and Key"), SeriesNames.normalize("Locke & Key"))
        assertEquals(SeriesNames.normalize("SPY x FAMILY"), SeriesNames.normalize("Spy x Family!"))
        assertEquals("abc 123", SeriesNames.normalize("ＡＢＣ　１２３"))
        assertEquals(SeriesNames.normalize("Yotsuba and"), SeriesNames.normalize("Yotsuba&!"))
    }

    @Test
    fun `the main title is the part before a subtitle`() {
        assertEquals("Locke & Key", SeriesNames.mainTitle("Locke & Key: Head Games"))
        // one letter isn't a title on its own
        assertNull(SeriesNames.mainTitle("Y: The Last Man"))
        assertNull(SeriesNames.mainTitle("Saga"))
    }

    @Test
    fun `titles are compared both ways`() {
        val s = MatchScorer::titleSimilarity
        assertEquals(1.0, s("saga", "saga"))
        assertTrue(s("batman", "batman beyond") < 0.8, "a longer title isn't nearly the same")
        assertTrue(s("saga", "vinland saga") < 0.8)
        assertTrue(s("spy x family", "spy family") > 0.7, "close spellings stay close")
        assertTrue(s("one piece", "one peice") > 0.5, "a small typo stays close")
    }

    @Test
    fun `summaries keep a link's words, not its address`() {
        assertEquals(
            "They're not on the same page.\n\nOfficial English Translation",
            SummaryText.plain(
                "They're not on the same page.\n\n[Official English Translation](https://mangaplanet.com/comic/642b)",
            ),
        )
        assertEquals("[not a link]", SummaryText.plain("[not a link]"))
    }

    @Test
    fun `a series named only by its volume is searched by the folder it sits in`() {
        assertTrue(SeriesNames.isVolumeOnly("Volume 01 (2014)"))
        assertTrue(SeriesNames.isVolumeOnly("Vol. 3"))
        assertTrue(SeriesNames.isVolumeOnly("Book 2"))
        assertFalse(SeriesNames.isVolumeOnly("Saga (2012)"))
        assertFalse(SeriesNames.isVolumeOnly("Low"))
        val invincible = "/comics/Unsorted/Invincible/Volume 01 (2018)"
        assertEquals(
            listOf("Invincible", "Volume 01 (2018)"),
            SeriesNames.searchNames("Volume 01 (2018)", "Volume 01 (2018)", invincible),
        )
        assertEquals(
            listOf("Saga (2012)"),
            SeriesNames.searchNames("Saga (2012)", "Saga (2012)", "/comics/Saga/Saga (2012)"),
            "a real name is searched as it is",
        )
        assertEquals(
            listOf("Saga"),
            DetailsSearch.queriesFor(
                SeriesClues(SeriesNames.searchNames("Volume 01 (2012)", "", "/c/Saga/Volume 01 (2012)")),
                null,
            ),
            "the volume's own name isn't searched",
        )
        val desktop = """C:\Comics\Chew - Taster's Choice\Volume 01 (2009)"""
        assertEquals("Chew - Taster's Choice", SeriesNames.parentFolder(desktop))
        val android = "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/" +
            "primary%3ABooks%2FHalo%2FVolume%2001"
        assertEquals("Halo", SeriesNames.parentFolder(android))
    }
}

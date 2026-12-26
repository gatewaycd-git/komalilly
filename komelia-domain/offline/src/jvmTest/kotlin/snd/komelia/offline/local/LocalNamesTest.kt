// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import kotlinx.datetime.LocalDate
import snd.komga.client.common.KomgaAuthor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalNamesTest {

    @Test
    fun namesSortTheWayPeopleExpect() {
        val sorted = listOf("10.jpg", "2.jpg", "1.jpg", "Vol 10", "vol 9", "Vol 1", "001b.png", "1a.png")
            .sortedWith(NaturalOrder)
        assertEquals(listOf("1.jpg", "1a.png", "001b.png", "2.jpg", "10.jpg", "Vol 1", "vol 9", "Vol 10"), sorted)
        assertTrue(NaturalOrder.compare("page 2", "page 10") < 0)
        assertTrue(NaturalOrder.compare("a", "a") == 0)
    }

    @Test
    fun downloadIdsAreRemovedButMeaningfulBracketsStay() {
        assertEquals("Saga", LocalNames.seriesName("Saga [0JX7Q3G4FQ1QW]"))
        assertEquals("Saga", LocalNames.seriesName("Saga [ser1]"))
        assertEquals("Saga [2012]", LocalNames.seriesName("Saga [2012]"))
        assertEquals("Saga [Digital]", LocalNames.seriesName("Saga [Digital]"))
        assertEquals("[abc123]", LocalNames.seriesName("[abc123]"))
        assertEquals("Saga 01", LocalNames.bookTitle("Saga 01.cbz"))
        assertEquals("Saga 01", LocalNames.bookTitle("Saga 01 [b9x1].cbz"))
    }

    @Test
    fun bookFilesAndPagesAreRecognisedByExtension() {
        assertEquals(LocalBookKind.ZIP, LocalNames.bookKind("a.CBZ"))
        assertEquals(LocalBookKind.ZIP, LocalNames.bookKind("a.zip"))
        assertEquals(LocalBookKind.PDF, LocalNames.bookKind("a.pdf"))
        assertEquals(LocalBookKind.EPUB, LocalNames.bookKind("a.epub"))
        assertEquals(LocalBookKind.RAR, LocalNames.bookKind("a.cbr"))
        assertEquals(LocalBookKind.RAR, LocalNames.bookKind("a.RAR"))
        assertEquals(LocalBookKind.SEVEN_ZIP, LocalNames.bookKind("a.cb7"))
        assertEquals(LocalBookKind.TAR, LocalNames.bookKind("a.CBT"))
        for (ending in LocalNames.bookEndings) assertTrue(LocalNames.bookKind("a.$ending") != null, ending)
        assertNull(LocalNames.bookKind("a.tar.gz"))
        assertNull(LocalNames.bookKind("notes.txt"))
        assertEquals("image/webp", LocalNames.imageMediaType("001.WEBP"))
        assertEquals("image/jxl", LocalNames.imageMediaType("p.jxl"))
        assertEquals("image/bmp", LocalNames.imageMediaType("p.BMP"))
        assertNull(LocalNames.imageMediaType("Thumbs.db"))
        assertTrue(LocalNames.isHidden(".komalilly"))
        assertTrue(LocalNames.isHidden("__MACOSX"))
    }

    @Test
    fun comicInfoGivesTitleNumberSummaryDateAuthorsAndTags() {
        val info = ComicInfo.parse(
            """
            <?xml version="1.0"?>
            <ComicInfo xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
              <Title>The Great Cow Race</Title>
              <Series>Bone</Series>
              <Number>2</Number>
              <Summary>Fone &amp; Phoney &lt;3 &#233;</Summary>
              <Year>1996</Year><Month>4</Month>
              <Writer>Jeff Smith</Writer>
              <Penciller>Jeff Smith, Someone Else</Penciller>
              <Genre>Fantasy, Humor</Genre>
              <Tags>Kids</Tags>
            </ComicInfo>
            """.trimIndent()
        )
        assertEquals("The Great Cow Race", info.title)
        assertEquals("2", info.number)
        assertEquals("Fone & Phoney <3 é", info.summary)
        assertEquals(LocalDate(1996, 4, 1), info.releaseDate)
        assertEquals(
            listOf(
                KomgaAuthor("Jeff Smith", "writer"),
                KomgaAuthor("Jeff Smith", "penciller"),
                KomgaAuthor("Someone Else", "penciller"),
            ),
            info.authors,
        )
        assertEquals(listOf("Kids", "Fantasy", "Humor"), info.tags)
    }

    @Test
    fun brokenComicInfoGivesFewerFieldsNotAnError() {
        val info = ComicInfo.parse("<ComicInfo><Title>Half<Number>x</ComicInfo")
        assertNull(info.title)
        assertNull(info.releaseDate)
        assertEquals(ComicInfo(), ComicInfo.parse("not xml at all"))
    }
}

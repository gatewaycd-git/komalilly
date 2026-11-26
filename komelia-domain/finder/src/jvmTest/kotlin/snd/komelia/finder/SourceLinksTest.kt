// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SourceLinksTest {
    @Test
    fun `links to each source are read`() {
        assertEquals(
            SourceRef(FinderSource.ANILIST, "30002"),
            SourceLinks.parse("https://anilist.co/manga/30002/Berserk/"),
        )
        // the MangaUpdates short id is the API id in base 36
        assertEquals(
            SourceRef(FinderSource.MANGAUPDATES, "51239621230"),
            SourceLinks.parse("https://www.mangaupdates.com/series/njeqwry/berserk"),
        )
        assertEquals(
            SourceRef(FinderSource.COMICVINE, "46568"),
            SourceLinks.parse("https://comicvine.gamespot.com/saga/4050-46568/"),
        )
        assertEquals(
            SourceRef(FinderSource.COMICVINE, "338695", SourceRef.Kind.COMICVINE_ISSUE),
            SourceLinks.parse("https://comicvine.gamespot.com/batman-58/4000-338695/"),
        )
        assertEquals(SourceRef(FinderSource.COMICVINE, "46568"), SourceLinks.parse(" 4050-46568 "))
    }

    @Test
    fun `other text and other sites are ignored`() {
        assertNull(SourceLinks.parse("Saga"))
        assertNull(SourceLinks.parse("https://myanimelist.net/manga/2/Berserk"))
        assertNull(SourceLinks.parse("Batman 4050"))
        assertNull(SourceLinks.parse("https://anilist.co/anime/21/One-Piece"))
    }

    @Test
    fun `several links give each entry once, series before issues`() {
        val refs = SourceLinks.parseAll(
            listOf(
                "https://comicvine.gamespot.com/batman-58/4000-338695/",
                "https://anilist.co/manga/30002",
                "https://anilist.co/manga/30002/Berserk",
                "https://example.com/somewhere",
            )
        )
        assertEquals(
            listOf(
                SourceRef(FinderSource.ANILIST, "30002"),
                SourceRef(FinderSource.COMICVINE, "338695", SourceRef.Kind.COMICVINE_ISSUE),
            ),
            refs,
        )
    }
}

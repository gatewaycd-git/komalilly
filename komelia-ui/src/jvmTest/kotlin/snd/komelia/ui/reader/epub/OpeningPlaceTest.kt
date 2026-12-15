// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.epub

import kotlinx.coroutines.runBlocking
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.fake
import snd.komelia.ui.vm.TestData
import snd.komga.client.book.MediaProfile
import snd.komga.client.book.R2Device
import snd.komga.client.book.R2Location
import snd.komga.client.book.R2Locator
import snd.komga.client.book.R2Positions
import snd.komga.client.book.R2Progression
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/**
 * Opening an EPUB is reading it: its place is saved at once, with the time of opening, so it comes first in Keep
 * reading. Both EPUB readers go through this.
 */
class OpeningPlaceTest {
    private val now = Instant.parse("2026-12-14T09:00:00Z")
    private val start = locator("ch1.xhtml", position = 1, progression = 0f)
    private val sent = mutableListOf<R2Progression>()

    private fun locator(href: String, position: Int, progression: Float) = R2Locator(
        href = href,
        type = "application/xhtml+xml",
        locations = R2Location(position = position, progression = progression, totalProgression = progression),
    )

    private fun api(saved: R2Progression?) = fake<KomgaBookApi> { method, args ->
        when {
            method.name.startsWith("getReadiumProgression") -> saved
            method.name.startsWith("getReadiumPositions") -> R2Positions(2, listOf(start, locator("ch2.xhtml", 2, 0f)))
            method.name.startsWith("updateReadiumProgression") -> {
                sent += args[1] as R2Progression
                Unit
            }

            else -> null
        }
    }

    private fun epub(book: KomeliaBook) = book.copy(media = book.media.copy(mediaProfile = MediaProfile.EPUB))

    @Test
    fun `a book not begun is saved at its start`() = runBlocking {
        saveOpeningPlace(api(saved = null), epub(TestData.book("b1")), now)
        assertEquals(listOf(start), sent.map { it.locator })
        assertEquals(now, sent.single().modified)
    }

    @Test
    fun `a book being read keeps its place, with the time of opening`() = runBlocking {
        val place = R2Progression(
            modified = Instant.parse("2026-12-01T10:00:00Z"),
            device = R2Device("other", "Other"),
            locator = locator("ch2.xhtml", 2, 0.5f),
        )
        saveOpeningPlace(api(place), epub(TestData.book("b1", progress = 2 to "2026-12-01T10:00:00Z")), now)
        assertEquals(listOf(place.copy(modified = now)), sent)
    }

    @Test
    fun `a finished book stays finished`() = runBlocking {
        val finished = TestData.book("b1", progress = 10 to "2026-12-01T10:00:00Z", completed = true)
        saveOpeningPlace(api(saved = null), epub(finished), now)
        assertEquals(emptyList(), sent)
    }

    @Test
    fun `a place kept only as a page number is not sent back as the start`() = runBlocking {
        val pageOnly = R2Progression(now, R2Device("", ""), R2Locator("", ""))
        saveOpeningPlace(api(pageOnly), epub(TestData.book("b1", progress = 3 to "2026-12-01T10:00:00Z")), now)
        assertEquals(emptyList(), sent)
    }

    @Test
    fun `a book read as pictures is left to the picture reader`() = runBlocking {
        saveOpeningPlace(api(saved = null), TestData.book("b1"), now)
        assertEquals(emptyList(), sent)
    }
}

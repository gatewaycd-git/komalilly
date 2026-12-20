// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.readprogress.actions

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import snd.komelia.db.TransactionTemplate
import snd.komelia.offline.local.ArchiveEntry
import snd.komelia.offline.local.LocalEpubMap
import snd.komelia.offline.media.model.MediaExtensionEpub
import snd.komelia.offline.media.model.OfflineMedia
import snd.komelia.offline.media.repository.OfflineMediaRepository
import snd.komelia.offline.readprogress.OfflineReadProgress
import snd.komelia.offline.readprogress.OfflineReadProgressRepository
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaMediaStatus
import snd.komga.client.book.MediaProfile
import snd.komga.client.book.R2Device
import snd.komga.client.book.R2Location
import snd.komga.client.book.R2Locator
import snd.komga.client.book.R2Progression
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.user.KomgaUserId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

/** Reading progress saved on the device (offline, or a local library): comics by page, EPUBs by position. */
class ProgressMarkProgressionActionTest {
    private val bookId = KomgaBookId("b1")
    private val userId = KomgaUserId("u1")

    private class Media(var media: OfflineMedia) : OfflineMediaRepository {
        override suspend fun lockAgain() = error("unused")
        override suspend fun save(media: OfflineMedia) = error("unused")
        override suspend fun find(id: KomgaBookId) = media
        override suspend fun findAll(ids: List<KomgaBookId>) = listOf(media)
        override suspend fun get(id: KomgaBookId) = media
        override suspend fun delete(id: KomgaBookId) = error("unused")
        override suspend fun delete(bookIds: List<KomgaBookId>) = error("unused")
    }

    private class Saved : OfflineReadProgressRepository {
        val progress = mutableListOf<OfflineReadProgress>()
        override suspend fun save(readProgress: OfflineReadProgress) {
            progress += readProgress
        }

        override suspend fun saveAll(readProgress: List<OfflineReadProgress>) = error("unused")
        override suspend fun find(bookId: KomgaBookId, userId: KomgaUserId) = error("unused")
        override suspend fun findAllByBookIdsAndUserId(bookIds: List<KomgaBookId>, userId: KomgaUserId) =
            error("unused")

        override suspend fun findAllModifiedAfter(
            timestamp: Instant,
            userId: KomgaUserId,
            serverId: OfflineMediaServerId,
        ) = error("unused")

        override suspend fun findAllByServer(userId: KomgaUserId, serverId: OfflineMediaServerId) = error("unused")
        override suspend fun deleteByUserId(userId: KomgaUserId) = error("unused")
        override suspend fun deleteByBookIdsAndUserId(bookIds: List<KomgaBookId>, userId: KomgaUserId) =
            error("unused")

        override suspend fun deleteBySeriesIds(seriesIds: List<KomgaSeriesId>) = error("unused")
        override suspend fun deleteByBookIds(bookIds: List<KomgaBookId>) = error("unused")
        override suspend fun delete(bookId: KomgaBookId, userId: KomgaUserId) = error("unused")
        override suspend fun deleteAllBy(bookId: KomgaBookId) = error("unused")
    }

    private val noTransaction = object : TransactionTemplate {
        override suspend fun <T> execute(statement: suspend () -> T): T = statement()
    }

    private fun media(profile: MediaProfile, pageCount: Int, extension: MediaExtensionEpub? = null) = OfflineMedia(
        bookId = bookId,
        status = KomgaMediaStatus.READY,
        mediaType = null,
        mediaProfile = profile,
        comment = "",
        epubDivinaCompatible = false,
        pageCount = pageCount,
        pages = emptyList(),
        extension = extension,
    )

    /** A two-chapter EPUB: chapter 1 long enough for three positions. */
    private val epub: MediaExtensionEpub = run {
        val files = mapOf(
            "META-INF/container.xml" to """<?xml version="1.0"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles><rootfile full-path="content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                </container>""",
            "content.opf" to """<?xml version="1.0"?>
                <package version="3.0" xmlns="http://www.idpf.org/2007/opf">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>T</dc:title></metadata>
                  <manifest>
                    <item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="c2" href="c2.xhtml" media-type="application/xhtml+xml"/>
                  </manifest>
                  <spine><itemref idref="c1"/><itemref idref="c2"/></spine>
                </package>""",
            "c1.xhtml" to "x".repeat(2500),
            "c2.xhtml" to "y".repeat(10),
        )
        LocalEpubMap.build(bookId, files.map { (name, text) -> ArchiveEntry(name, text.length.toLong()) }) {
            files[it]?.encodeToByteArray()
        }
    }
    private val chapter1 = epub.positions.filter { it.href == "c1.xhtml" }

    private fun save(media: OfflineMedia, locator: R2Locator): Saved {
        val saved = Saved()
        val action = ProgressMarkProgressionAction(Media(media), saved, noTransaction, MutableSharedFlow<KomgaEvent>())
        val progression = R2Progression(
            modified = Clock.System.now(),
            device = R2Device("d", "test"),
            locator = locator,
        )
        runBlocking { action.run(bookId, userId, progression) }
        return saved
    }

    private fun at(href: String, progression: Float? = null, position: Int? = null) = R2Locator(
        href = href,
        type = "application/xhtml+xml",
        locations = R2Location(progression = progression, position = position),
    )

    @Test
    fun aComicPageIsSavedAndTheLastPageFinishesTheBook() {
        val page3 = save(media(MediaProfile.DIVINA, 10), at("p", position = 3)).progress.single()
        assertEquals(3, page3.page)
        assertFalse(page3.completed)
        assertTrue(save(media(MediaProfile.DIVINA, 10), at("p", position = 10)).progress.single().completed)
    }

    @Test
    fun aComicPageOutsideTheBookIsRefused() {
        assertFailsWith<IllegalStateException> { save(media(MediaProfile.DIVINA, 10), at("p", position = 11)) }
        assertFailsWith<IllegalStateException> { save(media(MediaProfile.DIVINA, 10), at("p")) }
    }

    @Test
    fun anEpubPointBetweenTwoPositionsTakesTheOneBefore() {
        assertTrue(chapter1.size >= 3, "the test book needs three positions in chapter 1, has ${chapter1.size}")
        val first = chapter1[0].locations!!
        val second = chapter1[1].locations!!
        val between = (first.progression!! + second.progression!!) / 2

        val saved = save(media(MediaProfile.EPUB, 3, epub), at("c1.xhtml", progression = between)).progress.single()

        assertEquals(first.totalProgression, saved.locator?.locations?.totalProgression)
        assertEquals(between, saved.locator?.locations?.progression)
    }

    @Test
    fun anExactEpubPositionIsUsedAsIs() {
        val second = chapter1[1].locations!!
        val saved = save(media(MediaProfile.EPUB, 3, epub), at("c1.xhtml", progression = second.progression))
            .progress.single()
        assertEquals(second.totalProgression, saved.locator?.locations?.totalProgression)
    }

    @Test
    fun aPositionWithoutLocationDataNoLongerCrashesTheSave() {
        // before: it.locations!! threw a NullPointerException for such a position
        val withGap = epub.copy(positions = listOf(chapter1[0].copy(locations = null)) + epub.positions)
        val between = (chapter1[0].locations!!.progression!! + chapter1[1].locations!!.progression!!) / 2

        val saved = save(media(MediaProfile.EPUB, 3, withGap), at("c1.xhtml", progression = between))

        assertEquals(1, saved.progress.size)
    }

    @Test
    fun anEpubPointPastTheLastPositionIsRefusedAsOnKomga() {
        val last = chapter1.last().locations!!.progression!!
        assertFailsWith<IllegalArgumentException> {
            save(media(MediaProfile.EPUB, 3, epub), at("c1.xhtml", progression = (last + 1f) / 2))
        }
    }

    @Test
    fun anEpubOnlyInTheKomgaCopyKeepsTheReadersOwnPoint() {
        // 20 Dec: no positions without a download; it failed at every change ("Epub extension not found")
        val point = R2Locator(
            href = "c1.xhtml",
            type = "application/xhtml+xml",
            locations = R2Location(progression = 0.5f, totalProgression = 0.4f),
        )
        val saved = save(media(MediaProfile.EPUB, 100), point).progress.single()

        assertEquals(point, saved.locator)
        assertEquals(40, saved.page)
        assertFalse(saved.completed)
    }
}

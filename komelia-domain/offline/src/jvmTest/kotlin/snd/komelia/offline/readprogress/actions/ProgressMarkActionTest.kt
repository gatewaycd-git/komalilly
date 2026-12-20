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
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.user.KomgaUserId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * A page read online kept on the device too (20 Dec): a comic EPUB only in the Komga copy has no positions, and its
 * page failed to be kept at every turn ("Couldn't keep the device's progress ... in step").
 */
class ProgressMarkActionTest {
    private val bookId = KomgaBookId("b1")
    private val userId = KomgaUserId("u1")

    private class Media(val media: OfflineMedia) : OfflineMediaRepository {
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

    private fun comicEpub(pageCount: Int, extension: MediaExtensionEpub?) = OfflineMedia(
        bookId = bookId,
        status = KomgaMediaStatus.READY,
        mediaType = null,
        mediaProfile = MediaProfile.EPUB,
        comment = "",
        epubDivinaCompatible = true,
        pageCount = pageCount,
        pages = emptyList(),
        extension = extension,
    )

    private fun mark(media: OfflineMedia, page: Int): OfflineReadProgress? {
        val saved = Saved()
        runBlocking {
            val action = ProgressMarkAction(Media(media), saved, noTransaction, MutableSharedFlow<KomgaEvent>())
            action.run(bookId, userId, page)
        }
        return saved.progress.singleOrNull()
    }

    /** A comic EPUB of three pages, one picture page each, as a download has it. */
    private val downloaded: MediaExtensionEpub = run {
        val page = { n: Int ->
            """<?xml version="1.0"?>
                <html xmlns="http://www.w3.org/1999/xhtml"><body><img src="$n.jpg"/></body></html>"""
        }
        val files = mapOf(
            "META-INF/container.xml" to """<?xml version="1.0"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles><rootfile full-path="content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                </container>""",
            "content.opf" to """<?xml version="1.0"?>
                <package version="3.0" xmlns="http://www.idpf.org/2007/opf">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>T</dc:title></metadata>
                  <manifest>
                    <item id="p1" href="p1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="p2" href="p2.xhtml" media-type="application/xhtml+xml"/>
                    <item id="p3" href="p3.xhtml" media-type="application/xhtml+xml"/>
                  </manifest>
                  <spine><itemref idref="p1"/><itemref idref="p2"/><itemref idref="p3"/></spine>
                </package>""",
        ) + (1..3).associate { "p$it.xhtml" to page(it) }
        LocalEpubMap.build(bookId, files.map { (name, text) -> ArchiveEntry(name, text.length.toLong()) }) {
            files[it]?.encodeToByteArray()
        }
    }

    @Test
    fun aComicEpubWithoutPositionsKeepsItsPage() {
        val kept = mark(comicEpub(45, extension = null), 5)

        assertEquals(5, kept?.page)
        assertFalse(kept!!.completed)
        assertNull(kept.locator)
    }

    @Test
    fun itsLastPageFinishesIt() {
        assertTrue(mark(comicEpub(45, extension = null), 45)!!.completed)
    }

    @Test
    fun aDownloadedComicEpubKeepsThePagesPosition() {
        assertEquals(3, downloaded.positions.size, "the test book needs a position per page")
        assertEquals(downloaded.positions[1], mark(comicEpub(3, downloaded), 2)?.locator)
    }

    @Test
    fun aPageOutsideTheBookIsStillRefused() {
        assertFailsWith<IllegalArgumentException> { mark(comicEpub(45, extension = null), 46) }
    }
}

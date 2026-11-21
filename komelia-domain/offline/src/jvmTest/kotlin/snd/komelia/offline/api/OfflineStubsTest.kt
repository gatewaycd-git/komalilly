// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.api

import kotlinx.coroutines.runBlocking
import snd.komga.client.book.KomgaBookId
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.readlist.KomgaReadListId
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * What offline can't do (read lists and collections aren't kept) must fail like any other error, never with TODO()'s
 * NotImplementedError, which isn't an Exception and crashed the app.
 */
class OfflineStubsTest {
    private val readList = KomgaReadListId("rl")
    private val book = KomgaBookId("b")

    @Test
    fun aReadListHasNoNextOrPreviousBookOffline() = runBlocking {
        val api = OfflineReadListApi()
        assertNull(api.getBookSiblingNext(readList, book))
        assertNull(api.getBookSiblingPrevious(readList, book))
        assertNull(api.getDefaultThumbnail(readList))
    }

    @Test
    fun openingAReadListOrCollectionOfflineIsAnOrdinaryError() = runBlocking {
        assertFailsWith<IllegalStateException> { OfflineReadListApi().getOne(readList) }
        assertFailsWith<IllegalStateException> { OfflineCollectionsApi().getOne(KomgaCollectionId("c")) }
        assertNull(OfflineCollectionsApi().getDefaultThumbnail(KomgaCollectionId("c")))
    }
}

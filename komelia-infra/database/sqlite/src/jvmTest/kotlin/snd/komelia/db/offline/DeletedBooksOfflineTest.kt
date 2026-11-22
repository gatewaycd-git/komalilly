// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.runBlocking
import snd.komga.client.book.KomgaBookId
import snd.komga.client.series.KomgaSeriesId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Offline, series counts leave out the books Komga marks deleted ("Unavailable") just as online: the device's data
 * must find such a book even though it isn't downloaded (its book lists hold only downloaded books, so a series with
 * one unavailable book said "4 of 5 downloaded").
 */
class DeletedBooksOfflineTest {
    private val env = OfflineTestEnvironment()
    private val komga = env.komga
    private val sync = checkNotNull(env.offline.komgaCopySync)

    private val comics = komga.library("lib1", "Comics")
    private val saga = komga.series("ser1", comics, "Saga")

    @AfterTest
    fun cleanup() = env.close()

    @Test
    fun anUnavailableBookThatIsNotDownloadedIsFoundOffline() = runBlocking<Unit> {
        komga.book("b1", saga, 1)
        komga.book("b2", saga, 2).apply { deleted = true }
        val user = env.clients.userClient().getMe()
        sync.syncIfNeeded(user)
        env.repositories.offlineSettingsRepository.putUserId(user.id)

        val offlineBooks = env.offline.komgaApi.bookApi
        val deleted = offlineBooks.getDeletedBooks(listOf(KomgaSeriesId("ser1")))

        assertEquals(listOf(KomgaBookId("b2")), deleted.map { it.id })
    }
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komga.client.book.KomgaBookId
import snd.komga.client.user.KomgaUserId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Upstream #174: a user who may only see some libraries couldn't download ("FOREIGN KEY constraint failed"). Saving
 * the user offline stored their libraries, and a library nothing was downloaded from isn't stored offline.
 */
class RestrictedUserDownloadTest {
    private val env = OfflineTestEnvironment()
    private val komga = env.komga

    private val comics = komga.library("lib1", "Comics")
    private val manga = komga.library("lib2", "Manga")
    private val saga = komga.series("ser1", comics, "Saga")
    private val volume1 = komga.book("b1", saga, 1)

    @AfterTest
    fun cleanup() = env.close()

    @Test
    fun aUserLimitedToSomeLibrariesCanDownload() = runBlocking {
        komga.userLibraries = listOf(comics.id, manga.id)

        val result = env.offline.downloadService.downloadBook(KomgaBookId(volume1.id)).toList().last()

        assertIs<DownloadEvent.BookDownloadCompleted>(result, result.toString())
        // the library that is stored offline is still listed for the user
        val user = env.repositories.userRepository.find(KomgaUserId(FakeKomga.USER_ID))
        assertEquals(setOf(comics.id), user?.sharedLibrariesIds?.map { it.value }?.toSet())
    }
}

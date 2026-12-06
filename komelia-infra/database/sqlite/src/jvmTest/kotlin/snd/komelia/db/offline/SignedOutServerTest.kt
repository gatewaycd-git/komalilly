// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.ServerLibraries
import snd.komelia.offline.server.SignedOutServerException
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komga.client.book.KomgaBookId
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.allOfSeries
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A server logged out of while another stays shown (the user, 5 and 6 Dec): the device forgets all of it but its
 * downloads, which stay listed and readable, and nothing of it is asked of any server.
 */
class SignedOutServerTest : TwoServersTest() {
    private val friendBook2 = friend.book("friend-b2", friendSeries, 2)

    private suspend fun downloadFriendsFirstBookThenLogOut() {
        bothReady()
        val result = env.offline.downloadService.downloadBook(friendBookId).toList().last()
        assertIs<DownloadEvent.BookDownloadCompleted>(result)
        env.offline.savedServers!!.signedOut(friend.url)
        env.eventually("its connection ended") { friend.url !in connections.all.value }
        home.requests.clear()
        friend.requests.clear()
    }

    @Test
    fun itsDownloadsStayInTheListsAndNothingElseOfIt() = runBlocking<Unit> {
        downloadFriendsFirstBookThenLogOut()

        val series = api.seriesApi.getSeriesList(allOfSeries { }, null, null).content.map { it.id.value }
        assertEquals(setOf("home-ser", "friend-ser"), series.toSet())
        val books = api.bookApi.getBookList(allOfBooks { }, pageRequest = KomgaPageRequest(unpaged = true)).content
        assertEquals(setOf("home-b1", "friend-b1"), books.map { it.id.value }.toSet(), "not its second book")
        assertEquals(setOf("home-lib", "friend-lib"), api.libraryApi.getLibraries().map { it.id.value }.toSet())
        assertNull(repos.bookRepository.find(KomgaBookId(friendBook2.id)), "forgotten on the device")
        // the shown server lists its own libraries, as always; nothing of the friend's is asked of anyone
        assertEquals(emptyList(), asked(friend))
        assertEquals(emptyList(), asked(home).filter { "friend" in it })
    }

    @Test
    fun itsDownloadedBookOpensFromTheDevice() = runBlocking<Unit> {
        downloadFriendsFirstBookThenLogOut()

        val book = api.bookApi.getOne(friendBookId)
        val series = api.seriesApi.getOneSeries(friendSeriesId)

        assertEquals("friend-b1", book.id.value)
        assertEquals("friend-ser", series.id.value)
        assertEquals(emptyList(), asked(home) + asked(friend), "neither server is asked about it")
    }

    @Test
    fun nothingOfItGoesToTheServerShown() = runBlocking<Unit> {
        downloadFriendsFirstBookThenLogOut()

        // it used to get the shown server's connection: its series were then asked of the wrong server
        assertNull(connections.ofSeriesOrNull(friendSeriesId))
        assertFailsWith<SignedOutServerException> { connections.ofBook(friendBookId) }
        assertEquals(true, connections.isOtherServerDown(friendBookId), "it can't be had from a server now")
    }

    @Test
    fun itsLibrariesStayItsOwn() = runBlocking<Unit> {
        downloadFriendsFirstBookThenLogOut()
        val all = MutableStateFlow(api.libraryApi.getLibraries())
        val libraries = ServerLibraries(
            allLibraries = all,
            localIds = null,
            owners = env.offline.itemOwners,
            savedServers = env.offline.savedServers!!.all,
            shownUrl = env.serverUrl,
        )

        assertEquals(listOf("home-lib"), libraries.ofShown().map { it.id.value }, "not counted as the shown one's")
        val byServer = libraries.byServer.first()
        assertEquals(listOf("friend-lib"), byServer[friend.url]?.map { it.id.value })
    }

    @Test
    fun offlineModeReadsItsDownloadsToo() = runBlocking<Unit> {
        downloadFriendsFirstBookThenLogOut()
        goOfflineAs("home-user")

        val series = offlineMode().seriesApi.getSeriesList(allOfSeries { }, null, null).content.map { it.id.value }

        assertTrue("friend-ser" in series, "listed: $series")
        assertEquals(emptyList(), asked(home) + asked(friend))
    }
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.server.ServerRemoval
import snd.komelia.offline.sync.model.DownloadEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Removing a server logged out of (the user, 6 Dec): its downloads go with it, or stay as local libraries named after
 * its libraries, in its download folder renamed "<name> (kept)".
 */
class ServerRemovalTest : TwoServersTest() {
    private val removal: ServerRemoval = checkNotNull(env.offline.serverRemoval)

    private suspend fun friendDownloadedThenLoggedOut() {
        bothReady()
        val result = env.offline.downloadService.downloadBook(friendBookId).toList().last()
        assertIs<DownloadEvent.BookDownloadCompleted>(result)
        env.offline.savedServers!!.signedOut(friend.url)
        env.eventually("its connection ended") { friend.url !in connections.all.value }
    }

    private suspend fun friendsId() = assertNotNull(repos.mediaServerRepository.findByUrl(friend.url)).id

    /** The friend's book files (not the app's own .komalilly files, which Keep may add to). */
    private fun friendsFiles() =
        env.downloadedFiles().filter { "Friend Comics" in it && ".komalilly" !in it.split('/') }

    @Test
    fun removingWithItsDownloadsDeletesThem() = runBlocking<Unit> {
        friendDownloadedThenLoggedOut()
        val id = friendsId()
        assertTrue(removal.hasDownloads(id))

        removal.removeWithDownloads(id)

        assertNull(repos.mediaServerRepository.find(id), "the server is gone")
        assertNull(repos.bookRepository.find(friendBookId))
        env.eventually("its files are gone") { runCatching { friendsFiles().isEmpty() }.getOrDefault(false) }
    }

    @Test
    fun keepingItsDownloadsMakesLocalLibrariesOfThem() = runBlocking<Unit> {
        friendDownloadedThenLoggedOut()
        val id = friendsId()
        val before = friendsFiles()

        val kept = removal.removeKeepingDownloads(id)

        assertEquals(1, kept.libraries)
        assertNull(repos.mediaServerRepository.find(id), "the server is gone")
        assertNull(repos.bookRepository.find(friendBookId), "no longer a download")
        val host = friend.url.substringAfter("://").substringBefore(':')
        val after = friendsFiles()
        assertEquals(before.size, after.size, "every file stays: $before -> $after")
        assertTrue(after.all { it.startsWith("$host (kept)/") }, "in the renamed folder: $after")
        val libraries = env.offline.localLibraries!!
        // one folder of libraries with the server's name, as when the server's folder is picked in Add
        env.eventually("its library is found") { libraries.overview().isNotEmpty() }
        val group = libraries.groupOverview().single()
        assertTrue(group.place.endsWith("$host (kept)"), "the kept folder itself: ${group.place}")
        val local = group.libraries.single()
        assertEquals("Friend Comics", local.name, "named after its Komga library")
        env.eventually("its book is found by the scan") {
            repos.bookRepository.findAllIdsByLibraryId(local.libraryId).isNotEmpty()
        }
    }

    @Test
    fun aSecondKeptFolderGetsANumber() = runBlocking<Unit> {
        friendDownloadedThenLoggedOut()
        val host = friend.url.substringAfter("://").substringBefore(':')
        java.io.File(env.downloads, "$host (kept)").mkdirs()

        removal.removeKeepingDownloads(friendsId())

        assertTrue(friendsFiles().all { it.startsWith("$host (kept 2)/") }, "${friendsFiles()}")
    }

    @Test
    fun aServerSignedInToIsntRemoved() = runBlocking<Unit> {
        bothReady()
        val id = friendsId()

        assertFailsWith<IllegalStateException> { removal.removeWithDownloads(id) }
        assertFailsWith<IllegalStateException> { removal.removeKeepingDownloads(id) }
        assertNotNull(repos.mediaServerRepository.find(id))
    }

    @Test
    fun withNothingDownloadedThereIsNothingToKeep() = runBlocking<Unit> {
        bothReady()
        env.offline.savedServers!!.signedOut(friend.url)
        val id = friendsId()
        assertFalse(removal.hasDownloads(id))

        val kept = removal.removeKeepingDownloads(id)

        assertEquals(0, kept.libraries)
        assertNull(repos.mediaServerRepository.find(id))
    }
}

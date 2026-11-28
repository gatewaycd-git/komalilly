// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.local.LocalLibraries.AddResult
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komelia.offline.user.model.OfflineUser
import snd.komga.client.user.KomgaUserId
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Several servers, step 1, in the real offline database (migration V15): names, colours and kept sign-ins, and that
 * the saves downloads and scans make all the time never undo them.
 */
class NamesAndColoursTest {
    private val env = OfflineTestEnvironment()
    private val repos = env.repositories
    private val servers = env.offline.savedServers!!
    private val local = env.offline.localLibraries!!
    private val temp: File = createTempDirectory("komalilly-looks").toFile()

    @AfterTest
    fun cleanup() {
        env.close()
        temp.deleteRecursively()
    }

    private fun cbz(file: File) {
        file.parentFile.mkdirs()
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("1.png"))
            zip.write("page".toByteArray())
            zip.closeEntry()
        }
    }

    @Test
    fun aSignInIsKeptAndTheNameSurvivesTheSaveADownloadMakes() = runBlocking {
        val server = servers.signedIn("https://comics.example.net", "reader@example.net")
        assertNull(server.name)
        assertTrue(server.signedIn)
        assertEquals("reader@example.net", server.username)
        assertNotNull(server.lastUsedDate)

        servers.setLook(server.id, "Peony", 0xFFE29AAB)
        // what a download does with the server it belongs to: saves its id and address
        repos.mediaServerRepository.save(OfflineMediaServer(id = server.id, url = server.url))

        val saved = assertNotNull(repos.mediaServerRepository.find(server.id))
        assertEquals("Peony", saved.name)
        assertEquals(0xFFE29AAB, saved.colour)
        assertTrue(saved.signedIn)
        assertEquals("reader@example.net", saved.username)
    }

    @Test
    fun signingInAgainUsesTheSameServerAndKeepsItsName() = runBlocking {
        val first = servers.signedIn("https://comics.example.net", "reader@example.net")
        servers.setLook(first.id, "Peony", 0xFFE29AAB)
        val again = servers.signedIn("https://comics.example.net", null)
        assertEquals(first.id, again.id)
        assertEquals("Peony", again.name)
        assertEquals("reader@example.net", again.username) // an API key sign-in has no username: the last one stays
    }

    @Test
    fun loggingOutForgetsTheSignInButNotTheName() = runBlocking {
        val server = servers.signedIn("https://comics.example.net", "reader@example.net")
        servers.setLook(server.id, "Peony", null)
        servers.signedOut("https://comics.example.net")
        val saved = assertNotNull(repos.mediaServerRepository.find(server.id))
        assertFalse(saved.signedIn)
        assertEquals("Peony", saved.name)
    }

    @Test
    fun theListLeavesOutThisDeviceAndPutsTheServerUsedLastFirst() = runBlocking {
        servers.signedIn("https://first.example.net", "a@example.net")
        servers.signedIn("https://second.example.net", "b@example.net")
        val urls = servers.all.value.map { it.url }
        assertEquals(listOf("https://second.example.net", "https://first.example.net"), urls)
        assertTrue(servers.all.value.none { LocalDevice.isLocal(it.id) })
    }

    @Test
    fun aBlankNameMeansNoneChosen() = runBlocking {
        val server = servers.signedIn("https://comics.example.net", "reader@example.net")
        servers.setLook(server.id, "   ", 0xFF9CC79A)
        val saved = assertNotNull(repos.mediaServerRepository.find(server.id))
        assertNull(saved.name)
        assertEquals(0xFF9CC79A, saved.colour)
    }

    /**
     * Switching to a server that doesn't answer goes offline as that server's account: its libraries must be listed
     * at once, not the server before's (the account and its server reached the library list a moment late).
     */
    @Test
    fun goingOfflineAsAnotherServersAccountListsThatServersLibraries() = runBlocking {
        env.offline.startupScan?.join()
        val home = servers.signedIn("https://home.example.net", "a@example.net")
        val other = servers.signedIn("https://other.example.net", "b@example.net")
        fun user(id: String, server: OfflineMediaServerId) = OfflineUser(
            id = KomgaUserId(id), serverId = server, email = "$id@example.net", roles = emptySet(),
            sharedAllLibraries = true, sharedLibrariesIds = emptySet(), labelsAllow = emptySet(),
            labelsExclude = emptySet(), ageRestriction = null,
        )
        repos.userRepository.save(user("home-user", home.id))
        repos.userRepository.save(user("other-user", other.id))
        repos.libraryRepository.save(LocalDevice.newLibrary("Home Comics", "/nowhere/a").copy(mediaServerId = home.id))
        repos.libraryRepository.save(
            LocalDevice.newLibrary("Other Comics", "/nowhere/b").copy(mediaServerId = other.id)
        )
        val libraryApi = env.offline.komgaApi.libraryApi

        repos.offlineSettingsRepository.putUserId(KomgaUserId("home-user"))
        assertTrue("Home Comics" in libraryApi.getLibraries().map { it.name })
        repeat(20) {
            repos.offlineSettingsRepository.putUserId(KomgaUserId("other-user"))
            val names = libraryApi.getLibraries().map { it.name }
            assertTrue("Other Comics" in names && "Home Comics" !in names, names.toString())
            repos.offlineSettingsRepository.putUserId(KomgaUserId("home-user"))
            val back = libraryApi.getLibraries().map { it.name }
            assertTrue("Home Comics" in back && "Other Comics" !in back, back.toString())
        }
    }

    /**
     * Online, "All libraries" reads the Komga copy as the account signed in now: after switching servers, never as the
     * account last used offline (another server's), and never every server's libraries.
     */
    @Test
    fun theKomgaCopyIsReadAsTheAccountSignedIn() = runBlocking {
        env.offline.startupScan?.join()
        val home = servers.signedIn("https://home.example.net", "a@example.net")
        val other = servers.signedIn("https://other.example.net", "b@example.net")
        fun user(id: String, server: OfflineMediaServerId) = OfflineUser(
            id = KomgaUserId(id), serverId = server, email = "$id@example.net", roles = emptySet(),
            sharedAllLibraries = true, sharedLibrariesIds = emptySet(), labelsAllow = emptySet(),
            labelsExclude = emptySet(), ageRestriction = null,
        )
        repos.userRepository.save(user("home-user", home.id))
        repos.userRepository.save(user("other-user", other.id))
        repos.libraryRepository.save(LocalDevice.newLibrary("Home Comics", "/nowhere/a").copy(mediaServerId = home.id))
        repos.libraryRepository.save(
            LocalDevice.newLibrary("Other Comics", "/nowhere/b").copy(mediaServerId = other.id)
        )
        // last used offline: the other server's account
        repos.offlineSettingsRepository.putUserId(KomgaUserId("other-user"))
        val copy = env.offline.copyKomgaApi!!.libraryApi

        signInAs("home-user")
        val names = copy.getLibraries().map { it.name }
        assertTrue("Home Comics" in names && "Other Comics" !in names, names.toString())

        // an account the device's data doesn't know yet: only this device's libraries
        signInAs("new-user")
        val unknown = copy.getLibraries().map { it.name }
        assertTrue("Home Comics" !in unknown && "Other Comics" !in unknown, unknown.toString())
    }

    private suspend fun signInAs(id: String) {
        env.onlineUser.value = komgaUser(id)
        env.eventually("signed in as $id") { env.signIn.value?.user?.id == KomgaUserId(id) }
    }

    private fun komgaUser(id: String) = snd.komga.client.user.KomgaUser(
        id = KomgaUserId(id), email = "$id@example.net", roles = emptySet(), sharedAllLibraries = true,
        sharedLibrariesIds = emptySet(), labelsAllow = emptySet(), labelsExclude = emptySet(), ageRestriction = null,
    )

    @Test
    fun aLocalLibrarysColourSurvivesItsScans() = runBlocking {
        env.offline.startupScan?.join()
        val folder = temp.resolve("Comics")
        cbz(folder.resolve("Bone/Bone 01.cbz"))
        val id = assertIs<AddResult.Added>(local.add(PlatformFile(folder), "Comics")).libraryId
        local.setLook(id, "Foxglove", 0xFFC39AD6)
        local.rescan(id).join()
        local.rescan(id).join()

        assertEquals(0xFFC39AD6, repos.localLibraryRepository.find(id)?.colour)
        assertEquals("Foxglove", repos.libraryRepository.get(id).name)
        val look = assertNotNull(local.looks.value[id])
        assertEquals("Foxglove", look.ownerName)
        assertEquals(0xFFC39AD6, look.ownerColour)
        assertFalse(look.inFolder)
    }

    @Test
    fun aFolderOfLibrariesIsMarkedByItsOwnNameAndColour() = runBlocking {
        env.offline.startupScan?.join()
        val shelf = temp.resolve("Shelf")
        cbz(shelf.resolve("Comics/Bone/Bone 01.cbz"))
        cbz(shelf.resolve("Manga/Akira/Akira 01.cbz"))
        val groupId = assertIs<AddResult.GroupAdded>(local.addGroup(PlatformFile(shelf))).groupId
        local.rescanGroup(groupId).join()
        local.setGroupLook(groupId, "Wisteria", 0xFF9C95DC)
        local.rescanGroup(groupId).join()

        val members = repos.localLibraryRepository.findAll().filter { it.groupId == groupId }
        assertEquals(2, members.size)
        members.forEach { member ->
            val look = assertNotNull(local.looks.value[member.libraryId])
            assertEquals("Wisteria", look.ownerName)
            assertEquals(0xFF9C95DC, look.ownerColour)
            assertTrue(look.inFolder)
        }
        val group = local.groupOverview().single()
        assertEquals("Wisteria", group.name)
        assertTrue(group.named)
        // the libraries inside keep their folder names
        assertEquals(setOf("Comics", "Manga"), group.libraries.map { it.name }.toSet())
    }

    @Test
    fun aFolderOfLibrariesWithNoNameShowsTheFoldersOwn() = runBlocking {
        env.offline.startupScan?.join()
        val shelf = temp.resolve("Shelf")
        cbz(shelf.resolve("Comics/Bone/Bone 01.cbz"))
        val groupId = assertIs<AddResult.GroupAdded>(local.addGroup(PlatformFile(shelf))).groupId
        local.rescanGroup(groupId).join()
        local.setGroupLook(groupId, "", null)
        val group = local.groupOverview().single()
        assertEquals("Shelf", group.name)
        assertFalse(group.named)
    }
}

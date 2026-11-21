// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.user.model

import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komga.client.user.KomgaUserId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ServerAccountTest {
    private val home = OfflineMediaServerId("home")
    private val other = OfflineMediaServerId("other")

    private fun account(id: String, email: String, server: OfflineMediaServerId) = OfflineUser(
        id = KomgaUserId(id),
        serverId = server,
        email = email,
        roles = emptySet(),
        sharedAllLibraries = true,
        sharedLibrariesIds = emptySet(),
        labelsAllow = emptySet(),
        labelsExclude = emptySet(),
        ageRestriction = null,
    )

    private val elsewhere = account("x", "bea@example.com", other)
    private val first = account("a", "al@example.com", home)
    private val second = account("b", "bea@example.com", home)
    private val accounts = listOf(elsewhere, first, second)

    @Test
    fun theSignedInAccountWinsOverTheFirstStored() {
        assertEquals(second, accounts.accountOf(home, id = KomgaUserId("b")))
    }

    @Test
    fun theEmailTypedAtSignInIsUsedWithoutAnId() {
        assertEquals(second, accounts.accountOf(home, email = " Bea@Example.com"))
    }

    @Test
    fun anotherServersAccountIsNeverPicked() {
        assertEquals(first, accounts.accountOf(home, id = KomgaUserId("x")))
        assertNull(listOf(elsewhere).accountOf(home))
    }

    @Test
    fun withNothingToGoOnTheFirstStoredIsUsed() {
        assertEquals(first, accounts.accountOf(home))
    }
}

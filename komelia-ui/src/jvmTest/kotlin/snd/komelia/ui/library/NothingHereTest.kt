// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import snd.komelia.offline.server.ServerConnection.Trouble
import snd.komga.client.library.KomgaLibraryId
import kotlin.test.Test
import kotlin.test.assertEquals

/** Libraries are greyed only while their own server isn't answering and nothing of theirs is on the device. */
class NothingHereTest {
    private fun id(name: String) = KomgaLibraryId(name)
    private val servers = mapOf(id("a1") to "http://a", id("a2") to "http://a", id("b1") to "http://b")

    private fun greyed(trouble: Trouble?, downloads: Set<String> = emptySet()) = librariesWithNothingHere(
        servers, listOfNotNull(trouble?.let { "http://a" to it }).toMap(), downloads.map { id(it) }.toSet(),
    ).map { it.value }.toSet()

    @Test
    fun `a server that isn't answering`() {
        assertEquals(setOf("a1", "a2"), greyed(Trouble.NOT_ANSWERING))
        assertEquals(setOf("a2"), greyed(Trouble.NOT_ANSWERING, downloads = setOf("a1")))
    }

    @Test
    fun `nothing greyed otherwise`() {
        assertEquals(emptySet(), greyed(null))
        assertEquals(emptySet(), greyed(Trouble.SIGN_IN_AGAIN))
        assertEquals(emptySet(), greyed(Trouble.GETTING_ITS_LIST))
    }
}

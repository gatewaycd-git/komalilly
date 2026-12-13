// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import kotlinx.coroutines.runBlocking
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals

class ArchivePasswordsTest {
    private var kept: String? = null
    private fun passwords() = ArchivePasswords(read = { kept }, write = { kept = it })

    @Test
    fun theyAreThereAfterTheNextStartTheLastOneFirst() = runBlocking {
        val before = passwords()
        for (word in listOf("lily", "rose \"1\"", "lily")) before.remember(word)
        val after = passwords().apply { load() }
        assertEquals(listOf("lily", "rose \"1\""), after.known)
    }

    /** The second is remembered though nothing was loaded before: what was kept mustn't get lost by it. */
    @Test
    fun rememberingOneKeepsTheOthers() = runBlocking {
        passwords().remember("lily")
        passwords().remember("rose")
        assertEquals(listOf("rose", "lily"), passwords().apply { load() }.known)
    }

    @Test
    fun withNowhereToKeepThemTheyLastUntilTheAppIsClosed() = runBlocking {
        val broken = ArchivePasswords(read = { throw IOException() }, write = { throw IOException() })
        broken.load()
        broken.remember("lily")
        assertEquals(listOf("lily"), broken.known)
        kept = "not a list"
        assertEquals(emptyList(), passwords().apply { load() }.known)
    }
}

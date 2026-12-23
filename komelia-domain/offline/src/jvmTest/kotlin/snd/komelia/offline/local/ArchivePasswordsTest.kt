// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import kotlinx.coroutines.runBlocking
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ArchivePasswordsTest {
    private var kept: String? = null
    private fun passwords() = ArchivePasswords(read = { kept }, write = { kept = it }, forget = { kept = null })

    @Test
    fun theyAreThereAfterTheNextStartTheLastOneFirst() = runBlocking {
        val before = passwords()
        for (word in listOf("lily", "rose \"1\"", "lily")) before.remember(word, keep = true)
        val after = passwords().apply { load() }
        assertEquals(listOf("lily", "rose \"1\""), after.known)
    }

    /** The second is remembered though nothing was loaded before: what was kept mustn't get lost by it. */
    @Test
    fun rememberingOneKeepsTheOthers() = runBlocking {
        passwords().remember("lily", keep = true)
        passwords().remember("rose", keep = true)
        assertEquals(listOf("rose", "lily"), passwords().apply { load() }.known)
    }

    @Test
    fun oneThatIsNotToBeKeptLastsUntilTheAppIsClosed() = runBlocking {
        val now = passwords()
        now.remember("rose", keep = true)
        now.remember("lily", keep = false)
        now.remember("rose", keep = false) // typed again without the tick: it was agreed to before
        assertEquals(listOf("rose", "lily"), now.known)
        assertEquals(listOf("rose"), now.kept)
        assertEquals(listOf("rose"), passwords().apply { load() }.known)
    }

    @Test
    fun forgottenTheyStayForgotten() = runBlocking {
        passwords().remember("lily", keep = true)
        val now = passwords().apply { forgetAll() } // not loaded before: what was kept mustn't come back
        now.load()
        assertEquals(emptyList(), now.known)
        assertEquals(emptyList(), passwords().apply { load() }.known)

        val broken = ArchivePasswords(read = { "[\"lily\"]" }, forget = { throw IOException() })
        broken.load()
        assertFailsWith<IOException> { broken.forgetAll() }
        assertEquals(listOf("lily"), broken.known, "still there, as was said")
    }

    @Test
    fun withNowhereToKeepThemTheyLastUntilTheAppIsClosed() = runBlocking {
        val broken = ArchivePasswords(read = { throw IOException() }, write = { throw IOException() })
        broken.load()
        broken.remember("lily", keep = true)
        assertEquals(listOf("lily"), broken.known)
        kept = "not a list"
        assertEquals(emptyList(), passwords().apply { load() }.known)
    }
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.settings

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class SealedSecretsTest {
    private val kept = mutableMapOf<String, String>()
    private var trouble: Exception? = null

    private val values = object : KeyValues {
        override val keys: Set<String> get() = kept.keys.toSet()
        override fun get(key: String) = kept[key]
        override fun put(key: String, value: String) { kept[key] = value }
        override fun remove(key: String) { kept.remove(key) }
    }

    private val box = object : SecretBox {
        override fun seal(text: String): String {
            trouble?.let { throw it }
            return text.reversed()
        }

        override fun open(sealed: String): String {
            trouble?.let { throw it }
            return sealed.reversed()
        }
    }

    private fun secrets() = SealedSecrets(values, box, isSecret = { it.startsWith("cookie:") })

    @Test
    fun whatIsKeptCantBeReadInTheFile() = runBlocking {
        secrets().set("cookie:home", "lily")

        assertEquals("lily", secrets().get("cookie:home"))
        assertFalse(kept.values.any { "lily" in it })
    }

    @Test
    fun whatAnOlderVersionKeptIsEncryptedAtTheFirstUseOfAny() = runBlocking {
        kept += mapOf("cookie:home" to "lily", "cookie:other" to "rose", "theme" to "dark")

        assertEquals("lily", secrets().get("cookie:home"))

        assertFalse(kept.values.any { "rose" in it || "lily" in it })
        assertEquals("dark", kept["theme"])
        assertEquals("rose", secrets().get("cookie:other"))
    }

    @Test
    fun oneWhoseKeyIsGoneIsForgotten() = runBlocking {
        secrets().set("cookie:home", "lily")

        trouble = LostKeyException()
        assertNull(secrets().get("cookie:home"))
        assertEquals(emptySet(), kept.keys)

        trouble = null
        secrets().set("cookie:home", "rose")
        assertEquals("rose", secrets().get("cookie:home"))
    }

    @Test
    fun oneThatCantBeReadJustNowIsThereAgainLater() = runBlocking {
        secrets().set("cookie:home", "lily")

        trouble = IllegalStateException("busy")
        assertNull(secrets().get("cookie:home"))

        trouble = null
        assertEquals("lily", secrets().get("cookie:home"))
    }

    @Test
    fun oneThatCantBeEncryptedIsNeverWrittenDown() = runBlocking {
        kept["cookie:other"] = "rose"
        trouble = IllegalStateException("no keystore")
        val now = secrets()
        now.set("cookie:home", "lily")

        assertEquals("lily", now.get("cookie:home"))
        assertEquals("rose", now.get("cookie:other"))
        assertEquals(emptyMap(), kept)
        assertNull(secrets().get("cookie:home"))
        now.remove("cookie:home")
        assertNull(now.get("cookie:home"))
    }
}

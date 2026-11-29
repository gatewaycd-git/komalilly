// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.settings

import kotlin.test.Test
import kotlin.test.assertEquals

/** The sign-ins are carried over from the name the original Komelia keeps its own under. */
class CopyKomeliaSignInsTest {
    private val kept = mutableMapOf<Pair<String, String>, String>()

    private fun copy(vararg urls: String) = copyKomeliaSignIns(
        urls.toList(),
        read = { service, account -> kept[service to account] },
        write = { service, account, password -> kept[service to account] = password },
    )

    @Test
    fun `sign-ins and the ComicVine key are copied, the old ones stay`() {
        kept["komelia" to "http://one:25600/"] = "cookie one"
        kept["komelia" to "secret:find-details.comicvine-key"] = "key"
        kept["komelia" to "http://not-in-the-app"] = "other"
        copy("http://one:25600", "http://two:25600")
        assertEquals("cookie one", kept["komalilly" to "http://one:25600/"])
        assertEquals("key", kept["komalilly" to "secret:find-details.comicvine-key"])
        assertEquals(null, kept["komalilly" to "http://not-in-the-app"])
        assertEquals("cookie one", kept["komelia" to "http://one:25600/"])
    }

    @Test
    fun `a newer sign-in isn't replaced`() {
        kept["komelia" to "http://one"] = "old"
        kept["komalilly" to "http://one"] = "new"
        copy("http://one")
        assertEquals("new", kept["komalilly" to "http://one"])
    }

    @Test
    fun `one that fails doesn't stop the others`() {
        val written = mutableListOf<String>()
        copyKomeliaSignIns(
            listOf("http://broken", "http://fine"),
            read = { service, account ->
                if (service == "komalilly") null
                else if (account.startsWith("http://broken")) error("the credential service said no")
                else account.takeIf { it == "http://fine" }
            },
            write = { _, account, _ -> written += account },
        )
        assertEquals(listOf("http://fine"), written)
    }
}

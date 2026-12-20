// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.updates

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** The version the app shows (Settings > Advanced, the fault log) is the one in gradle/libs.versions.toml. */
class AppVersionTest {

    @Test
    fun shownVersionIsTheCatalogueVersion() {
        // tests run in the module folder, komelia-domain/core
        val catalogue = File("../../gradle/libs.versions.toml").readText()
        val line = Regex("""^app-version\s*=\s*"([^"]+)"""", RegexOption.MULTILINE)
        val version = line.find(catalogue)?.groupValues?.get(1)
        assertEquals(version, AppVersion.current.toString())
    }
}

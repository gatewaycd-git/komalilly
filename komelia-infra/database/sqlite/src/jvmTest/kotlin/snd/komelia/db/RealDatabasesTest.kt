// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import kotlinx.coroutines.runBlocking
import snd.komelia.db.offline.ExposedLocalLibraryRepository
import snd.komelia.db.offline.ExposedOfflineMediaServerRepository
import snd.komelia.db.offline.ExposedOfflineSettingsRepository
import snd.komelia.db.offline.ExposedOfflineUserRepository
import snd.komelia.db.settings.ExposedSettingsRepository
import java.io.File
import java.sql.DriverManager
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * fork (19 Dec, the user: upgrades first): databases the app really wrote, kept as they were (but for covers, made one
 * byte), in src/jvmTest/resources/db-fixtures/<date>-<device>. Each is opened the way the app opens it on start, so
 * every migration added later runs on real rows; nothing may be lost, and what the app reads first must still read.
 * Add one at each release: copy komelia.sqlite and offline.sqlite from a test device (never anyone's own).
 */
class RealDatabasesTest {
    private val temp: File = createTempDirectory("komalilly-real-db-test").toFile()

    @AfterTest
    fun cleanup() {
        temp.deleteRecursively()
        temp.deleteOnExit()
    }

    private val fixtures: List<File> =
        File("src/jvmTest/resources/db-fixtures").listFiles().orEmpty().filter { it.isDirectory }.sortedBy { it.name }

    private fun counts(file: File): Map<String, Int> =
        DriverManager.getConnection("jdbc:sqlite:${file.path}").use { c ->
        val tables = c.createStatement().use { s ->
            s.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'")
                .use { r -> buildList { while (r.next()) add(r.getString(1)) } }
        }
        tables.associateWith { t ->
            c.createStatement().use { s ->
                s.executeQuery("SELECT count(*) FROM \"$t\"").use { it.next(); it.getInt(1) }
            }
        }
    }

    @Test
    fun thereAreRealDatabasesToOpen() = assertTrue(fixtures.isNotEmpty(), "run from the module directory")

    @Test
    fun everyRealDatabaseOpensWithAllItsRowsAndReads() = runBlocking {
        val problems = mutableListOf<String>()
        for (fixture in fixtures) {
            val folder = File(temp, fixture.name)
            fixture.copyRecursively(folder)
            val before = listOf("komelia.sqlite", "offline.sqlite").associateWith { counts(File(folder, it)) }

            val database = runCatching { KomeliaDatabase(folder.path) }.getOrElse {
                problems += "${fixture.name}: the app couldn't open it: $it"
                continue
            }
            for ((file, tables) in before) {
                val after = counts(File(folder, file))
                tables.filterKeys { it != "flyway_schema_history" }.forEach { (table, rows) ->
                    val left = after[table]
                    if (left == null || left < rows) {
                        problems += "${fixture.name}/$file: $table had $rows rows, now ${left ?: "gone"}"
                    }
                }
            }
            // what the app reads first on start
            runCatching {
                assertNotNull(ExposedSettingsRepository(database.app).get(), "app settings")
                // none until the offline settings are first changed: the app then starts from its defaults
                ExposedOfflineSettingsRepository(database.offline).get()
                ExposedOfflineMediaServerRepository(database.offline).findAll()
                ExposedOfflineUserRepository(database.offline).findAll()
                ExposedLocalLibraryRepository(database.offline).findAll()
            }.onFailure { problems += "${fixture.name}: couldn't read it as the app does: $it" }
        }
        if (problems.isNotEmpty()) fail(problems.joinToString("\n"))
    }
}

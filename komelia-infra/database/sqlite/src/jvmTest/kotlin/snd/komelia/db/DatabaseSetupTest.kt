// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import snd.komelia.settings.model.DetailsLayout
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import snd.komelia.db.migrations.AppMigrations
import snd.komelia.db.migrations.MigrationResourcesProvider
import snd.komelia.db.migrations.OfflineMigrations
import snd.komelia.db.offline.ExposedOfflineSettingsRepository
import snd.komelia.db.repository.OfflineSettingsRepositoryWrapper
import snd.komelia.db.settings.ExposedSettingsRepository
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The databases a new install gets, and what survives a restart. Migrations are listed by hand in
 * [AppMigrations] and [OfflineMigrations]: a .sql file that isn't listed never runs, so that is checked too.
 */
class DatabaseSetupTest {
    private val temp: File = createTempDirectory("komalilly-db-test").toFile()
    private val downloads = PlatformFile(temp.resolve("downloads"))

    @AfterTest
    fun cleanup() {
        temp.deleteRecursively()
        temp.deleteOnExit()
    }

    private fun migrationFiles(folder: String): List<String> {
        val dir = File("src/commonMain/composeResources/files/migrations/$folder")
        assertTrue(dir.isDirectory, "run from the module directory; no $dir")
        return dir.list().orEmpty().sorted()
    }

    private fun registered(provider: MigrationResourcesProvider): List<String> =
        provider.getResources("V", arrayOf(".sql")).map { it.filename }.sorted()

    /** Opens the databases the way the app does on start, running any pending migrations. */
    private suspend fun openOfflineSettings(): OfflineSettingsRepositoryWrapper {
        val repository = ExposedOfflineSettingsRepository(KomeliaDatabase(temp.path).offline)
        return OfflineSettingsRepositoryWrapper(
            SettingsStateWrapper(
                settings = repository.get() ?: OfflineSettings(downloadDirectory = downloads),
                saveSettings = repository::save,
            )
        )
    }

    @Test
    fun everyAppMigrationFileIsRegistered() {
        assertEquals(migrationFiles("app"), registered(AppMigrations()))
    }

    @Test
    fun everyOfflineMigrationFileIsRegistered() {
        assertEquals(migrationFiles("offline"), registered(OfflineMigrations()))
    }

    @Test
    fun migrationVersionsHaveNoGapsOrDuplicates() {
        for (folder in listOf("app", "offline")) {
            val versions = migrationFiles(folder).map { it.substringAfter('V').substringBefore("__").toInt() }.sorted()
            assertEquals((1..versions.size).toList(), versions, "$folder migrations")
        }
    }

    @Test
    fun newInstallStartsWithTheDocumentedDefaults() = runBlocking {
        val settings = openOfflineSettings()

        assertFalse(settings.getOfflineMode().first())
        assertTrue(settings.getPreferLocalContent().first(), "prefer downloaded copies")
        assertTrue(settings.getAutoOfflineOnStartup().first(), "go offline automatically")
        assertTrue(settings.getWifiOnlyDownloads().first(), "Wi-Fi only downloads")
        assertTrue(settings.getMoveDownloadsOnLocationChange().first(), "move downloads on location change")
        assertFalse(settings.getCheckOutdatedDownloads().first())
        assertFalse(settings.getKeepNextEnabled().first())
        assertEquals(15, settings.getServerUnreachableTimeout().first(), "server unreachable timer")
    }

    @Test
    fun findDetailsStartsOffWithEverySourceOff() = runBlocking {
        // V44 gave the sources a default of all three; V47 takes them off until Find details was turned on
        val settings = ExposedSettingsRepository(KomeliaDatabase(temp.path).app).get() ?: AppSettings()
        assertFalse(settings.findDetailsEnabled)
        assertEquals(emptySet(), settings.findDetailsSources, "Find details sources start switched off")
    }

    @Test
    fun detailsLayoutStartsAsSwipeRowsAndSurvivesARestart() = runBlocking {
        val repository = ExposedSettingsRepository(KomeliaDatabase(temp.path).app)
        val now = repository.get() ?: AppSettings()
        assertEquals(DetailsLayout.SWIPE_ROWS, now.theme.detailsLayout, "details start as swipe rows")
        repository.save(now.copy(theme = now.theme.copy(detailsLayout = DetailsLayout.BAND)))

        val restarted = ExposedSettingsRepository(KomeliaDatabase(temp.path).app).get()

        assertEquals(DetailsLayout.BAND, restarted?.theme?.detailsLayout)
    }

    @Test
    fun chosenFindDetailsSourcesSurviveARestart() = runBlocking {
        val repository = ExposedSettingsRepository(KomeliaDatabase(temp.path).app)
        val now = repository.get() ?: AppSettings()
        repository.save(now.copy(findDetailsEnabled = true, findDetailsSources = setOf("COMICVINE")))

        val restarted = ExposedSettingsRepository(KomeliaDatabase(temp.path).app).get()

        assertEquals(setOf("COMICVINE"), restarted?.findDetailsSources)
    }

    @Test
    fun changedSettingsSurviveARestart() = runBlocking {
        val settings = openOfflineSettings()
        settings.putPreferLocalContent(false)
        settings.putAutoOfflineOnStartup(false)
        settings.putWifiOnlyDownloads(false)
        settings.putMoveDownloadsOnLocationChange(false)
        settings.putCheckOutdatedDownloads(true)
        settings.putKeepNextEnabled(true)
        settings.putKeepNextSeries(mapOf("ser1" to 2))
        settings.putServerUnreachableTimeout(90)
        settings.putOfflineMode(true)
        val newLocation = PlatformFile(temp.resolve("sd-card"))
        settings.putDownloadDirectory(newLocation)

        val restarted = openOfflineSettings()

        assertFalse(restarted.getPreferLocalContent().first(), "prefer downloaded copies was switched back on")
        assertFalse(restarted.getAutoOfflineOnStartup().first())
        assertFalse(restarted.getWifiOnlyDownloads().first())
        assertFalse(restarted.getMoveDownloadsOnLocationChange().first())
        assertTrue(restarted.getCheckOutdatedDownloads().first())
        assertTrue(restarted.getKeepNextEnabled().first())
        assertEquals(mapOf("ser1" to 2), restarted.getKeepNextSeries().first())
        assertEquals(90, restarted.getServerUnreachableTimeout().first())
        assertTrue(restarted.getOfflineMode().first())
        assertEquals(newLocation.file.absolutePath, restarted.getDownloadDirectory().first().file.absolutePath)
    }
}

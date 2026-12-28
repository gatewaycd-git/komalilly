// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import snd.komelia.settings.model.ReaderType
import snd.komelia.db.settings.ExposedImageReaderSettingsRepository
import snd.komelia.settings.model.CornerStyle
import snd.komelia.settings.model.DetailsLayout
import snd.komelia.settings.model.ThemeSettings
import snd.komelia.db.repository.SettingsRepositoryWrapper
import io.github.vinceglb.filekit.path
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.api.OldServerNotice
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
    fun detailsLayoutStartsAsSlimAndSurvivesARestart() = runBlocking {
        val repository = ExposedSettingsRepository(KomeliaDatabase(temp.path).app)
        val now = repository.get() ?: AppSettings()
        assertEquals(DetailsLayout.PILLS, now.theme.detailsLayout, "details start as Slim")
        repository.save(now.copy(theme = now.theme.copy(detailsLayout = DetailsLayout.SWIPE_ROWS)))

        val restarted = ExposedSettingsRepository(KomeliaDatabase(temp.path).app).get()

        assertEquals(DetailsLayout.SWIPE_ROWS, restarted?.theme?.detailsLayout)
    }

    @Test
    fun sidebarStartsOpenAndIsThenAsItWasLeft() = runBlocking {
        val repository = ExposedSettingsRepository(KomeliaDatabase(temp.path).app)
        val settings = SettingsRepositoryWrapper(SettingsStateWrapper(AppSettings(), repository::save))
        assertTrue(settings.getSidebarOpen().first(), "open at first")
        val folded = setOf("server:http://one:25600", "server:http://two:25600", "local")
        settings.putSidebarOpen(false)
        settings.putSidebarFolded(folded)

        val restarted = ExposedSettingsRepository(KomeliaDatabase(temp.path).app).get()!!

        assertFalse(restarted.sidebarOpen)
        assertEquals(folded, restarted.sidebarFolded)
    }

    @Test
    fun gamerModeIsKeptAndGoesWithTheExperimentalFeatures() = runBlocking {
        val repository = ExposedSettingsRepository(KomeliaDatabase(temp.path).app)
        val settings = SettingsRepositoryWrapper(SettingsStateWrapper(AppSettings(), repository::save))
        assertFalse(settings.getGamerMode().first(), "off at first")
        settings.putExperimentalFeatures(true)
        settings.putGamerMode(true)
        assertTrue(ExposedSettingsRepository(KomeliaDatabase(temp.path).app).get()!!.gamerMode)

        settings.putExperimentalFeatures(false)

        assertFalse(ExposedSettingsRepository(KomeliaDatabase(temp.path).app).get()!!.gamerMode)
    }

    /** V57: the update itself, on a database as it was before. */
    @Test
    fun panelsModeStaysOnForWhoeverReadsInIt() = runBlocking {
        val update = File("src/commonMain/composeResources/files/migrations/app/V57__panels_mode.sql").readText()
            .substringAfter("DEFAULT 0;")
        for ((readerType, isOn) in listOf(ReaderType.PANELS to true, ReaderType.PAGED to false)) {
            val database = KomeliaDatabase(temp.path).app
            ExposedSettingsRepository(database).save(AppSettings())
            ExposedImageReaderSettingsRepository(database).save(ImageReaderSettings(readerType = readerType))
            transaction(database) { exec(update) }

            val settings = ExposedSettingsRepository(database).get()!!
            assertEquals(isOn, settings.panelsMode, "$readerType")
            assertEquals(isOn, settings.experimentalFeatures, "the switch can be seen: $readerType")
        }
    }

    @Test
    fun pageTurningIsExplainedOnceAlsoAfterAllSettingsAreReset() = runBlocking {
        val repository = ExposedSettingsRepository(KomeliaDatabase(temp.path).app)
        val settings = SettingsRepositoryWrapper(SettingsStateWrapper(AppSettings(), repository::save))
        assertFalse(settings.getPageTurnHintShown().first())
        assertFalse(settings.getGamerModeHintShown().first())
        settings.putPageTurnHintShown(true)
        settings.putGamerModeHintShown(true)

        settings.resetToDefaults()

        assertTrue(ExposedSettingsRepository(KomeliaDatabase(temp.path).app).get()!!.pageTurnHintShown)
        assertTrue(ExposedSettingsRepository(KomeliaDatabase(temp.path).app).get()!!.gamerModeHintShown)
    }

    @Test
    fun anOldServerIsSaidOnceAlsoAfterARestart() = runBlocking {
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
        suspend fun start(vararg old: String): List<String> {
            val repository = ExposedSettingsRepository(KomeliaDatabase(temp.path).app)
            val settings = SettingsRepositoryWrapper(
                SettingsStateWrapper(repository.get() ?: AppSettings(), repository::save)
            )
            val messages = AppNotifications()
            messages.noticeText = { (it as AppNotifications.Notice.OldServer).name }
            val notice = OldServerNotice(settings, messages, { if ("one" in it) "Poppy" else null }, scope)
            old.forEach { notice.onOldServer(it) }
            kotlinx.coroutines.delay(1_500)
            return messages.getNotifications().first().map { (it as AppNotification.Normal).message }
        }

        val first = start("http://one:25600", "http://one:25600", "http://two:25600")
        assertEquals(2, first.size, first.toString())
        assertTrue("Poppy" in first && "two:25600" in first, first.toString())
        assertEquals(emptyList(), start("http://one:25600", "http://two:25600"))
        assertEquals(1, start("http://one:25600", "http://three:25600").size)
        scope.cancel()
    }

    @Test
    fun turningExperimentalFeaturesOffTurnsEachOfThemOff() = runBlocking {
        val repository = ExposedSettingsRepository(KomeliaDatabase(temp.path).app)
        val settings = SettingsRepositoryWrapper(SettingsStateWrapper(AppSettings(), repository::save))
        assertFalse(settings.getExperimentalFeatures().first(), "off on a new install")
        settings.putExperimentalFeatures(true)
        settings.putShowSearchTab(true)
        settings.putAddLocalLibraryInMenu(true)
        settings.putLibraryButtonHomeOnly(false)
        assertTrue(ExposedSettingsRepository(KomeliaDatabase(temp.path).app).get()!!.experimentalFeatures)

        settings.putExperimentalFeatures(false)

        assertEquals(AppSettings(), ExposedSettingsRepository(KomeliaDatabase(temp.path).app).get())
    }

    @Test
    fun resetAllKeepsTheAccountAndRestoresEverySetting() = runBlocking {
        val repository = ExposedSettingsRepository(KomeliaDatabase(temp.path).app)
        val changed = AppSettings(
            username = "reader@example.org",
            serverUrl = "http://komga.example.org",
            allowPlainHttp = true,
            hiddenLibraries = setOf("hidden"),
            endlessScroll = false,
            findDetailsEnabled = true,
            theme = ThemeSettings(detailsLayout = DetailsLayout.SWIPE_ROWS, corners = CornerStyle.SQUARE),
        )
        val settings = SettingsRepositoryWrapper(SettingsStateWrapper(changed, repository::save))

        settings.resetToDefaults()

        val expected = AppSettings(
            username = "reader@example.org",
            serverUrl = "http://komga.example.org",
            allowPlainHttp = true,
            hiddenLibraries = setOf("hidden"),
        )
        assertEquals(expected, ExposedSettingsRepository(KomeliaDatabase(temp.path).app).get())
    }

    @Test
    fun resetAllKeepsTheDownloadFolderAndOfflineMode() = runBlocking {
        val settings = openOfflineSettings()
        val folder = PlatformFile(temp.resolve("elsewhere"))
        settings.putDownloadDirectory(folder)
        settings.putOfflineMode(true)
        settings.putWifiOnlyDownloads(false)
        settings.putKeepNextSeries(mapOf("series" to 2))

        settings.resetToDefaults()

        val restarted = openOfflineSettings()
        assertEquals(folder.path, restarted.getDownloadDirectory().first().path)
        assertTrue(restarted.getOfflineMode().first())
        assertTrue(restarted.getWifiOnlyDownloads().first())
        assertEquals(emptyMap(), restarted.getKeepNextSeries().first())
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

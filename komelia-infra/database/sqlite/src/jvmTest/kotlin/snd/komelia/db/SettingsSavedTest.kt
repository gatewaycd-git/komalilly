// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import snd.komelia.db.offline.ExposedOfflineSettingsRepository
import snd.komelia.db.offline.ExposedOfflineUserRepository
import snd.komelia.db.repository.EpubReaderSettingsRepositoryWrapper
import snd.komelia.db.repository.KomfSettingsRepositoryWrapper
import snd.komelia.db.repository.OfflineSettingsRepositoryWrapper
import snd.komelia.db.repository.ReaderSettingsRepositoryWrapper
import snd.komelia.db.repository.SettingsRepositoryWrapper
import snd.komelia.db.settings.ExposedEpubReaderSettingsRepository
import snd.komelia.db.settings.ExposedImageReaderSettingsRepository
import snd.komelia.db.settings.ExposedKomfSettingsRepository
import snd.komelia.db.settings.ExposedSettingsRepository
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komelia.offline.user.model.OfflineUser
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.settings.EpubReaderSettingsRepository
import snd.komelia.settings.ImageReaderSettingsRepository
import snd.komelia.settings.KomfSettingsRepository
import snd.komelia.settings.model.BadgeKind
import snd.komelia.settings.model.BadgeLook
import snd.komelia.settings.model.BadgePosition
import snd.komelia.settings.model.CornerStyle
import snd.komelia.settings.model.DetailsLayout
import snd.komelia.settings.model.HeadingFont
import snd.komelia.settings.model.OnAccentText
import snd.komelia.settings.model.PaletteStrength
import snd.komelia.settings.model.SettingsLayout
import snd.komelia.settings.model.ThemeBackground
import snd.komelia.settings.model.ThemeMode
import snd.komelia.settings.model.ThemeSettings
import snd.komelia.settings.model.TtsuReaderSettings
import snd.komga.client.user.KomgaUserId
import java.io.File
import java.lang.reflect.Method
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Every setting there is, changed the way its switch does it and read again after a restart. The settings are found by
 * their names (getX and putX), so a new one is tested without being added here: one that isn't written to the database,
 * is written to another's column or changes another setting too, fails.
 */
class SettingsSavedTest {
    private val temp: File = createTempDirectory("komalilly-settings-test").toFile()

    @AfterTest
    fun cleanup() {
        temp.deleteRecursively()
        temp.deleteOnExit()
    }

    @Test
    fun everyAppSettingIsSaved() = everySettingIsSaved(
        kind = CommonSettingsRepository::class.java,
        // the size of the cards is one setting in two forms, and the mode is part of the theme
        together = setOf(setOf("CardWidth", "CardSizing")),
        open = ::appSettings,
    )

    private suspend fun appSettings(folder: File): CommonSettingsRepository {
        val store = ExposedSettingsRepository(KomeliaDatabase(folder.path).app)
        return SettingsRepositoryWrapper(SettingsStateWrapper(store.get() ?: AppSettings(), store::save))
    }

    /** The settings that aren't a getX and a putX, and those that change others on purpose. */
    @Test
    fun settingsThatGoTogetherAreSavedTogether() = runBlocking {
        val settings = appSettings(temp)
        settings.putCardSize(position = 0.4f, count = 5)
        settings.putKeepCoverCount(true)
        settings.addOldServerTold("https://one.example.org")
        settings.addOldServerTold("https://two.example.org")
        settings.putExperimentalFeatures(true)
        settings.putGamerMode(true)
        settings.putPanelsMode(true)
        settings.putShowSearchTab(true)
        with(appSettings(temp)) {
            assertEquals(0.4f to 5, getCardSizing().first().let { it.position to it.count })
            assertTrue(getCardSizing().first().keepCount)
            assertEquals(setOf("https://one.example.org", "https://two.example.org"), getOldServersTold().first())
            assertTrue(getGamerMode().first())
            assertTrue(getPanelsMode().first())

            putExperimentalFeatures(false)
        }
        with(appSettings(temp)) {
            assertEquals(false, getExperimentalFeatures().first())
            assertEquals(false, getGamerMode().first(), "experimental features go off with their switch")
            assertEquals(false, getPanelsMode().first())
            assertEquals(false, getShowSearchTab().first())
            assertEquals(SettingsLayout.LIST, getSettingsLayout().first())
        }
    }

    @Test
    fun resettingKeepsWhoIsSignedInAndWhatIsHidden() = runBlocking {
        with(appSettings(temp)) {
            putServerUrl("https://comics.example.org")
            putCurrentUser("reader@example.org")
            putAllowPlainHttp(true)
            putHiddenLibraries(setOf("hidden"))
            putLastOpenedBookId("book")
            putPageTurnHintShown(true)
            putGamerModeHintShown(true)
            putThemeSettings(themes().last())
            putEndlessScroll(false)
            putSeriesPageLoadSize(100)
            resetToDefaults()
        }
        with(appSettings(temp)) {
            assertEquals("https://comics.example.org", getServerUrl().first())
            assertEquals("reader@example.org", getCurrentUser().first())
            assertEquals(true, getAllowPlainHttp().first())
            assertEquals(setOf("hidden"), getHiddenLibraries().first())
            assertEquals("book", getLastOpenedBookId().first())
            assertEquals(true, getPageTurnHintShown().first())
            assertEquals(true, getGamerModeHintShown().first())
            assertEquals(ThemeSettings(), getThemeSettings().first())
            assertEquals(AppSettings().endlessScroll, getEndlessScroll().first())
            assertEquals(AppSettings().seriesPageLoadSize, getSeriesPageLoadSize().first())
        }
    }

    @Test
    fun everyComicReaderSettingIsSaved() = everySettingIsSaved(ImageReaderSettingsRepository::class.java) { folder ->
        val store = ExposedImageReaderSettingsRepository(KomeliaDatabase(folder.path).app)
        ReaderSettingsRepositoryWrapper(SettingsStateWrapper(store.get() ?: ImageReaderSettings(), store::save))
    }

    @Test
    fun everyEpubReaderSettingIsSaved() = everySettingIsSaved(EpubReaderSettingsRepository::class.java) { folder ->
        val store = ExposedEpubReaderSettingsRepository(KomeliaDatabase(folder.path).app)
        EpubReaderSettingsRepositoryWrapper(SettingsStateWrapper(store.get() ?: EpubReaderSettings(), store::save))
    }

    @Test
    fun everyKomfSettingIsSaved() = everySettingIsSaved(KomfSettingsRepository::class.java) { folder ->
        val store = ExposedKomfSettingsRepository(KomeliaDatabase(folder.path).app)
        KomfSettingsRepositoryWrapper(SettingsStateWrapper(store.get() ?: KomfSettings(), store::save))
    }

    @Test
    fun everyOfflineSettingIsSaved() = everySettingIsSaved(OfflineSettingsRepository::class.java) { folder ->
        val database = KomeliaDatabase(folder.path).offline
        val store = ExposedOfflineSettingsRepository(database)
        for (id in texts) ExposedOfflineUserRepository(database).save(user(id))
        val new = OfflineSettings(downloadDirectory = PlatformFile(temp.resolve("downloads")))
        OfflineSettingsRepositoryWrapper(SettingsStateWrapper(store.get() ?: new, store::save))
    }

    /**
     * Changes the settings one after the other, each to every other value it is tried with, and opens the database
     * again after all of them have changed. [together]: settings that change with each other.
     */
    private fun <T : Any> everySettingIsSaved(
        kind: Class<T>,
        together: Set<Set<String>> = emptySet(),
        open: suspend (folder: File) -> T,
    ) = runBlocking {
        val wrong = mutableListOf<String>()
        val folder = temp.resolve(kind.simpleName).apply { mkdirs() }
        var settings = open(folder)
        val puts = kind.methods.filter { it.name.startsWith("put") && it.parameterCount == 2 }.sortedBy { it.name }
        val names = puts.map { it.setting() }.filter { name -> kind.getter(name) != null }
        assertTrue(names.size >= 3, "the settings weren't found: $names")

        for (put in puts.filter { it.setting() in names }) {
            val name = put.setting()
            for (value in otherValues(put.parameterTypes[0], kind.read(settings, name))) {
                val before = names.associateWith { kind.read(settings, it) }
                settings.call(put, value)
                if (kind.read(settings, name) != value) wrong += "$name isn't $value but ${kind.read(settings, name)}"
                val alsoItself = together.filter { name in it }.flatten() + name
                val changed = names.filter { it !in alsoItself && kind.read(settings, it) != before[it] }
                if (changed.isNotEmpty()) wrong += "$name = $value also changed $changed"
            }
        }
        val asked = names.associateWith { kind.read(settings, it) }
        settings = open(folder)
        for ((name, value) in asked) {
            val saved = kind.read(settings, name)
            if (saved != value) wrong += "$name was $value, and is $saved after a restart"
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    /** "putUserId-abc" is "UserId": the compiler adds to a name when a value class is asked for. */
    private fun Method.setting() = name.removePrefix("put").substringBefore('-')

    private fun Class<*>.getter(setting: String): Method? =
        methods.firstOrNull { it.name.substringBefore('-') == "get$setting" }

    private suspend fun Class<*>.read(from: Any, setting: String): Any? {
        val get = checkNotNull(getter(setting))
        val value = if (get.parameterCount == 1) from.call(get) else get.invoke(from)
        return plain(if (value is Flow<*>) value.first() else value)
    }

    private fun plain(value: Any?): Any? = if (value is KomgaUserId) value.value else value

    /** Calls a function that may wait: its last parameter is where to go on. */
    private suspend fun Any.call(method: Method, vararg values: Any?): Any? =
        suspendCoroutineUninterceptedOrReturn { next: Continuation<Any?> -> method.invoke(this, *values, next) }

    private val texts = listOf("plain", "O’Brien \"100%\" ; ü 漫画")

    /** Who is signed in has to be someone the database knows. */
    private fun user(id: String) = OfflineUser(
        id = KomgaUserId(id), serverId = null, email = "reader@example.net", roles = emptySet(),
        sharedAllLibraries = true, sharedLibrariesIds = emptySet(), labelsAllow = emptySet(),
        labelsExclude = emptySet(), ageRestriction = null,
    )

    /** Values to change a setting to; none of them is [now], what it is. */
    private fun otherValues(type: Class<*>, now: Any?): List<Any?> {
        val some: List<Any?> = when {
            type == Boolean::class.javaPrimitiveType -> listOf(!(now as Boolean))
            type == Int::class.javaPrimitiveType -> listOf(3, 1_234)
            type == Long::class.javaPrimitiveType -> listOf(250L, 5_000_000_000L)
            type == Float::class.javaPrimitiveType -> listOf(0.25f, 0.5f)
            type == String::class.java -> texts
            type.isEnum -> type.enumConstants.toList()
            // ids, names of sources and addresses: some are stored with commas between them, and none has one in it
            type == Set::class.java -> listOf(setOf("one"), setOf("one", "https://two:8080/komga", "漫画"))
            type == Map::class.java -> listOf(mapOf("0ABC" to 1, "local-1f2e" to 20))
            type == PlatformFile::class.java -> listOf(PlatformFile(temp.resolve("another folder")))
            type == JsonObject::class.java -> listOf(JsonObject(mapOf("font" to JsonPrimitive("“serif”"))))
            type == TtsuReaderSettings::class.java -> listOf(TtsuReaderSettings(fontSize = 31))
            type == ThemeSettings::class.java -> themes()
            else -> error("say in this test what a ${type.simpleName} can be changed to")
        }
        val others = some.filter { it != now }
        check(others.isNotEmpty()) { "a ${type.simpleName} that isn't $now" }
        return others
    }

    /** A theme in which every value is another than a new install's. */
    private fun themes() = listOf(
        ThemeSettings(
            mode = ThemeMode.entries.last { it != ThemeSettings().mode },
            palette = ThemeSettings.CUSTOM_PALETTE,
            customAccent = 0xFF102030,
            customBackground = ThemeBackground.entries.last { it != ThemeSettings().customBackground },
            customSecondAccent = 0xFFA0B0C0,
            customTextOnAccent = OnAccentText.entries.last { it != ThemeSettings().customTextOnAccent },
            secondAccent = true,
            secondAccentChoice = ThemeSettings.CUSTOM_PALETTE,
            paletteStrength = PaletteStrength.entries.last { it != ThemeSettings().paletteStrength },
            headingFont = HeadingFont.entries.last { it != ThemeSettings().headingFont },
            corners = CornerStyle.entries.last { it != ThemeSettings().corners },
            separateInterfaceCorners = true,
            interfaceCorners = CornerStyle.entries.first { it != ThemeSettings().interfaceCorners },
            readerFollowsTheme = true,
            badgePosition = BadgePosition.entries.last { it != ThemeSettings().badgePosition },
            badgeLooks = BadgeKind.entries.zip(BadgeLook.entries.filter { it != BadgeLook.SOLID }).toMap(),
            badgeOrderSplit = ThemeSettings().badgeOrderSplit.reversed(),
            badgeOrderSide = ThemeSettings().badgeOrderSide.reversed(),
            detailsLayout = DetailsLayout.entries.last { it != ThemeSettings().detailsLayout },
        )
    )
}

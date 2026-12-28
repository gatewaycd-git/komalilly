// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.settings

import snd.komelia.settings.model.TextSize
import snd.komelia.settings.model.AlphabetStripStyle
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.upsert
import snd.komelia.db.AppSettings
import snd.komelia.db.ExposedRepository
import snd.komelia.db.tables.AppSettingsTable
import snd.komelia.settings.model.AppTheme
import snd.komelia.settings.model.OnAccentText
import snd.komelia.settings.model.SettingsLayout
import snd.komelia.settings.model.ThemeBackground
import snd.komelia.settings.model.CornerStyle
import snd.komelia.settings.model.DetailsLayout
import snd.komelia.settings.model.BadgeLook
import snd.komelia.settings.model.BadgeKind
import snd.komelia.settings.model.BadgePosition
import snd.komelia.settings.model.HeadingFont
import snd.komelia.settings.model.PaletteStrength
import snd.komelia.settings.model.ThemeMode
import snd.komelia.settings.model.ThemeSettings
import snd.komelia.settings.model.BooksLayout
import snd.komelia.updates.AppVersion
import kotlin.time.Instant

class ExposedSettingsRepository(database: Database) : ExposedRepository(database) {

    suspend fun get(): AppSettings? {
        return transaction {
            AppSettingsTable.selectAll()
                .firstOrNull()
                ?.toAppSettings()
        }
    }

    suspend fun save(settings: AppSettings) {
        transaction {
            AppSettingsTable.upsert {
                it[version] = 1
                it[username] = settings.username
                it[serverUrl] = settings.serverUrl
                it[cardWidth] = settings.cardWidth
                it[cardSizePosition] = settings.cardSizePosition
                it[cardCoverCount] = settings.cardCoverCount
                it[keepCoverCount] = settings.keepCoverCount
                it[experimentalFeatures] = settings.experimentalFeatures
                it[gamerMode] = settings.gamerMode
                it[panelsMode] = settings.panelsMode
                it[pageTurnHintShown] = settings.pageTurnHintShown
                it[gamerModeHintShown] = settings.gamerModeHintShown
                it[chooseSeveralLibraries] = settings.chooseSeveralLibraries
                it[sidebarOpen] = settings.sidebarOpen
                it[sidebarFolded] = settings.sidebarFolded.sorted().joinToString("\n")

                it[seriesPageLoadSize] = settings.seriesPageLoadSize
                it[bookPageLoadSize] = settings.bookPageLoadSize
                it[bookListLayout] = settings.bookListLayout.name
                it[appTheme] = settings.appTheme.name
                it.putTheme(settings.theme)
                it[showDeleted] = settings.showDeleted
                it[showFileDetails] = settings.showFileDetails
                it[settingsLayout] = settings.settingsLayout.name
                it[endlessScroll] = settings.endlessScroll
                it[hideLibraryTools] = settings.hideLibraryTools
                it[showSearchTab] = settings.showSearchTab
                it[homeLibrary] = settings.homeLibrary
                it[browseLibrary] = settings.browseLibrary
                it[libraryButtonHomeOnly] = settings.libraryButtonHomeOnly
                it[addLocalLibraryInMenu] = settings.addLocalLibraryInMenu
                it[hideLocalEditTools] = settings.hideLocalEditTools
                it[seriesCountTotal] = settings.seriesCountTotal
                it[alphabetStrip] = settings.alphabetStrip
                it[alphabetStripStyle] = settings.alphabetStripStyle.name
                it[splitSeriesByLetter] = settings.splitSeriesByLetter
                it[splitBooksByLetter] = settings.splitBooksByLetter
                it[lastOpenedBookId] = settings.lastOpenedBookId
                it[hiddenLibraries] = settings.hiddenLibraries.sorted().joinToString(",").ifEmpty { null }
                it[useNewLookups] = settings.useNewLookups
                it[renewSignIns] = settings.renewSignIns
                it[oldServersTold] = settings.oldServersTold.sorted().joinToString("\n")
                it[allowPlainHttp] = settings.allowPlainHttp
                it[largeCoverCache] = settings.largeCoverCache
                it[findDetailsEnabled] = settings.findDetailsEnabled
                it[findDetailsSources] = settings.findDetailsSources.sorted().joinToString(",")
                it[findDetailsSensitive] = settings.findDetailsSensitive
                it[textSize] = settings.textSize.name
                it[themeCustomTextOnAccent] = settings.theme.customTextOnAccent.name
                it[browseShowsBooks] = settings.browseShowsBooks

                it[checkForUpdatesOnStartup] = settings.checkForUpdatesOnStartup
                it[updateLastCheckedTimestamp] = settings.updateLastCheckedTimestamp?.toString()
                it[updateLastCheckedReleaseVersion] = settings.updateLastCheckedReleaseVersion?.toString()
                it[updateDismissedVersion] = settings.updateDismissedVersion?.toString()
            }
        }
    }

    /** The theme's columns (Settings > Appearance), apart so that [save] stays short. */
    private fun UpdateBuilder<*>.putTheme(theme: ThemeSettings) {
        this[AppSettingsTable.themeMode] = theme.mode.name
        this[AppSettingsTable.themePalette] = theme.palette
        this[AppSettingsTable.themeCustomAccent] = theme.customAccent
        this[AppSettingsTable.themeCustomBackground] = theme.customBackground.name
        this[AppSettingsTable.themeCustomSecondAccent] = theme.customSecondAccent
        this[AppSettingsTable.themeSecondAccent] = theme.secondAccent
        this[AppSettingsTable.themeSecondAccentChoice] = theme.secondAccentChoice
        this[AppSettingsTable.themePaletteStrength] = theme.paletteStrength.name
        this[AppSettingsTable.themeHeadingFont] = theme.headingFont.name
        this[AppSettingsTable.themeCorners] = theme.corners.name
        this[AppSettingsTable.themeSeparateInterfaceCorners] = theme.separateInterfaceCorners
        this[AppSettingsTable.themeInterfaceCorners] = theme.interfaceCorners.name
        this[AppSettingsTable.themeBadgePosition] = theme.badgePosition.name
        this[AppSettingsTable.themeBadgeLooks] = theme.badgeLooks.entries.sortedBy { e -> e.key.ordinal }
            .joinToString(",") { (kind, look) -> "${kind.name}=${look.name}" }
        this[AppSettingsTable.themeBadgeOrderSplit] = theme.badgeOrderSplit.joinToString(",") { kind -> kind.name }
        this[AppSettingsTable.themeBadgeOrderSide] = theme.badgeOrderSide.joinToString(",") { kind -> kind.name }
        this[AppSettingsTable.themeReaderFollows] = theme.readerFollowsTheme
        this[AppSettingsTable.themeDetailsLayout] = theme.detailsLayout.name
    }

    private fun ResultRow.toAppSettings(): AppSettings {
        return AppSettings(
            username = get(AppSettingsTable.username),
            serverUrl = get(AppSettingsTable.serverUrl),
            cardWidth = get(AppSettingsTable.cardWidth),
            cardSizePosition = get(AppSettingsTable.cardSizePosition),
            cardCoverCount = get(AppSettingsTable.cardCoverCount),
            keepCoverCount = get(AppSettingsTable.keepCoverCount),
            experimentalFeatures = get(AppSettingsTable.experimentalFeatures),
            gamerMode = get(AppSettingsTable.gamerMode),
            panelsMode = get(AppSettingsTable.panelsMode),
            pageTurnHintShown = get(AppSettingsTable.pageTurnHintShown),
            gamerModeHintShown = get(AppSettingsTable.gamerModeHintShown),
            chooseSeveralLibraries = get(AppSettingsTable.chooseSeveralLibraries),
            sidebarOpen = get(AppSettingsTable.sidebarOpen),
            sidebarFolded = get(AppSettingsTable.sidebarFolded).lines().filter { it.isNotBlank() }.toSet(),
            seriesPageLoadSize = get(AppSettingsTable.seriesPageLoadSize),
            bookPageLoadSize = get(AppSettingsTable.bookPageLoadSize),
            bookListLayout = BooksLayout.valueOf(get(AppSettingsTable.bookListLayout)),
            appTheme = AppTheme.valueOf(get(AppSettingsTable.appTheme)),
            theme = toThemeSettings(),
            browseShowsBooks = get(AppSettingsTable.browseShowsBooks),
            showDeleted = get(AppSettingsTable.showDeleted),
            showFileDetails = get(AppSettingsTable.showFileDetails),
            settingsLayout = runCatching { SettingsLayout.valueOf(get(AppSettingsTable.settingsLayout)) }
                .getOrDefault(SettingsLayout.LIST),
            endlessScroll = get(AppSettingsTable.endlessScroll),
            hideLibraryTools = get(AppSettingsTable.hideLibraryTools),
            showSearchTab = get(AppSettingsTable.showSearchTab),
            homeLibrary = get(AppSettingsTable.homeLibrary),
            browseLibrary = get(AppSettingsTable.browseLibrary),
            libraryButtonHomeOnly = get(AppSettingsTable.libraryButtonHomeOnly),
            addLocalLibraryInMenu = get(AppSettingsTable.addLocalLibraryInMenu),
            hideLocalEditTools = get(AppSettingsTable.hideLocalEditTools),
            hiddenLibraries = idSet(get(AppSettingsTable.hiddenLibraries)),
            seriesCountTotal = get(AppSettingsTable.seriesCountTotal),
            alphabetStrip = get(AppSettingsTable.alphabetStrip),
            alphabetStripStyle = runCatching { AlphabetStripStyle.valueOf(get(AppSettingsTable.alphabetStripStyle)) }
                .getOrDefault(AlphabetStripStyle.PILL),
            splitSeriesByLetter = get(AppSettingsTable.splitSeriesByLetter),
            splitBooksByLetter = get(AppSettingsTable.splitBooksByLetter),
            lastOpenedBookId = get(AppSettingsTable.lastOpenedBookId),
            useNewLookups = get(AppSettingsTable.useNewLookups),
            renewSignIns = get(AppSettingsTable.renewSignIns),
            oldServersTold = get(AppSettingsTable.oldServersTold).lines().filter { it.isNotBlank() }.toSet(),
            allowPlainHttp = get(AppSettingsTable.allowPlainHttp),
            largeCoverCache = get(AppSettingsTable.largeCoverCache),
            findDetailsEnabled = get(AppSettingsTable.findDetailsEnabled),
            findDetailsSources = get(AppSettingsTable.findDetailsSources).split(',').map { it.trim() }
                .filter { it.isNotEmpty() }.toSet(),
            findDetailsSensitive = get(AppSettingsTable.findDetailsSensitive),
            textSize = runCatching { TextSize.valueOf(get(AppSettingsTable.textSize)) }.getOrDefault(TextSize.AUTO),
            checkForUpdatesOnStartup = get(AppSettingsTable.checkForUpdatesOnStartup),
            updateLastCheckedTimestamp = get(AppSettingsTable.updateLastCheckedTimestamp)?.let(::instantOrNull),
            updateLastCheckedReleaseVersion = get(AppSettingsTable.updateLastCheckedReleaseVersion)
                ?.let { AppVersion.fromString(it) },
            updateDismissedVersion = get(AppSettingsTable.updateDismissedVersion)
                ?.let { AppVersion.fromString(it) },
        )
    }

    // fork: the theme columns, apart so toAppSettings stays readable
    private fun ResultRow.toThemeSettings() = ThemeSettings(
            mode = runCatching { ThemeMode.valueOf(get(AppSettingsTable.themeMode)) }.getOrDefault(ThemeMode.LIGHT),
            palette = get(AppSettingsTable.themePalette),
            customAccent = get(AppSettingsTable.themeCustomAccent),
            customBackground = runCatching { ThemeBackground.valueOf(get(AppSettingsTable.themeCustomBackground)) }
                .getOrDefault(ThemeBackground.NEUTRAL),
            customSecondAccent = get(AppSettingsTable.themeCustomSecondAccent),
            secondAccent = get(AppSettingsTable.themeSecondAccent),
            secondAccentChoice = get(AppSettingsTable.themeSecondAccentChoice),
            paletteStrength = runCatching { PaletteStrength.valueOf(get(AppSettingsTable.themePaletteStrength)) }
                .getOrDefault(PaletteStrength.SUBTLE),
            headingFont = runCatching { HeadingFont.valueOf(get(AppSettingsTable.themeHeadingFont)) }
                .getOrDefault(HeadingFont.LITERATA),
            corners = runCatching { CornerStyle.valueOf(get(AppSettingsTable.themeCorners)) }
                .getOrDefault(CornerStyle.ROUND),
            separateInterfaceCorners = get(AppSettingsTable.themeSeparateInterfaceCorners),
            interfaceCorners = runCatching { CornerStyle.valueOf(get(AppSettingsTable.themeInterfaceCorners)) }
                .getOrDefault(CornerStyle.ROUND),
            badgePosition = runCatching { BadgePosition.valueOf(get(AppSettingsTable.themeBadgePosition)) }
                .getOrDefault(BadgePosition.SPLIT),
            badgeLooks = badgeLooks(get(AppSettingsTable.themeBadgeLooks), get(AppSettingsTable.themeBadgeLook)),
            badgeOrderSplit = badgeOrder(get(AppSettingsTable.themeBadgeOrderSplit), split = true),
            badgeOrderSide = badgeOrder(get(AppSettingsTable.themeBadgeOrderSide), split = false),
            readerFollowsTheme = get(AppSettingsTable.themeReaderFollows),
            customTextOnAccent = runCatching { OnAccentText.valueOf(get(AppSettingsTable.themeCustomTextOnAccent)) }
                .getOrDefault(OnAccentText.AUTO),
            detailsLayout = runCatching { DetailsLayout.valueOf(get(AppSettingsTable.themeDetailsLayout)) }
                .getOrDefault(DetailsLayout.PILLS),
    )

}

private fun instantOrNull(text: String): Instant? = runCatching { Instant.parse(text) }.getOrNull()

/** fork: library ids stored separated by commas. */
private fun idSet(stored: String?): Set<String> = stored?.split(",")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()

/** fork: each badge's look; before V38 one look applied to all badges, so that one is given to each. */
private fun badgeLooks(stored: String?, before: String): Map<BadgeKind, BadgeLook> {
    if (stored == null) {
        val all = runCatching { BadgeLook.valueOf(before) }.getOrDefault(BadgeLook.SOLID)
        return if (all == BadgeLook.SOLID) emptyMap() else BadgeKind.entries.associateWith { all }
    }
    return stored.split(",").mapNotNull { pair ->
        val kind = runCatching { BadgeKind.valueOf(pair.substringBefore("=")) }.getOrNull()
        val look = runCatching { BadgeLook.valueOf(pair.substringAfter("=")) }.getOrNull()
        if (kind != null && look != null) kind to look else null
    }.toMap()
}

/** fork: a stored badge order, or the default for Split / one corner; unknown names are skipped. */
private fun badgeOrder(stored: String?, split: Boolean): List<BadgeKind> =
    stored?.split(",")?.mapNotNull { runCatching { BadgeKind.valueOf(it) }.getOrNull() }?.takeIf { it.isNotEmpty() }
        ?: if (split) ThemeSettings.DEFAULT_BADGE_ORDER_SPLIT else ThemeSettings.DEFAULT_BADGE_ORDER_SIDE

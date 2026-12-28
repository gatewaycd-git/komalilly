// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.repository

import snd.komelia.settings.model.CardSizing
import snd.komelia.settings.model.TextSize
import snd.komelia.settings.model.AlphabetStripStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import snd.komelia.db.AppSettings
import snd.komelia.db.SettingsStateWrapper
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.settings.model.AppTheme
import snd.komelia.settings.model.SettingsLayout
import snd.komelia.settings.model.ThemeSettings
import snd.komelia.settings.model.BooksLayout

class SettingsRepositoryWrapper(
    private val wrapper: SettingsStateWrapper<AppSettings>,
) : CommonSettingsRepository {

    override fun getServerUrl(): Flow<String> {
        return wrapper.state.map { it.serverUrl }.distinctUntilChanged()
    }

    override suspend fun putServerUrl(url: String) {
        wrapper.transform { it.copy(serverUrl = url) }
    }

    override fun getCardWidth(): Flow<Int> {
        return wrapper.state.map { it.cardWidth }.distinctUntilChanged()
    }

    override suspend fun putCardWidth(cardWidth: Int) {
        wrapper.transform { it.copy(cardWidth = cardWidth) }
    }

    override fun getCardSizing(): Flow<CardSizing> = wrapper.state.map {
        CardSizing(
            position = it.cardSizePosition,
            count = it.cardCoverCount,
            keepCount = it.keepCoverCount,
            legacyWidth = it.cardWidth,
        )
    }.distinctUntilChanged()

    override suspend fun putCardSize(position: Float, count: Int) {
        wrapper.transform { it.copy(cardSizePosition = position, cardCoverCount = count) }
    }

    override fun getExperimentalFeatures(): Flow<Boolean> {
        return wrapper.state.map { it.experimentalFeatures }.distinctUntilChanged()
    }

    override suspend fun putExperimentalFeatures(enabled: Boolean) {
        wrapper.transform {
            if (enabled) it.copy(experimentalFeatures = true)
            else it.copy(
                experimentalFeatures = false,
                settingsLayout = SettingsLayout.LIST,
                libraryButtonHomeOnly = true,
                addLocalLibraryInMenu = false,
                showSearchTab = false,
                gamerMode = false,
                panelsMode = false,
            )
        }
    }

    override fun getGamerMode(): Flow<Boolean> = wrapper.state.map { it.gamerMode }.distinctUntilChanged()

    override suspend fun putGamerMode(enabled: Boolean) = wrapper.transform { it.copy(gamerMode = enabled) }

    override fun getPanelsMode(): Flow<Boolean> = wrapper.state.map { it.panelsMode }.distinctUntilChanged()

    override suspend fun putPanelsMode(enabled: Boolean) = wrapper.transform { it.copy(panelsMode = enabled) }

    override fun getPageTurnHintShown(): Flow<Boolean> =
        wrapper.state.map { it.pageTurnHintShown }.distinctUntilChanged()

    override suspend fun putPageTurnHintShown(shown: Boolean) =
        wrapper.transform { it.copy(pageTurnHintShown = shown) }

    override fun getGamerModeHintShown(): Flow<Boolean> =
        wrapper.state.map { it.gamerModeHintShown }.distinctUntilChanged()

    override suspend fun putGamerModeHintShown(shown: Boolean) =
        wrapper.transform { it.copy(gamerModeHintShown = shown) }

    override suspend fun putKeepCoverCount(keep: Boolean) {
        wrapper.transform { it.copy(keepCoverCount = keep) }
    }

    override fun getCurrentUser(): Flow<String> {
        return wrapper.state.map { it.username }.distinctUntilChanged()
    }

    override suspend fun putCurrentUser(username: String) {
        wrapper.transform { it.copy(username = username) }
    }

    override fun getSeriesPageLoadSize(): Flow<Int> {
        return wrapper.state.map { it.seriesPageLoadSize }.distinctUntilChanged()
    }

    override suspend fun putSeriesPageLoadSize(size: Int) {
        wrapper.transform { it.copy(seriesPageLoadSize = size) }
    }

    override fun getBookPageLoadSize(): Flow<Int> {
        return wrapper.state.map { it.bookPageLoadSize }.distinctUntilChanged()
    }

    override suspend fun putBookPageLoadSize(size: Int) {
        wrapper.transform { it.copy(bookPageLoadSize = size) }
    }

    override fun getBookListLayout(): Flow<BooksLayout> {
        return wrapper.state.map { it.bookListLayout }.distinctUntilChanged()
    }

    override suspend fun putBookListLayout(layout: BooksLayout) {
        wrapper.transform { it.copy(bookListLayout = layout) }
    }

    override fun getBrowseShowsBooks(): Flow<Boolean> {
        return wrapper.state.map { it.browseShowsBooks }.distinctUntilChanged()
    }

    override suspend fun putBrowseShowsBooks(books: Boolean) {
        wrapper.transform { it.copy(browseShowsBooks = books) }
    }

    override fun getAppTheme(): Flow<AppTheme> {
        return wrapper.state.map { it.appTheme }.distinctUntilChanged()
    }

    override suspend fun putAppTheme(theme: AppTheme) {
        wrapper.transform { it.copy(appTheme = theme) }
    }


    override fun getHomeLibrary(): Flow<String?> {
        return wrapper.state.map { it.homeLibrary }.distinctUntilChanged()
    }

    override suspend fun putHomeLibrary(libraryId: String?) {
        wrapper.transform { it.copy(homeLibrary = libraryId) }
    }

    override fun getBrowseLibrary(): Flow<String?> {
        return wrapper.state.map { it.browseLibrary }.distinctUntilChanged()
    }

    override suspend fun putBrowseLibrary(libraryId: String?) {
        wrapper.transform { it.copy(browseLibrary = libraryId) }
    }

    override fun getChooseSeveralLibraries(): Flow<Boolean> =
        wrapper.state.map { it.chooseSeveralLibraries }.distinctUntilChanged()

    override suspend fun putChooseSeveralLibraries(enabled: Boolean) =
        wrapper.transform { it.copy(chooseSeveralLibraries = enabled) }

    override fun getSidebarOpen(): Flow<Boolean> = wrapper.state.map { it.sidebarOpen }.distinctUntilChanged()

    override suspend fun putSidebarOpen(open: Boolean) = wrapper.transform { it.copy(sidebarOpen = open) }

    override fun getSidebarFolded(): Flow<Set<String>> =
        wrapper.state.map { it.sidebarFolded }.distinctUntilChanged()

    override suspend fun putSidebarFolded(keys: Set<String>) =
        wrapper.transform { it.copy(sidebarFolded = keys) }

    override fun getLibraryButtonHomeOnly(): Flow<Boolean> {
        return wrapper.state.map { it.libraryButtonHomeOnly }.distinctUntilChanged()
    }

    override suspend fun putLibraryButtonHomeOnly(homeOnly: Boolean) {
        wrapper.transform { it.copy(libraryButtonHomeOnly = homeOnly) }
    }

    override fun getAddLocalLibraryInMenu(): Flow<Boolean> =
        wrapper.state.map { it.addLocalLibraryInMenu }.distinctUntilChanged()

    override suspend fun putAddLocalLibraryInMenu(add: Boolean) {
        wrapper.transform { it.copy(addLocalLibraryInMenu = add) }
    }

    override fun getHideLocalEditTools(): Flow<Boolean> =
        wrapper.state.map { it.hideLocalEditTools }.distinctUntilChanged()

    override suspend fun putHideLocalEditTools(hide: Boolean) {
        wrapper.transform { it.copy(hideLocalEditTools = hide) }
    }

    override fun getSeriesCountTotal(): Flow<Boolean> = wrapper.state.map { it.seriesCountTotal }.distinctUntilChanged()

    override suspend fun putSeriesCountTotal(total: Boolean) {
        wrapper.transform { it.copy(seriesCountTotal = total) }
    }

    override fun getAlphabetStrip(): Flow<Boolean> = wrapper.state.map { it.alphabetStrip }.distinctUntilChanged()

    override suspend fun putAlphabetStrip(show: Boolean) {
        wrapper.transform { it.copy(alphabetStrip = show) }
    }

    override fun getAlphabetStripStyle(): Flow<AlphabetStripStyle> =
        wrapper.state.map { it.alphabetStripStyle }.distinctUntilChanged()

    override suspend fun putAlphabetStripStyle(style: AlphabetStripStyle) {
        wrapper.transform { it.copy(alphabetStripStyle = style) }
    }

    override fun getLastOpenedBookId(): Flow<String?> = wrapper.state.map { it.lastOpenedBookId }.distinctUntilChanged()

    override suspend fun putLastOpenedBookId(bookId: String) {
        wrapper.transform { it.copy(lastOpenedBookId = bookId) }
    }

    override fun getSplitSeriesByLetter(): Flow<Boolean> =
        wrapper.state.map { it.splitSeriesByLetter }.distinctUntilChanged()

    override suspend fun putSplitSeriesByLetter(split: Boolean) {
        wrapper.transform { it.copy(splitSeriesByLetter = split) }
    }

    override fun getSplitBooksByLetter(): Flow<Boolean> =
        wrapper.state.map { it.splitBooksByLetter }.distinctUntilChanged()

    override suspend fun putSplitBooksByLetter(split: Boolean) {
        wrapper.transform { it.copy(splitBooksByLetter = split) }
    }

    override fun getHiddenLibraries(): Flow<Set<String>> =
        wrapper.state.map { it.hiddenLibraries }.distinctUntilChanged()

    override suspend fun putHiddenLibraries(libraryIds: Set<String>) {
        wrapper.transform { it.copy(hiddenLibraries = libraryIds) }
    }

    override fun getRenewSignIns(): Flow<Boolean> = wrapper.state.map { it.renewSignIns }.distinctUntilChanged()

    override suspend fun putRenewSignIns(renew: Boolean) = wrapper.transform { it.copy(renewSignIns = renew) }

    override fun getUseNewLookups(): Flow<Boolean> {
        return wrapper.state.map { it.useNewLookups }.distinctUntilChanged()
    }

    override fun getOldServersTold(): Flow<Set<String>> =
        wrapper.state.map { it.oldServersTold }.distinctUntilChanged()

    override suspend fun addOldServerTold(url: String) =
        wrapper.transform { it.copy(oldServersTold = it.oldServersTold + url) }

    override suspend fun putUseNewLookups(use: Boolean) {
        wrapper.transform { it.copy(useNewLookups = use) }
    }

    override fun getAllowPlainHttp(): Flow<Boolean> {
        return wrapper.state.map { it.allowPlainHttp }.distinctUntilChanged()
    }

    override suspend fun putAllowPlainHttp(allow: Boolean) {
        wrapper.transform { it.copy(allowPlainHttp = allow) }
    }

    override fun getLargeCoverCache(): Flow<Boolean> {
        return wrapper.state.map { it.largeCoverCache }.distinctUntilChanged()
    }

    override suspend fun putLargeCoverCache(large: Boolean) {
        wrapper.transform { it.copy(largeCoverCache = large) }
    }

    override fun getFindDetailsEnabled(): Flow<Boolean> {
        return wrapper.state.map { it.findDetailsEnabled }.distinctUntilChanged()
    }

    override suspend fun putFindDetailsEnabled(enabled: Boolean) {
        wrapper.transform { it.copy(findDetailsEnabled = enabled) }
    }

    override fun getFindDetailsSources(): Flow<Set<String>> {
        return wrapper.state.map { it.findDetailsSources }.distinctUntilChanged()
    }

    override suspend fun putFindDetailsSources(sources: Set<String>) {
        wrapper.transform { it.copy(findDetailsSources = sources) }
    }

    override fun getFindDetailsSensitive(): Flow<Boolean> {
        return wrapper.state.map { it.findDetailsSensitive }.distinctUntilChanged()
    }

    override suspend fun putFindDetailsSensitive(show: Boolean) {
        wrapper.transform { it.copy(findDetailsSensitive = show) }
    }

    override fun getShowSearchTab(): Flow<Boolean> {
        return wrapper.state.map { it.showSearchTab }.distinctUntilChanged()
    }

    override suspend fun putShowSearchTab(show: Boolean) {
        wrapper.transform { it.copy(showSearchTab = show) }
    }

    override fun getHideLibraryTools(): Flow<Boolean> {
        return wrapper.state.map { it.hideLibraryTools }.distinctUntilChanged()
    }

    override suspend fun putHideLibraryTools(hide: Boolean) {
        wrapper.transform { it.copy(hideLibraryTools = hide) }
    }

    override fun getEndlessScroll(): Flow<Boolean> {
        return wrapper.state.map { it.endlessScroll }.distinctUntilChanged()
    }

    override suspend fun putEndlessScroll(enabled: Boolean) {
        wrapper.transform { it.copy(endlessScroll = enabled) }
    }

    override fun getTextSize(): Flow<TextSize> {
        return wrapper.state.map { it.textSize }.distinctUntilChanged()
    }

    override suspend fun putTextSize(size: TextSize) {
        wrapper.transform { it.copy(textSize = size) }
    }

    override fun getSettingsLayout(): Flow<SettingsLayout> {
        return wrapper.state.map { it.settingsLayout }.distinctUntilChanged()
    }

    override suspend fun putSettingsLayout(layout: SettingsLayout) {
        wrapper.transform { it.copy(settingsLayout = layout) }
    }

    override fun getShowFileDetails(): Flow<Boolean> {
        return wrapper.state.map { it.showFileDetails }.distinctUntilChanged()
    }

    override suspend fun putShowFileDetails(show: Boolean) {
        wrapper.transform { it.copy(showFileDetails = show) }
    }

    override fun getShowDeleted(): Flow<Boolean> {
        return wrapper.state.map { it.showDeleted }.distinctUntilChanged()
    }

    override suspend fun putShowDeleted(show: Boolean) {
        wrapper.transform { it.copy(showDeleted = show) }
    }

    override fun getThemeSettings(): Flow<ThemeSettings> {
        return wrapper.state.map { it.theme }.distinctUntilChanged()
    }

    override suspend fun putThemeSettings(settings: ThemeSettings) {
        wrapper.transform { it.copy(theme = settings) }
    }

    override suspend fun resetToDefaults() {
        wrapper.transform {
            AppSettings(
                username = it.username,
                serverUrl = it.serverUrl,
                allowPlainHttp = it.allowPlainHttp,
                hiddenLibraries = it.hiddenLibraries,
                lastOpenedBookId = it.lastOpenedBookId,
                // explained once is enough
                pageTurnHintShown = it.pageTurnHintShown,
                gamerModeHintShown = it.gamerModeHintShown,
                updateLastCheckedTimestamp = it.updateLastCheckedTimestamp,
                updateLastCheckedReleaseVersion = it.updateLastCheckedReleaseVersion,
                updateDismissedVersion = it.updateDismissedVersion,
            )
        }
    }
}

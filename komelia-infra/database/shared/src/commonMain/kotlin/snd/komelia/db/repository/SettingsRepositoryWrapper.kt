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
import snd.komelia.updates.AppVersion
import kotlin.time.Instant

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

    override fun getCheckForUpdatesOnStartup(): Flow<Boolean> {
        return wrapper.state.map { it.checkForUpdatesOnStartup }.distinctUntilChanged()
    }

    override suspend fun putCheckForUpdatesOnStartup(check: Boolean) {
        wrapper.transform { it.copy(checkForUpdatesOnStartup = check) }
    }

    override fun getLastUpdateCheckTimestamp(): Flow<Instant?> {
        return wrapper.state.map { it.updateLastCheckedTimestamp }.distinctUntilChanged()
    }

    override suspend fun putLastUpdateCheckTimestamp(timestamp: Instant) {
        wrapper.transform { it.copy(updateLastCheckedTimestamp = timestamp) }
    }

    override fun getLastCheckedReleaseVersion(): Flow<AppVersion?> {
        return wrapper.state.map { it.updateLastCheckedReleaseVersion }.distinctUntilChanged()
    }

    override suspend fun putLastCheckedReleaseVersion(version: AppVersion) {
        wrapper.transform { it.copy(updateLastCheckedReleaseVersion = version) }
    }

    override fun getDismissedVersion(): Flow<AppVersion?> {
        return wrapper.state.map { it.updateDismissedVersion }.distinctUntilChanged()
    }

    override suspend fun putDismissedVersion(version: AppVersion) {
        wrapper.transform { it.copy(updateDismissedVersion = version) }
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

    override fun getUseNewLookups(): Flow<Boolean> {
        return wrapper.state.map { it.useNewLookups }.distinctUntilChanged()
    }

    override suspend fun putUseNewLookups(use: Boolean) {
        wrapper.transform { it.copy(useNewLookups = use) }
    }

    override fun getAllowPlainHttp(): Flow<Boolean> {
        return wrapper.state.map { it.allowPlainHttp }.distinctUntilChanged()
    }

    override suspend fun putAllowPlainHttp(allow: Boolean) {
        wrapper.transform { it.copy(allowPlainHttp = allow) }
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
}

// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.settings

import snd.komelia.settings.model.TextSize
import snd.komelia.settings.model.AlphabetStripStyle
import kotlinx.coroutines.flow.Flow
import snd.komelia.settings.model.AppTheme
import snd.komelia.settings.model.SettingsLayout
import snd.komelia.settings.model.ThemeSettings
import snd.komelia.settings.model.BooksLayout

interface CommonSettingsRepository {
    fun getServerUrl(): Flow<String>
    suspend fun putServerUrl(url: String)

    fun getCardWidth(): Flow<Int>
    suspend fun putCardWidth(cardWidth: Int)

    /** fork: the card size as covers per row (see [snd.komelia.settings.model.CardSizing]) */
    fun getCardSizing(): Flow<snd.komelia.settings.model.CardSizing>
    /** fork: the slider's position and the count it showed on this screen, saved together */
    suspend fun putCardSize(position: Float, count: Int)
    /** fork: Experimental "keep the number of covers per row" on screen changes */
    suspend fun putKeepCoverCount(keep: Boolean)

    /** fork: the experimental switches are shown; switching it off also turns every experimental feature here off */
    fun getExperimentalFeatures(): Flow<Boolean>
    suspend fun putExperimentalFeatures(enabled: Boolean)

    /** fork: Experimental "Gamer Mode": A, D and the spacebar in the comic reader on a computer. Off by default. */
    fun getGamerMode(): Flow<Boolean>
    suspend fun putGamerMode(enabled: Boolean)

    /** Whether the comic reader offers its Panels mode; off by default, see [getExperimentalFeatures]. */
    fun getPanelsMode(): Flow<Boolean>
    suspend fun putPanelsMode(enabled: Boolean)

    /** fork: the reader on a computer explained how pages turn. It does so once, also after "Reset all settings". */
    fun getPageTurnHintShown(): Flow<Boolean>
    suspend fun putPageTurnHintShown(shown: Boolean)

    /** fork: the same for the keys of Gamer Mode, the first time a book is read with it. */
    fun getGamerModeHintShown(): Flow<Boolean>
    suspend fun putGamerModeHintShown(shown: Boolean)

    fun getCurrentUser(): Flow<String>
    suspend fun putCurrentUser(username: String)

    fun getSeriesPageLoadSize(): Flow<Int>
    suspend fun putSeriesPageLoadSize(size: Int)

    fun getBookPageLoadSize(): Flow<Int>
    suspend fun putBookPageLoadSize(size: Int)

    fun getBookListLayout(): Flow<BooksLayout>
    suspend fun putBookListLayout(layout: BooksLayout)

    /** Browse was last left on the Books tab (instead of Series); it reopens there. */
    fun getBrowseShowsBooks(): Flow<Boolean>
    suspend fun putBrowseShowsBooks(books: Boolean)

    // fork: the self-updater's settings (check on start-up, last check, dismissed version) were removed with
    // the updater; their database columns stay so no migration is needed

    fun getAppTheme(): Flow<AppTheme>
    suspend fun putAppTheme(theme: AppTheme)

    /** Mode, palette and colour options (replaces [getAppTheme] in this fork). */
    /** List books and series Komga marks deleted ("Unavailable": files gone, kept until the trash is emptied). */
    /** Home's libraries: their ids joined with commas, or null / "" for all libraries. */
    fun getHomeLibrary(): Flow<String?>
    suspend fun putHomeLibrary(libraryId: String?)

    /**
     * Browse's libraries: their ids joined with commas, "" for all libraries, null when none was picked yet (the first
     * library).
     */
    fun getBrowseLibrary(): Flow<String?>
    suspend fun putBrowseLibrary(libraryId: String?)

    /** The library menu has boxes to show several libraries at once (default); off = one or all. */
    fun getChooseSeveralLibraries(): Flow<Boolean>
    suspend fun putChooseSeveralLibraries(enabled: Boolean)

    /** The desktop sidebar is shown (default) or slid away. */
    fun getSidebarOpen(): Flow<Boolean>
    suspend fun putSidebarOpen(open: Boolean)

    /** The servers and folders folded in the desktop sidebar, by the key of their group. */
    fun getSidebarFolded(): Flow<Set<String>>
    suspend fun putSidebarFolded(keys: Set<String>)

    /** The library button is only on Home and its choice applies to Browse too (default); off = separate selectors. */
    fun getLibraryButtonHomeOnly(): Flow<Boolean>
    suspend fun putLibraryButtonHomeOnly(homeOnly: Boolean)
    fun getAddLocalLibraryInMenu(): Flow<Boolean>
    suspend fun putAddLocalLibraryInMenu(add: Boolean)
    fun getHideLocalEditTools(): Flow<Boolean>

    /** Experimental: the series Count badge shows all the series' books instead of the books left to read. */
    fun getSeriesCountTotal(): Flow<Boolean>
    suspend fun putSeriesCountTotal(total: Boolean)

    /** Browse: the A-Z strip beside the list for jumping to a letter. */
    fun getAlphabetStrip(): Flow<Boolean>
    suspend fun putAlphabetStrip(show: Boolean)

    /** The last book opened in a reader (id), for Appearance's preview; null before any. */
    fun getLastOpenedBookId(): Flow<String?>
    suspend fun putLastOpenedBookId(bookId: String)

    /** Browse: how the A-Z strip looks (Pill or Letter thumb). */
    fun getAlphabetStripStyle(): Flow<AlphabetStripStyle>
    suspend fun putAlphabetStripStyle(style: AlphabetStripStyle)

    /** Browse > Series / Books: "Split by letter" (a heading per letter, each starting a new row). */
    fun getSplitSeriesByLetter(): Flow<Boolean>
    suspend fun putSplitSeriesByLetter(split: Boolean)
    fun getSplitBooksByLetter(): Flow<Boolean>
    suspend fun putSplitBooksByLetter(split: Boolean)

    /** Komga libraries switched off in Settings > Accounts & libraries: hidden in this app only. */
    fun getHiddenLibraries(): Flow<Set<String>>
    suspend fun putHiddenLibraries(libraryIds: Set<String>)
    suspend fun putHideLocalEditTools(hide: Boolean)

    /** Search button on the bottom bar (off by default: Browse already has search). */
    /** Filter and suggestion lookups use Komga's /api/v2 endpoints (Komga 1.26.0+); off = the ones removed in 2.0. */
    fun getUseNewLookups(): Flow<Boolean>
    suspend fun putUseNewLookups(use: Boolean)

    /** The session of a sign-in service in front of a server is renewed by itself when it runs out (on by default). */
    fun getRenewSignIns(): Flow<Boolean>
    suspend fun putRenewSignIns(renew: Boolean)

    /** The addresses of servers the user was told are older than Komga 1.26.0: said once, not at every start. */
    fun getOldServersTold(): Flow<Set<String>>
    suspend fun addOldServerTold(url: String)

    /** Plain (unencrypted) http:// addresses may be used (off by default; this device's own addresses always may). */
    fun getAllowPlainHttp(): Flow<Boolean>
    suspend fun putAllowPlainHttp(allow: Boolean)

    /** Keep up to 256 MB of covers on the device instead of 64 MB. Read once at start-up. */
    fun getLargeCoverCache(): Flow<Boolean>
    suspend fun putLargeCoverCache(large: Boolean)

    /** "Find details" is on (off by default: it sends series names to the sources). */
    fun getFindDetailsEnabled(): Flow<Boolean>
    suspend fun putFindDetailsEnabled(enabled: Boolean)

    /** The Find details sources switched on, by name (FinderSource names). */
    fun getFindDetailsSources(): Flow<Set<String>>
    suspend fun putFindDetailsSources(sources: Set<String>)

    /** Find details lists series the sources mark as adult (off by default: they're left out). */
    fun getFindDetailsSensitive(): Flow<Boolean>
    suspend fun putFindDetailsSensitive(show: Boolean)

    fun getShowSearchTab(): Flow<Boolean>
    suspend fun putShowSearchTab(show: Boolean)

    /** Hide the edit buttons and Analyze / Refresh metadata on series and book pages (on by default). */
    fun getHideLibraryTools(): Flow<Boolean>
    suspend fun putHideLibraryTools(hide: Boolean)

    /** Browse loads more while scrolling (on) or shows page numbers (off). */
    fun getEndlessScroll(): Flow<Boolean>
    suspend fun putEndlessScroll(enabled: Boolean)

    fun getTextSize(): Flow<TextSize>
    suspend fun putTextSize(size: TextSize)

    fun getSettingsLayout(): Flow<SettingsLayout>
    suspend fun putSettingsLayout(layout: SettingsLayout)

    /** Size, format and file path on book pages. */
    fun getShowFileDetails(): Flow<Boolean>
    suspend fun putShowFileDetails(show: Boolean)

    fun getShowDeleted(): Flow<Boolean>
    suspend fun putShowDeleted(show: Boolean)

    fun getThemeSettings(): Flow<ThemeSettings>
    suspend fun putThemeSettings(settings: ThemeSettings)

    /**
     * fork: "Reset all to system defaults". Stays as it is: the server and user, plain HTTP (sign-ins may need it),
     * which libraries are switched on, the last book opened and the update check's record.
     */
    suspend fun resetToDefaults()
}

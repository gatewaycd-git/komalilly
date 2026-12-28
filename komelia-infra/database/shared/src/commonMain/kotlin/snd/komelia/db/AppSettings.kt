// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import snd.komelia.settings.model.TextSize
import snd.komelia.settings.model.AlphabetStripStyle
import kotlinx.serialization.Serializable
import snd.komelia.settings.model.AppTheme
import snd.komelia.settings.model.BooksLayout
import snd.komelia.settings.model.SettingsLayout
import snd.komelia.settings.model.ThemeSettings
import snd.komelia.updates.AppVersion
import kotlin.time.Instant

@Serializable
data class AppSettings(
    val username: String = "admin@example.org",
    val serverUrl: String = "http://localhost:25600",

    val cardWidth: Int = 170,
    val seriesPageLoadSize: Int = 20,
    val bookPageLoadSize: Int = 20,
    val bookListLayout: BooksLayout = BooksLayout.GRID,
    val appTheme: AppTheme = AppTheme.DARK,
    val theme: ThemeSettings = ThemeSettings(),
    /** Unavailable (deleted) books and series are hidden unless this is on. */
    val showDeleted: Boolean = false,
    /** Size, format and file path on book pages; hidden unless this is on. */
    val showFileDetails: Boolean = false,
    val settingsLayout: SettingsLayout = SettingsLayout.LIST,
    /** Browse loads more while scrolling; off shows page numbers. */
    val endlessScroll: Boolean = true,
    /** Edit buttons and Analyze / Refresh metadata are hidden unless this is off. */
    val hideLibraryTools: Boolean = true,
    /** Search button on the bottom bar; off because Browse already has search. */
    val showSearchTab: Boolean = false,
    /** Home's library (null or "" = all libraries). */
    val homeLibrary: String? = null,
    /** Browse's library ("" = all libraries, null = none picked yet: the first library). */
    val browseLibrary: String? = null,
    /**
     * The library button is only on Home and its choice applies to Browse too. On by default; off = separate
     * selectors.
     */
    val libraryButtonHomeOnly: Boolean = true,
    /** Experimental: the library menu ends with "+ Add local library". */
    val addLocalLibraryInMenu: Boolean = false,
    /** Hides the edit buttons on local libraries' series and books (Komga's have their own switch). */
    val hideLocalEditTools: Boolean = false,
    // fork: Komga libraries switched off in Accounts & libraries (hidden in this app only)
    val hiddenLibraries: Set<String> = emptySet(),
    // fork: "Count shows total books"; Library & browsing "A-Z strip in Browse"
    val seriesCountTotal: Boolean = false,
    val alphabetStrip: Boolean = true,
    // fork: the A-Z strip's look and Browse's "Split by letter" per tab (V40)
    val alphabetStripStyle: AlphabetStripStyle = AlphabetStripStyle.PILL,
    val splitSeriesByLetter: Boolean = false,
    val splitBooksByLetter: Boolean = false,
    // fork: card size as covers per row: slider position, its count, and keep-the-count (V42)
    val cardSizePosition: Float? = null,
    val cardCoverCount: Int? = null,
    val keepCoverCount: Boolean = false,
    /** fork: "Enable experimental features" (V50): the experimental switches are shown; off turns them all off. */
    val experimentalFeatures: Boolean = false,
    /** fork: Experimental "Gamer Mode" (V54): A, D and the spacebar in the comic reader on a computer. */
    val gamerMode: Boolean = false,

    /** The reader's Panels mode; one of the experimental features. */
    val panelsMode: Boolean = false,
    /** fork: the reader on a computer explained how pages turn (V54); it does so once. */
    val pageTurnHintShown: Boolean = false,
    /** fork: the same for the keys of Gamer Mode (V55), once too. */
    val gamerModeHintShown: Boolean = false,
    /** fork: the library menu has boxes to show several libraries at once (V51). */
    val chooseSeveralLibraries: Boolean = true,
    /** fork: the desktop sidebar is shown, and the servers and folders folded in it (V52). */
    val sidebarOpen: Boolean = true,
    val sidebarFolded: Set<String> = emptySet(),
    // fork: the last book opened in a reader, for Appearance's preview (V41)
    val lastOpenedBookId: String? = null,
    /** Lookups (genres, tags, publishers...) use Komga's /api/v2 endpoints; needs Komga 1.26.0 or later. */
    val useNewLookups: Boolean = true,
    /** fork: a sign-in service's session that ran out is renewed by itself (V56). */
    val renewSignIns: Boolean = true,
    val oldServersTold: Set<String> = emptySet(),
    /** Plain (unencrypted) http:// addresses may be used. Off by default; see PlainHttpGuard. */
    val allowPlainHttp: Boolean = false,
    /** fork: up to 256 MB of covers kept on the device instead of 64 MB (V43). */
    val largeCoverCache: Boolean = false,
    /** fork: "Find details" on (V44); off by default. */
    val findDetailsEnabled: Boolean = false,
    /** fork: the Find details sources switched on (V44), by FinderSource name; none until turned on by hand (V47). */
    val findDetailsSources: Set<String> = emptySet(),
    /** fork: Find details shows results the sources mark as adult ("Show sensitive results", V45); off by default. */
    val findDetailsSensitive: Boolean = false,
    val textSize: TextSize = TextSize.AUTO,
    /** Browse was last left on Books instead of Series; it reopens on the last chosen tab. */
    val browseShowsBooks: Boolean = false,

    val checkForUpdatesOnStartup: Boolean = true,
    val updateLastCheckedTimestamp: Instant? = null,
    val updateLastCheckedReleaseVersion: AppVersion? = null,
    val updateDismissedVersion: AppVersion? = null,
)

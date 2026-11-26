// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.tables

import org.jetbrains.exposed.v1.core.Table

object AppSettingsTable : Table("AppSettings") {
    val version = integer("version")
    val username = text("username")
    val serverUrl = text("serverUrl")
    val cardWidth = integer("card_width")
    val cardSizePosition = float("card_size_position").nullable()
    val cardCoverCount = integer("card_cover_count").nullable()
    val keepCoverCount = bool("keep_cover_count")
    val seriesPageLoadSize = integer("series_page_load_size")

    val bookPageLoadSize = integer("book_page_load_size")
    val bookListLayout = text("book_list_layout")
    val appTheme = text("app_theme")
    val themeMode = text("theme_mode")
    val themePalette = text("theme_palette")
    val themeCustomAccent = long("theme_custom_accent")
    val themeCustomBackground = text("theme_custom_background")
    val themeCustomSecondAccent = long("theme_custom_second_accent")
    val themeSecondAccent = bool("theme_second_accent")
    val themeSecondAccentChoice = text("theme_second_accent_choice")
    val themePaletteStrength = text("theme_palette_strength")
    val themeHeadingFont = text("theme_heading_font")
    val themeCorners = text("theme_corners")
    val themeSeparateInterfaceCorners = bool("theme_separate_interface_corners")
    val themeInterfaceCorners = text("theme_interface_corners")
    val themeBadgePosition = text("theme_badge_position")
    // the looks of all badges before each badge got its own (read when theme_badge_looks is empty)
    val themeBadgeLook = text("theme_badge_look")
    // "READ=SOLID,COUNT=OFF,..." and comma-separated orders; empty = defaults
    val themeBadgeLooks = text("theme_badge_looks").nullable()
    val themeBadgeOrderSplit = text("theme_badge_order_split").nullable()
    val themeBadgeOrderSide = text("theme_badge_order_side").nullable()
    val themeReaderFollows = bool("theme_reader_follows")
    val showDeleted = bool("show_deleted")
    val showFileDetails = bool("show_file_details")
    val settingsLayout = text("settings_layout")
    val endlessScroll = bool("endless_scroll")
    val hideLibraryTools = bool("hide_library_tools")
    val showSearchTab = bool("show_search_tab")
    val homeLibrary = text("home_library").nullable()
    val browseLibrary = text("browse_library").nullable()
    val libraryButtonHomeOnly = bool("library_button_home_only")
    val addLocalLibraryInMenu = bool("add_local_library_in_menu")
    val hideLocalEditTools = bool("hide_local_edit_tools")
    // library ids separated by commas (Komga ids have none)
    val hiddenLibraries = text("hidden_libraries").nullable()
    val seriesCountTotal = bool("series_count_total")
    val alphabetStrip = bool("alphabet_strip")
    val alphabetStripStyle = text("alphabet_strip_style")
    val splitSeriesByLetter = bool("split_series_by_letter")
    val splitBooksByLetter = bool("split_books_by_letter")
    val lastOpenedBookId = text("last_opened_book_id").nullable()
    val useNewLookups = bool("use_new_lookups")
    val allowPlainHttp = bool("allow_plain_http")
    val largeCoverCache = bool("large_cover_cache")
    val findDetailsEnabled = bool("find_details_enabled")
    // source names separated by commas
    val findDetailsSources = text("find_details_sources")
    val textSize = text("text_size")
    val themeCustomTextOnAccent = text("theme_custom_text_on_accent")
    // column named for the first version of this setting; holds Browse's last chosen tab (true = Books)
    val browseShowsBooks = bool("browse_default_books")

    val checkForUpdatesOnStartup = bool("check_for_updates_on_startup")

    //FIXME Android doesn't support JDBC 4.1.
    // timestamp field type uses java.sql.ResultSet.getObject(int columnIndex, Class<T> type)
    // which does not exist on Android. why???
    val updateLastCheckedTimestamp = text("update_last_checked_timestamp").nullable()
    val updateLastCheckedReleaseVersion = text("update_last_checked_release_version").nullable()
    val updateDismissedVersion = text("update_dismissed_version").nullable()

    override val primaryKey = PrimaryKey(version)
}
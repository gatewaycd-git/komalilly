// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.migrations

import io.github.snd_r.komelia.db.sqlite.sqlite.generated.resources.Res
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class AppMigrations : MigrationResourcesProvider() {

    private val migrations = listOf(
        "V1__initial_migration.sql",
        "V2__komga_webui_reader_settings.sql",
        "V3__exposed_migration.sql",
        "V4__settings_reorganisation.sql",
        "V5__color_correction.sql",
        "V6__eink_screen_flash.sql",
        "V7__reader_sampling_settings.sql",
        "V8__thumbnail_previews.sql",
        "V9__volume_keys_navigation.sql",
        "V10__komf_settings.sql",
        "V11__home_filters.sql",
        "V12__offline_mode.sql",
        "V13__komf_mangabaka.sql",
        "V14__browse_default_books.sql",
        "V15__preload_downloaded.sql",
        "V16__theme_settings.sql",
        "V17__show_deleted.sql",
        "V18__theme_text_on_accent.sql",
        "V19__show_file_details.sql",
        "V20__settings_layout.sql",
        "V21__endless_scroll.sql",
        "V22__hide_library_tools.sql",
        "V23__text_size.sql",
        "V24__search_tab.sql",
        "V25__library_choice.sql",
        "V26__library_button_home_only_default_on.sql",
        "V27__second_accent_choice.sql",
        "V28__palette_strength.sql",
        "V29__heading_font_and_corners.sql",
        "V30__use_new_lookups.sql",
        "V31__interface_corners.sql",
        "V32__allow_plain_http.sql",
        "V33__badge_position_and_look.sql",
        "V34__reader_swipe.sql",
        "V35__add_local_library_in_menu.sql",
        "V36__hide_local_edit_tools.sql",
        "V37__hidden_libraries.sql",
        "V38__badge_looks_and_orders.sql",
        "V39__series_count_total_and_alphabet_strip.sql",
        "V40__alphabet_strip_style_and_split.sql",
        "V41__last_opened_book.sql",
        "V42__card_size_by_count.sql",
        "V43__large_cover_cache.sql",
        "V44__find_details.sql",
        "V45__find_details_sensitive.sql",
        "V46__find_details_copies.sql",
        "V47__find_details_sources_off.sql",
        "V48__details_layout.sql",
        "V49__details_layout_slim.sql",
        "V50__experimental_features.sql",
        "V51__choose_several_libraries.sql",
        "V52__sidebar.sql",
        "V53__old_servers_told.sql",
        "V54__page_turning.sql",
        "V55__gamer_mode_hint.sql",
        "V56__renew_sign_ins.sql",
        // its column is no longer used: Panels mode has its switch in the reader. Kept, as it was already installed
        "V57__panels_mode.sql",
    )

    override suspend fun getMigration(name: String): ByteArray? {
        return try {
            Res.readBytes("files/migrations/app/$name")
        } catch (ignored: Exception) {
            currentCoroutineContext().ensureActive()
            null
        }
    }

    override suspend fun getMigrations(): Map<String, ByteArray> {
        return migrations.associateWith { Res.readBytes("files/migrations/app/$it") }
    }
}
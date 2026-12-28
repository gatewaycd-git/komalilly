// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.hub

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_language
import snd.komelia.ui.APP_LANGUAGES
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import org.jetbrains.compose.resources.pluralStringResource
import androidx.compose.runtime.remember
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.experimental_gamer_mode
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.experimental_panels_mode
import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.theme.cornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.*
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_add
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_libraries_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_libraries_intro_short
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_sum_local
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_sum_servers
import snd.komelia.offline.user.model.OfflineUser
import org.jetbrains.compose.resources.painterResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import snd.komelia.settings.model.SettingsLayout
import snd.komelia.settings.model.ThemeMode
import snd.komelia.ui.LocalOfflineAvailable
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.settings.navigation.SettingsNavigationViewModel
import snd.komelia.ui.theme.Palettes
import snd.webview.webviewIsAvailable

/** The Settings screen's view model, for section screens that need the hub's state or actions (logout, layout). */
val LocalSettingsNavigation = staticCompositionLocalOf<SettingsNavigationViewModel?> { null }

/** True while a section is shown in the right-hand pane of a two-pane Settings (tablets, desktop). */
val LocalSettingsInPane = staticCompositionLocalOf { false }

/** Sections shown to this user: Server only for admins online; Downloads & offline only where downloads exist. */
@Composable
fun visibleSections(vm: SettingsNavigationViewModel): List<SettingsSection> {
    val user = vm.user.collectAsState().value
    val offline = vm.offline.collectAsState().value
    val offlineAvailable = LocalOfflineAvailable.current
    val findDetailsAvailable = snd.komelia.ui.LocalFindDetailsAvailable.current
    return SettingsSection.entries.filter {
        when (it) {
            SettingsSection.OFFLINE -> offlineAvailable
            SettingsSection.FIND_DETAILS -> findDetailsAvailable
            else -> true
        }
    }
}

/** One line under each section: its current state, so it often doesn't need opening. */
@Composable
fun sectionSummary(section: SettingsSection, vm: SettingsNavigationViewModel): String {
    return when (section) {
        SettingsSection.APPEARANCE -> {
            val theme = vm.theme.collectAsState().value
            val mode = when (theme.mode) {
                ThemeMode.LIGHT -> stringResource(Res.string.appearance_mode_light)
                ThemeMode.DARK -> stringResource(Res.string.appearance_mode_dark)
                ThemeMode.BLACK -> stringResource(Res.string.appearance_mode_black)
                ThemeMode.SYSTEM -> stringResource(Res.string.appearance_mode_system)
            }
            stringResource(Res.string.settings_sum_two, mode, Palettes.of(theme).name)
        }

        SettingsSection.LIBRARY -> stringResource(
            Res.string.settings_sum_two,
            stringResource(
                if (vm.endlessScroll.collectAsState().value) Res.string.settings_sum_endless
                else Res.string.settings_sum_page_numbers
            ),
            stringResource(
                if (vm.showDeleted.collectAsState().value) Res.string.settings_sum_unavailable_shown
                else Res.string.settings_sum_unavailable_hidden
            )
        )

        SettingsSection.READING -> stringResource(
            if (webviewIsAvailable()) Res.string.settings_sum_reading else Res.string.settings_sum_reading_images
        )

        SettingsSection.OFFLINE -> stringResource(
            Res.string.settings_sum_two,
            stringResource(if (vm.wifiOnly.collectAsState().value) Res.string.settings_sum_wifi_only
                else Res.string.settings_sum_any_network),
            stringResource(if (vm.preferDownloads.collectAsState().value) Res.string.settings_sum_prefer_downloads
                else Res.string.settings_sum_stream)
        )

        SettingsSection.FIND_DETAILS -> {
            val names = vm.findDetailsSources.collectAsState().value
            val on = snd.komelia.ui.settings.finddetails.findDetailsSourceNames(names).joinToString(", ")
            when {
                !vm.findDetailsEnabled.collectAsState().value -> stringResource(Res.string.find_details_sum_off)
                on.isEmpty() -> stringResource(Res.string.find_details_sum_no_sources)
                else -> stringResource(Res.string.find_details_sum_on, on)
            }
        }

        SettingsSection.ACCOUNT -> {
            // the server (or Offline), then how many local libraries
            val user = vm.user.collectAsState().value
            val komga = when {
                user == null || user.id == OfflineUser.ROOT -> null
                vm.offline.collectAsState().value -> stringResource(Res.string.settings_sum_account_offline)
                else -> {
                    // fork (several servers, step 1): the server's name when it has one
                    val url = vm.serverUrl.collectAsState().value
                    val servers = vm.savedServers?.all?.collectAsState()?.value.orEmpty()
                    val signedIn = servers.count { it.signedIn }
                    if (signedIn > 1) pluralStringResource(Res.plurals.accounts_sum_servers, signedIn, signedIn)
                    else servers.firstOrNull { it.url == url }?.name
                        ?: url.substringAfter("://").substringBefore("/").ifBlank { null }
                }
            }
            val localCount = vm.localLibraryCounts.collectAsState().value?.first ?: 0
            val local =
                if (localCount == 0) null
                else pluralStringResource(Res.plurals.accounts_sum_local, localCount, localCount)
            val fallback = stringResource(Res.string.accounts_libraries_intro_short)
            listOfNotNull(komga, local).joinToString(" · ").ifEmpty { fallback }
        }

        SettingsSection.ADVANCED -> stringResource(Res.string.settings_sum_advanced)
    }
}

// ---------------------------------------------------------------- the list of sections

/**
 * Sections grouped into App / Content / Server / Advanced, each with an icon and its current state. With [search]
 * a search box over every setting sits on top; while it has text its hits take the list's place.
 */
@Composable
fun SettingsHubList(
    vm: SettingsNavigationViewModel,
    selected: SettingsSection?,
    onOpen: (SettingsSection) -> Unit,
    modifier: Modifier = Modifier,
    search: Boolean = false,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val sections = visibleSections(vm)
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp)) {
        if (search) OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(Res.string.settings_search_hint)) },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
            shape = cornerShape(24.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
        if (search && query.isNotBlank()) SearchHits(query.trim(), sections) {
            // the keyboard would stay over the section just opened
            focusManager.clearFocus()
            onOpen(it)
        }
        else SectionGroups(vm, sections, selected, onOpen)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SectionGroups(
    vm: SettingsNavigationViewModel,
    sections: List<SettingsSection>,
    selected: SettingsSection?,
    onOpen: (SettingsSection) -> Unit,
) {
    val groups = listOf(
        Res.string.settings_group_app to listOf(
            SettingsSection.APPEARANCE, SettingsSection.LIBRARY,
            SettingsSection.READING, SettingsSection.OFFLINE,
        ),
        Res.string.settings_group_content to listOf(SettingsSection.ACCOUNT, SettingsSection.FIND_DETAILS),
        Res.string.settings_section_advanced to listOf(SettingsSection.ADVANCED),
    )
    groups.forEach { (label, members) ->
        val shown = members.filter { it in sections }
        if (shown.isEmpty()) return@forEach
        GroupLabel(stringResource(label))
        HubGroup {
            shown.forEachIndexed { i, section ->
                if (i > 0) RowDivider()
                SectionRow(section, sectionSummary(section, vm), selected == section) { onOpen(section) }
            }
        }
    }
}

// ---------------------------------------------------------------- search in Settings

private data class SearchEntry(val section: SettingsSection, val label: String)

@Composable
private fun SearchHits(query: String, sections: List<SettingsSection>, onOpen: (SettingsSection) -> Unit) {
    val hits = searchIndex().filter { it.section in sections && it.label.contains(query, ignoreCase = true) }
    Spacer(Modifier.height(10.dp))
    if (hits.isEmpty()) {
        Text(
            stringResource(Res.string.settings_search_none, query),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
    } else HubGroup {
        hits.forEachIndexed { i, hit ->
            if (i > 0) RowDivider()
            HubRow(
                title = hit.label,
                overline = stringResource(hit.section.title),
                onClick = { onOpen(hit.section) },
            )
        }
    }
}

@Composable
private fun searchIndex(): List<SearchEntry> {
    val factory = LocalViewModelFactory.current
    val isServerAdmin = remember { factory.getAdminServers() }.collectAsState(emptySet()).value.isNotEmpty()
    val isDesktop = LocalPlatform.current == PlatformType.DESKTOP
    fun e(section: SettingsSection, vararg labels: String) = labels.map { SearchEntry(section, it) }
    return buildList {
        addAll(e(SettingsSection.APPEARANCE, stringResource(Res.string.settings_navigation_appearance),
            stringResource(Res.string.appearance_mode), stringResource(Res.string.appearance_palette),
            stringResource(Res.string.appearance_custom_colours), stringResource(Res.string.appearance_second_accent),
            stringResource(Res.string.appearance_reader_follows), stringResource(Res.string.appearance_text_on_accent),
            stringResource(Res.string.appearance_text_size), stringResource(Res.string.appearance_card_layout),
            stringResource(Res.string.appearance_keep_cover_count), stringResource(Res.string.appearance_corners),
            stringResource(Res.string.appearance_interface_corners),
            stringResource(Res.string.appearance_details_layout),
            stringResource(Res.string.appearance_badge_options),
            stringResource(Res.string.appearance_series_count_total)))
        if (APP_LANGUAGES.size > 1) {
            addAll(e(SettingsSection.APPEARANCE, stringResource(Res.string.appearance_language)))
        }
        addAll(e(SettingsSection.ACCOUNT, stringResource(Res.string.accounts_libraries_title),
            stringResource(Res.string.local_libraries_title), stringResource(Res.string.local_libraries_add)))
        addAll(e(SettingsSection.LIBRARY, stringResource(Res.string.settings_endless_scroll),
            stringResource(Res.string.settings_hide_library_tools),
            stringResource(Res.string.appearance_show_deleted), stringResource(
                Res.string.appearance_show_file_details
            )))
        addAll(e(SettingsSection.READING, stringResource(Res.string.settings_search_page_previews),
            stringResource(Res.string.settings_image_controls_double_tap),
            stringResource(Res.string.settings_image_volume_key_navigation), stringResource(
                Res.string.settings_image_preload_downloaded
            ),
            stringResource(Res.string.settings_image_clear_cache), stringResource(
                Res.string.settings_navigation_epub_reader
            )))
        addAll(e(SettingsSection.OFFLINE, stringResource(Res.string.settings_offline_mode_wifi_only),
            stringResource(Res.string.settings_offline_mode_prefer_local_content), stringResource(
                Res.string.settings_offline_mode_check_outdated
            ),
            stringResource(Res.string.settings_offline_mode_auto_offline), stringResource(
                Res.string.settings_offline_mode_storage_location
            ),
            stringResource(Res.string.downloads_title), stringResource(Res.string.storage_title),
            stringResource(Res.string.settings_account_offline_accounts)))
        addAll(e(SettingsSection.FIND_DETAILS, stringResource(Res.string.find_details_title),
            stringResource(Res.string.find_details_switch), stringResource(Res.string.find_details_key_label)))
        addAll(e(SettingsSection.ACCOUNT, stringResource(Res.string.settings_navigation_my_account),
            stringResource(Res.string.settings_navigation_my_auth_activity),
            stringResource(Res.string.settings_offline_mode_switch),
            stringResource(Res.string.settings_navigation_log_out),
            stringResource(Res.string.settings_use_new_lookups),
            stringResource(Res.string.settings_renew_sign_ins),
            stringResource(Res.string.settings_allow_plain_http)))
        // a server's settings are on its card, for its admins
        if (isServerAdmin) addAll(e(SettingsSection.ACCOUNT,
            stringResource(Res.string.settings_navigation_server_settings),
            stringResource(Res.string.settings_navigation_server_users), stringResource(
                Res.string.settings_navigation_server_media_management
            ),
            stringResource(Res.string.settings_navigation_server_auth_activity), stringResource(
                Res.string.settings_navigation_announcements
            )))
        addAll(e(SettingsSection.ADVANCED, stringResource(Res.string.experimental_title),
            stringResource(Res.string.experimental_enable), stringResource(Res.string.settings_reset_all),
            stringResource(Res.string.experimental_keep_next), stringResource(Res.string.settings_search_in_settings),
            stringResource(Res.string.settings_show_search_tab),
            stringResource(Res.string.experimental_separate_library_selectors),
            stringResource(Res.string.experimental_panels_mode),
            stringResource(Res.string.experimental_add_local_library_in_menu),
            stringResource(Res.string.settings_advanced_logs), stringResource(Res.string.settings_advanced_about),
            stringResource(Res.string.faults_title), stringResource(Res.string.oss_title)))
        if (isDesktop) addAll(e(SettingsSection.ADVANCED, stringResource(Res.string.experimental_gamer_mode)))
    }
}

/** The hub for [layout]: the grouped list, with or without the search box. */
@Composable
fun SettingsHubForLayout(
    layout: SettingsLayout,
    vm: SettingsNavigationViewModel,
    selected: SettingsSection?,
    onOpen: (SettingsSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsHubList(vm, selected, onOpen, modifier, search = layout == SettingsLayout.SEARCH)
}

// ---------------------------------------------------------------- building blocks (also used by section screens)

@Composable
fun GroupLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 6.dp),
    )
}

@Composable
fun HubGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = cornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, cornerShape(14.dp)),
    ) { Column(content = content) }
}

@Composable
fun RowDivider() = Box(
    Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(
        MaterialTheme.colorScheme.outlineVariant
    )
)

/** fork: a switch inside a [HubGroup]: title, its whole description under it, the switch on the right. */
@Composable
fun HubSwitchRow(
    title: String,
    description: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled) { onCheckedChange(!checked) }.cursorForHand()
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title)
            if (description != null) Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.cursorForHand(),
        )
    }
}

/** fork: one choice out of several inside a [HubGroup], with a radio button in front. */
@Composable
fun HubChoiceRow(title: String, description: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).cursorForHand()
            .padding(start = 4.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.weight(1f)) {
            Text(title)
            if (description != null) Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** fork: a title, its whole description and a button (or other control) on the right, inside a [HubGroup]. */
@Composable
fun HubActionRow(title: String, description: String?, action: @Composable () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title)
            if (description != null) Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        action()
    }
}

/** fork: free content inside a [HubGroup] (fields, explanations, buttons), with the rows' side padding. */
@Composable
fun HubPanel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        content = content,
    )
}

@Composable
private fun SectionRow(section: SettingsSection, summary: String, selected: Boolean, onClick: () -> Unit) {
    HubRow(
        title = stringResource(section.title),
        description = summary,
        icon = section.icon,
        selected = selected,
        onClick = onClick,
    )
}

/**
 * A tappable settings row: optional icon tile, title (with badge), a line under it, an optional value, and a
 * chevron.
 */
@Composable
fun HubRow(
    title: String,
    onClick: (() -> Unit)?,
    description: String? = null,
    overline: String? = null,
    value: String? = null,
    icon: ImageVector? = null,
    badge: String? = null,
    selected: Boolean = false,
    danger: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val background = if (selected) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLow
    val content = when {
        danger -> MaterialTheme.colorScheme.error
        selected -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val muted = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
        else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().background(background)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick).cursorForHand() else Modifier)
            .heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        if (icon != null) {
            Box(
                Modifier.size(36.dp).clip(cornerShape(10.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp)) }
        }
        Column(Modifier.weight(1f)) {
            if (overline != null) Text(overline, style = MaterialTheme.typography.labelSmall, color = muted)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = content, fontWeight = if (danger) FontWeight.Medium else null)
                if (badge != null) {
                    Text(
                        badge.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = muted,
                        modifier = Modifier.padding(start = 8.dp).clip(cornerShape(5.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant).padding(
                                horizontal = 6.dp,
                                vertical = 1.dp
                            ),
                    )
                }
            }
            if (description != null) Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (value != null) Text(value, color = muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        trailing?.invoke()
        if (onClick != null && !danger) Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = muted, modifier = Modifier.width(20.dp)
        )
    }
}

/** A small dot shown next to a row title (e.g. media errors). */
@Composable
fun ErrorDot() = Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error))

/** fork: the Komalilly mark, the lily bud cut out of an accent-coloured disc (as on the welcome screen). */
@Composable
fun KomalillyMark(modifier: Modifier = Modifier) {
    Box(modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primary)) {
        Icon(
            painterResource(Res.drawable.komalilly_mark),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.matchParentSize(),
        )
    }
}

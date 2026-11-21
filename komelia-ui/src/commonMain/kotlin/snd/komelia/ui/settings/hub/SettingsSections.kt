// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.hub

import snd.komelia.settings.model.AlphabetStripStyle
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_alphabet_strip_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_alphabet_strip
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.experimental_series_count_total_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.experimental_series_count_total
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.experimental_keep_cover_count
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.experimental_keep_cover_count_desc
import snd.komelia.ui.settings.offline.OfflineSettingsViewModel
import snd.komelia.ui.settings.about.OpenSourceLicensesScreen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_hide_local_edit_tools_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_hide_local_edit_tools
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.experimental_add_local_library_in_menu_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.experimental_add_local_library_in_menu
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.oss_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.oss_row_desc
import snd.komelia.http.needsPlainHttp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_allow_plain_http
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_allow_plain_http_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_allow_plain_http_off_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_allow_plain_http_off_body
import androidx.compose.foundation.layout.size
import snd.komelia.ui.common.cards.BookImageCard
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import snd.komelia.settings.model.SettingsLayout
import snd.komelia.ui.LoadState
import snd.komelia.ui.LocalOfflineAvailable
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.common.components.LoadingMaxSizeIndicator
import snd.komelia.ui.dialogs.ConfirmationDialog
import snd.komelia.ui.common.components.ErrorContent
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.settings.SettingsScreenContainer
import snd.komelia.ui.settings.account.AccountSettingsScreen
import snd.komelia.ui.settings.analysis.MediaAnalysisScreen
import snd.komelia.ui.settings.announcements.AnnouncementsScreen
import snd.komelia.ui.settings.authactivity.AuthenticationActivityScreen
import snd.komelia.ui.settings.epub.EpubReaderSettingsContent
import snd.komelia.ui.settings.imagereader.ImageReaderSettingsContent
import snd.komelia.ui.settings.komf.general.KomfSettingsScreen
import snd.komelia.ui.settings.komf.jobs.KomfJobsScreen
import snd.komelia.ui.settings.komf.mangabaka.KomfMangaBakaSettingsScreen
import snd.komelia.ui.settings.komf.notifications.KomfNotificationSettingsScreen
import snd.komelia.ui.settings.komf.processing.KomfProcessingSettingsScreen
import snd.komelia.ui.settings.komf.providers.KomfProvidersSettingsScreen
import snd.komelia.ui.settings.navigation.SettingsNavigationViewModel
import snd.komelia.ui.settings.offline.downloads.DownloadsScreen
import snd.komelia.ui.settings.offline.downloads.KomgaCopySwitch
import snd.komelia.ui.settings.offline.downloads.OfflineDownloadsContent
import snd.komelia.ui.settings.offline.logs.OfflineLogsContent
import snd.komelia.ui.settings.offline.storage.StorageScreen
import snd.komelia.ui.settings.offline.users.OfflineUserSettingsContent
import snd.komelia.ui.settings.server.ServerSettingsScreen
import snd.komelia.ui.settings.users.UsersScreen
import snd.komelia.updates.AppVersion
import snd.komf.api.MediaServer.KOMGA
import snd.webview.webviewIsAvailable
import kotlin.math.roundToInt

/** The Settings view model for a section screen: pushed on phones, so it can't rely on the hub's instance. */
@Composable
internal fun Screen.rememberSettingsVm(): SettingsNavigationViewModel {
    val navigator = LocalNavigator.currentOrThrow
    val root = remember(navigator) { generateSequence(navigator) { it.parent }.last() }
    val factory = LocalViewModelFactory.current
    return rememberScreenModel { factory.getSettingsNavigationViewModel(root) }
}

@Composable
private fun SwitchRow(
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
                description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme
                    .onSurfaceVariant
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

// ---------------------------------------------------------------- Library & browsing

/** What lists and book pages show (card size is in Appearance > Style). */
class LibrarySettingsScreen : Screen {
    @Composable
    override fun Content() {
        val vm = rememberSettingsVm()
        SettingsScreenContainer(stringResource(Res.string.settings_section_library)) {
            HubGroup {
                SwitchRow(
                    stringResource(Res.string.settings_endless_scroll),
                    stringResource(Res.string.settings_endless_scroll_desc),
                    vm.endlessScroll.collectAsState().value,
                    { vm.setEndlessScroll(it) },
                )
                RowDivider()
                SwitchRow(
                    stringResource(Res.string.settings_hide_library_tools),
                    stringResource(Res.string.settings_hide_library_tools_desc),
                    vm.hideLibraryTools.collectAsState().value,
                    { vm.setHideLibraryTools(it) },
                )
                if (LocalOfflineAvailable.current) {
                    RowDivider()
                    SwitchRow(
                        stringResource(Res.string.settings_hide_local_edit_tools),
                        stringResource(Res.string.settings_hide_local_edit_tools_desc),
                        vm.hideLocalEditTools.collectAsState().value,
                        { vm.setHideLocalEditTools(it) },
                    )
                }
                RowDivider()
                SwitchRow(
                    stringResource(Res.string.settings_alphabet_strip),
                    stringResource(Res.string.settings_alphabet_strip_desc),
                    vm.alphabetStrip.collectAsState().value,
                    { vm.setAlphabetStrip(it) },
                )
                // its look, only while it's on
                if (vm.alphabetStrip.collectAsState().value) {
                    val style = vm.alphabetStripStyle.collectAsState().value
                    Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp)) {
                        Text(stringResource(Res.string.settings_alphabet_strip_style))
                        Text(
                            stringResource(
                                if (style == AlphabetStripStyle.PILL) Res.string.settings_alphabet_strip_style_pill_desc
                                else Res.string.settings_alphabet_strip_style_thumb_desc
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            listOf(
                                AlphabetStripStyle.PILL to Res.string.settings_alphabet_strip_style_pill,
                                AlphabetStripStyle.THUMB to Res.string.settings_alphabet_strip_style_thumb,
                            ).forEach { (option, label) ->
                                FilterChip(
                                    selected = style == option,
                                    onClick = { vm.setAlphabetStripStyle(option) },
                                    label = { Text(stringResource(label)) },
                                    modifier = Modifier.cursorForHand(),
                                )
                            }
                        }
                    }
                }
                RowDivider()
                SwitchRow(
                    stringResource(Res.string.appearance_show_deleted),
                    stringResource(Res.string.appearance_show_deleted_desc),
                    vm.showDeleted.collectAsState().value,
                    { vm.setShowDeleted(it) },
                )
                RowDivider()
                SwitchRow(
                    stringResource(Res.string.appearance_show_file_details),
                    stringResource(Res.string.appearance_show_file_details_desc),
                    vm.showFileDetails.collectAsState().value,
                    { vm.setShowFileDetails(it) },
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Reading

/** Image reader and EPUB reader settings on one screen. */
class ReadingSettingsScreen : Screen {
    @Composable
    override fun Content() {
        val factory = LocalViewModelFactory.current
        val imageVm = rememberScreenModel { factory.getImageReaderSettingsViewModel() }
        LaunchedEffect(Unit) { imageVm.initialize() }
        val epubAvailable = webviewIsAvailable()
        val epubVm = if (epubAvailable) rememberScreenModel { factory.getEpubReaderSettingsViewModel() } else null
        LaunchedEffect(Unit) { epubVm?.initialize() }

        SettingsScreenContainer(stringResource(Res.string.settings_section_reading)) {
            GroupLabel(stringResource(Res.string.settings_reading_images))
            ImageReaderSettingsContent(
                loadThumbnailPreviews = imageVm.loadThumbnailsPreview.collectAsState().value,
                onLoadThumbnailPreviewsChange = imageVm::onLoadThumbnailsPreviewChange,
                volumeKeysNavigation = imageVm.volumeKeysNavigation.collectAsState().value,
                onVolumeKeysNavigationChange = imageVm::onVolumeKeysNavigationChange,
                preloadDownloaded = imageVm.preloadDownloaded.collectAsState().value,
                onPreloadDownloadedChange = imageVm::onPreloadDownloadedChange,
                swipeToTurnPages = imageVm.swipeToTurnPages.collectAsState().value,
                onSwipeToTurnPagesChange = imageVm::onSwipeToTurnPagesChange,
                onCacheClear = imageVm::onClearImageCache,
                onnxRuntimeSettingsState = imageVm.onnxRuntimeSettingsState,
            )
            if (epubVm != null) {
                GroupLabel(stringResource(Res.string.settings_reading_epub))
                when (val result = epubVm.state.collectAsState().value) {
                    is LoadState.Error -> ErrorContent(result.exception)
                    LoadState.Uninitialized, LoadState.Loading -> LoadingMaxSizeIndicator()
                    is LoadState.Success<Unit> -> EpubReaderSettingsContent(
                        epubVm.selectedEpubReader.collectAsState().value,
                        epubVm::onSelectedTypeChange
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Downloads & offline

/** Everything about downloads and reading without the server, with the queue and storage one tap away. */
class DownloadsOfflineSettingsScreen : Screen {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val factory = LocalViewModelFactory.current
        val vm = rememberScreenModel { factory.getOfflineModeSettingsViewModel() }
        LaunchedEffect(Unit) { vm.initialize(navigator) }

        SettingsScreenContainer(stringResource(Res.string.settings_section_offline)) {
            GroupLabel(stringResource(Res.string.settings_offline_section_now))
            HubGroup {
                HubRow(stringResource(Res.string.downloads_title), onClick = { navigator.push(DownloadsScreen()) })
                RowDivider()
                HubRow(stringResource(Res.string.storage_title), onClick = { navigator.push(StorageScreen()) })
                // fork: only when there is more than the signed-in account to manage
                if (vm.usersState.othersStored.collectAsState(false).value) {
                    RowDivider()
                    HubRow(
                        stringResource(Res.string.settings_account_offline_accounts),
                        description = stringResource(Res.string.settings_account_offline_accounts_desc),
                        onClick = { navigator.push(OfflineAccountsScreen()) },
                    )
                }
            }
            GroupLabel(stringResource(Res.string.settings_offline_section_options))
            val state = vm.downloadsSate
            OfflineDownloadsContent(
                preferLocalContent = state.preferLocalContent.collectAsState().value,
                onPreferLocalContentChange = state::onPreferLocalContentChange,
                checkOutdatedDownloads = state.checkOutdatedDownloads.collectAsState().value,
                onCheckOutdatedDownloadsChange = state::onCheckOutdatedDownloadsChange,
                wifiOnlyDownloads = state.wifiOnlyDownloads.collectAsState(true).value,
                onWifiOnlyDownloadsChange = state::onWifiOnlyDownloadsChange,
                autoOfflineOnStartup = state.autoOfflineOnStartup.collectAsState().value,
                onAutoOfflineOnStartupChange = state::onAutoOfflineOnStartupChange,
                serverUnreachableTimeout = state.serverUnreachableTimeout.collectAsState().value,
                onServerUnreachableTimeoutChange = state::onServerUnreachableTimeoutChange,
                storageLocation = state.storageLocation.collectAsState().value,
                onStorageLocationChange = state::onStorageLocationChange,
                onStorageLocationReset = state::onStorageLocationReset,
                moveDownloads = state.moveDownloadsOnLocationChange.collectAsState().value,
                onMoveDownloadsChange = state::onMoveDownloadsOnLocationChange,
                moveProgress = state.moveProgress.collectAsState().value
            )
            KomgaCopySwitch(
                enabled = vm.komgaCopyEnabled.collectAsState().value,
                onChange = vm::onKomgaCopyChange,
                progress = vm.komgaCopyProgress?.collectAsState()?.value,
            )
        }
    }
}

/**
 * Downloads & offline > Accounts on this device: other accounts' and servers' data kept here, to sign in offline as
 * another account or delete what's left (was Account > Offline accounts; before that Offline Mode > Users).
 */
class OfflineAccountsScreen : Screen {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val factory = LocalViewModelFactory.current
        val vm = rememberScreenModel { factory.getOfflineModeSettingsViewModel() }
        LaunchedEffect(Unit) { vm.initialize(navigator) }
        SettingsScreenContainer(stringResource(Res.string.settings_account_offline_accounts)) {
            val users = vm.usersState
            OfflineUserSettingsContent(
                loginAs = users::loginAs,
                serverUsers = users.offlineUsers.collectAsState().value,
                onServerDelete = users::onServerDelete,
                onUserDelete = users::onUserDelete,
            )
        }
    }
}

/** Advanced > Download and sync logs (was Offline Mode > Logs). */
class OfflineLogsScreen : Screen {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val factory = LocalViewModelFactory.current
        val vm = rememberScreenModel { factory.getOfflineModeSettingsViewModel() }
        LaunchedEffect(Unit) { vm.initialize(navigator) }
        SettingsScreenContainer(stringResource(Res.string.settings_advanced_logs)) {
            val state = vm.logsState
            OfflineLogsContent(
                logs = state.logs.collectAsState().value,
                totalPages = state.totalPages.collectAsState().value,
                currentPage = state.pageNumber.collectAsState().value,
                onPageChange = state::onPageChange,
                selectedTab = state.tab.collectAsState().value,
                onTabSelect = state::onTabChange,
                onDelete = state::onLogsDelete
            )
        }
    }
}

// ---------------------------------------------------------------- Account

/**
 * fork: Account > Offline mode. On reads this account's downloads and kept data only; off is Go online, which asks
 * the server first and stays offline (the switch springs back) when it doesn't answer.
 */
@Composable
private fun OfflineModeSwitch(vm: OfflineSettingsViewModel) {
    val navigator = LocalNavigator.currentOrThrow
    LaunchedEffect(Unit) { vm.initialize(navigator) }
    val users = vm.usersState
    val offline = users.isOffline.collectAsState(false).value
    val canGoOffline = users.canGoOffline.collectAsState(false).value
    SwitchRow(
        stringResource(Res.string.settings_offline_mode_switch),
        if (offline || canGoOffline) stringResource(Res.string.settings_offline_mode_switch_desc)
        else stringResource(Res.string.settings_offline_mode_switch_unavailable),
        checked = offline,
        onCheckedChange = users::setOffline,
        enabled = offline || canGoOffline,
    )
}

/** Who you're signed in as, your account pages and logging out, and the account's switches. */
class AccountHubScreen : Screen {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val vm = rememberSettingsVm()
        val offline = vm.offline.collectAsState().value
        val user = vm.user.collectAsState().value
        val offlineAvailable = LocalOfflineAvailable.current
        val factory = LocalViewModelFactory.current
        // only apps with offline support (not the web app) have the Offline mode switch
        val offlineVm =
            if (offlineAvailable) rememberScreenModel { factory.getOfflineModeSettingsViewModel() } else null
        var confirmLogout by remember { mutableStateOf(false) }
        var confirmPlainHttpOff by remember { mutableStateOf(false) }

        SettingsScreenContainer(stringResource(Res.string.settings_section_account)) {
            HubGroup {
                HubRow(
                    title = user?.email ?: stringResource(Res.string.settings_section_account),
                    description = if (offline) stringResource(Res.string.settings_account_offline_mode)
                    else stringResource(Res.string.settings_account_signed_in, vm.serverUrl.collectAsState().value),
                    onClick = null,
                )
            }
            Spacer(Modifier.height(10.dp))
            HubGroup {
                if (!offline) {
                    HubRow(
                        stringResource(Res.string.settings_navigation_my_account),
                        onClick = { navigator.push(AccountSettingsScreen()) }
                    )
                    RowDivider()
                    HubRow(
                        stringResource(Res.string.settings_navigation_my_auth_activity),
                        onClick = { navigator.push(AuthenticationActivityScreen(true)) }
                    )
                    RowDivider()
                }
                HubRow(
                    stringResource(Res.string.settings_navigation_log_out),
                    onClick = { confirmLogout = true },
                    danger = true
                )
            }
            // which of Komga's lookups the filters use: the newer ones are the only ones Komga 2.0 has
            Spacer(Modifier.height(10.dp))
            HubGroup {
                SwitchRow(
                    stringResource(Res.string.settings_use_new_lookups),
                    stringResource(Res.string.settings_use_new_lookups_desc),
                    vm.useNewLookups.collectAsState().value,
                    { vm.setUseNewLookups(it) },
                )
                // plain http:// is refused unless this is on; turning it off with an http:// server logs out
                RowDivider()
                val serverUrl = vm.serverUrl.collectAsState().value
                SwitchRow(
                    stringResource(Res.string.settings_allow_plain_http),
                    stringResource(Res.string.settings_allow_plain_http_desc),
                    vm.allowPlainHttp.collectAsState().value,
                    { allow ->
                        if (!allow && needsPlainHttp(serverUrl)) confirmPlainHttpOff = true
                        else vm.setAllowPlainHttp(allow)
                    },
                )
                if (offlineVm != null) {
                    RowDivider()
                    OfflineModeSwitch(offlineVm)
                }
            }
        }
        if (confirmPlainHttpOff) {
            ConfirmationDialog(
                title = stringResource(Res.string.settings_allow_plain_http_off_title),
                body = stringResource(
                    Res.string.settings_allow_plain_http_off_body,
                    vm.serverUrl.collectAsState().value,
                ),
                buttonConfirm = stringResource(Res.string.settings_navigation_log_out),
                buttonConfirmColor = MaterialTheme.colorScheme.errorContainer,
                onDialogConfirm = {
                    vm.setAllowPlainHttp(false)
                    vm.logout()
                },
                onDialogDismiss = { confirmPlainHttpOff = false },
            )
        }
        if (confirmLogout) {
            ConfirmationDialog(
                title = stringResource(Res.string.settings_navigation_log_out),
                body = stringResource(Res.string.settings_navigation_log_out_confirm),
                buttonConfirm = stringResource(Res.string.settings_navigation_log_out),
                buttonConfirmColor = MaterialTheme.colorScheme.errorContainer,
                onDialogConfirm = vm::logout,
                onDialogDismiss = { confirmLogout = false },
            )
        }
    }
}

// ---------------------------------------------------------------- Server (admins)

/** Server administration and Komf, one level down from the hub. */
class ServerHubScreen : Screen {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val vm = rememberSettingsVm()
        LaunchedEffect(Unit) { vm.initialize() }
        val komfEnabled = vm.komfEnabledFlow.collectAsState().value

        SettingsScreenContainer(stringResource(Res.string.settings_section_server)) {
            HubGroup {
                HubRow(
                    stringResource(Res.string.settings_navigation_server_general),
                    onClick = { navigator.push(ServerSettingsScreen()) }
                )
                RowDivider()
                HubRow(
                    stringResource(Res.string.settings_navigation_server_users),
                    onClick = { navigator.push(UsersScreen()) }
                )
                RowDivider()
                HubRow(
                    stringResource(Res.string.settings_navigation_server_media_management),
                    onClick = { navigator.push(MediaAnalysisScreen()) },
                    value = if (vm.hasMediaErrors) "!" else null,
                )
                RowDivider()
                HubRow(
                    stringResource(Res.string.settings_navigation_server_auth_activity),
                    onClick = { navigator.push(AuthenticationActivityScreen(false)) }
                )
                RowDivider()
                HubRow(
                    stringResource(Res.string.settings_navigation_announcements),
                    onClick = { navigator.push(AnnouncementsScreen()) }
                )
            }
            GroupLabel(stringResource(Res.string.settings_navigation_komf_settings))
            HubGroup {
                HubRow(
                    stringResource(Res.string.settings_navigation_komf_connection),
                    onClick = { navigator.push(KomfSettingsScreen()) }
                )
                if (komfEnabled) {
                    RowDivider()
                    HubRow("MangaBaka (Beta)", onClick = { navigator.push(KomfMangaBakaSettingsScreen()) })
                    RowDivider()
                    HubRow(
                        stringResource(Res.string.settings_navigation_komf_processing),
                        onClick = { navigator.push(KomfProcessingSettingsScreen(KOMGA)) }
                    )
                    RowDivider()
                    HubRow(
                        stringResource(Res.string.settings_navigation_komf_providers),
                        onClick = { navigator.push(KomfProvidersSettingsScreen()) }
                    )
                    RowDivider()
                    HubRow(
                        stringResource(Res.string.settings_navigation_komf_notifications),
                        onClick = { navigator.push(KomfNotificationSettingsScreen()) }
                    )
                    RowDivider()
                    HubRow(
                        stringResource(Res.string.settings_navigation_komf_jobs),
                        onClick = { navigator.push(KomfJobsScreen()) }
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Advanced

/** Experimental features (including the Settings layout), logs, updates and the version. */
class AdvancedSettingsScreen : Screen {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val vm = rememberSettingsVm()
        val keepNext = LocalViewModelFactory.current.getKeepNextDownloader()
        val offlineAvailable = LocalOfflineAvailable.current
        val factory = LocalViewModelFactory.current
        val imageVm = rememberScreenModel { factory.getImageReaderSettingsViewModel() }
        LaunchedEffect(Unit) { imageVm.initialize() }

        SettingsScreenContainer(stringResource(Res.string.settings_section_advanced)) {
            GroupLabel(stringResource(Res.string.experimental_title))
            Text(
                stringResource(Res.string.experimental_intro),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
            )
            HubGroup {
                // a search box and quick toggles on top of Settings
                SwitchRow(
                    stringResource(Res.string.settings_search_in_settings),
                    stringResource(Res.string.settings_search_in_settings_desc),
                    vm.layout.collectAsState().value == SettingsLayout.SEARCH,
                    { vm.setLayout(if (it) SettingsLayout.SEARCH else SettingsLayout.LIST) },
                )
                RowDivider()
                SwitchRow(
                    stringResource(Res.string.experimental_separate_library_selectors),
                    stringResource(Res.string.experimental_separate_library_selectors_desc),
                    // stored the other way round: the library button only on Home is the default
                    !vm.libraryButtonHomeOnly.collectAsState().value,
                    { vm.setLibraryButtonHomeOnly(!it) },
                )
                if (LocalOfflineAvailable.current) {
                    RowDivider()
                    SwitchRow(
                        stringResource(Res.string.experimental_add_local_library_in_menu),
                        stringResource(Res.string.experimental_add_local_library_in_menu_desc),
                        vm.addLocalLibraryInMenu.collectAsState().value,
                        { vm.setAddLocalLibraryInMenu(it) },
                    )
                }
                RowDivider()
                SwitchRow(
                    stringResource(Res.string.experimental_series_count_total),
                    stringResource(Res.string.experimental_series_count_total_desc),
                    vm.seriesCountTotal.collectAsState().value,
                    { vm.setSeriesCountTotal(it) },
                )
                // Appearance > Card width: on a screen change keep the covers per row instead of their size
                RowDivider()
                SwitchRow(
                    stringResource(Res.string.experimental_keep_cover_count),
                    stringResource(Res.string.experimental_keep_cover_count_desc),
                    vm.keepCoverCount.collectAsState().value,
                    { vm.setKeepCoverCount(it) },
                )
                RowDivider()
                SwitchRow(
                    stringResource(Res.string.experimental_interface_corners),
                    stringResource(Res.string.experimental_interface_corners_desc),
                    vm.theme.collectAsState().value.separateInterfaceCorners,
                    { vm.setSeparateInterfaceCorners(it) },
                )
                // the original app's Search tab: kept as an option, off by default
                RowDivider()
                SwitchRow(
                    stringResource(Res.string.settings_show_search_tab),
                    stringResource(Res.string.settings_show_search_tab_desc),
                    vm.showSearchTab.collectAsState().value,
                    { vm.setShowSearchTab(it) },
                )
                // comics: a tap in the middle can turn into a swipe; open the controls on purpose instead
                RowDivider()
                SwitchRow(
                    stringResource(Res.string.experimental_reader_controls_double_tap),
                    stringResource(Res.string.experimental_reader_controls_double_tap_desc),
                    imageVm.controlsByDoubleTap.collectAsState().value,
                    imageVm::onControlsByDoubleTapChange,
                )
                if (keepNext != null) {
                    RowDivider()
                    SwitchRow(
                        stringResource(Res.string.experimental_keep_next),
                        stringResource(Res.string.experimental_keep_next_description),
                        keepNext.enabled.collectAsState().value,
                        keepNext::setEnabled,
                    )
                }
            }
            GroupLabel(stringResource(Res.string.settings_advanced_about))
            HubGroup {
                if (offlineAvailable) {
                    HubRow(
                        stringResource(Res.string.settings_advanced_logs),
                        onClick = { navigator.push(OfflineLogsScreen()) }
                    )
                    RowDivider()
                }
                HubRow(
                    title = stringResource(Res.string.settings_advanced_about),
                    description = stringResource(Res.string.settings_advanced_version, AppVersion.current.toString()),
                    onClick = null,
                    trailing = { KomalillyMark(Modifier.size(40.dp)) },
                )
                RowDivider()
                HubRow(
                    title = stringResource(Res.string.settings_about_license),
                    value = stringResource(Res.string.settings_about_license_value),
                    onClick = { navigator.push(LicenseScreen()) },
                )
                RowDivider()
                HubRow(
                    title = stringResource(Res.string.oss_title),
                    description = stringResource(Res.string.oss_row_desc),
                    onClick = { navigator.push(OpenSourceLicensesScreen()) },
                )
                RowDivider()
                val uriHandler = LocalUriHandler.current
                HubRow(
                    title = stringResource(Res.string.settings_about_upstream),
                    description = "github.com/Snd-R/Komelia",
                    onClick = { uriHandler.openUri("https://github.com/Snd-R/Komelia") },
                )
            }
        }
    }
}

/** Settings > Advanced > License: the Apache License 2.0 the app is distributed under, in full. */
class LicenseScreen : Screen {
    @Composable
    override fun Content() {
        var text by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(Unit) {
            // fork: the app's own licence; the typefaces and libraries are on Open-source licenses
            text = runCatching { Res.readBytes("files/LICENSE.txt").decodeToString() }.getOrNull()
        }
        SettingsScreenContainer(stringResource(Res.string.settings_about_license_value)) {
            Text(
                stringResource(Res.string.settings_about_license_intro),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text ?: "",
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

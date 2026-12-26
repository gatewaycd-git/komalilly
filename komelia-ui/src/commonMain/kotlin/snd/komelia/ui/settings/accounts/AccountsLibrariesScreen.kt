// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.accounts

import snd.komelia.ui.common.components.CARD_ROW
import snd.komelia.ui.common.components.SteadyRow
import snd.komelia.ui.common.components.SteadyItem
import snd.komelia.ui.common.components.ChipText
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_count
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_book_count
import org.jetbrains.compose.resources.pluralStringResource
import snd.komelia.ui.library.LocalLibraryKinds
import snd.komelia.ui.library.LibraryKinds
import androidx.compose.runtime.CompositionLocalProvider
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_library_counts_downloaded
import snd.komelia.ui.heartbeat.LocalServerAvailability
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.platform.LocalUriHandler
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.login.KOMGA_URL
import snd.komelia.ui.login.LocalLibrariesHelpDialog
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.welcome_whats_komga
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_link
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.rememberExpandedSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_account
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_signed_out_note
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_remove
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_signed_out
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_add
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_add_komga
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_add_komga_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_add_local
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_add_local_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_admin
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_footer
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_hidden_note
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_libraries_intro
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_libraries_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_library_counts
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_library_hidden
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_library_more
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_log_out
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_show_library
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_switch_server
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_switch_server_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_tag_device
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_tag_komga
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_scan_files
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_account_offline_mode
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_navigation_log_out
import org.jetbrains.compose.resources.stringResource
import snd.komelia.offline.user.model.OfflineUser
import snd.komelia.ui.LocalHideLibraryTools
import snd.komelia.ui.LocalKomfIntegration
import snd.komelia.ui.LocalOfflineAvailable
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.common.components.OutlinedButton
import snd.komelia.ui.common.menus.LibraryActionsMenu
import snd.komelia.ui.common.menus.LibraryMenuActions
import snd.komelia.ui.dialogs.ConfirmationDialog
import snd.komelia.ui.settings.SettingsScreenContainer
import snd.komelia.ui.settings.hub.AccountHubScreen
import snd.komelia.ui.settings.hub.rememberSettingsVm
import snd.komelia.ui.settings.local.AddButton
import snd.komelia.ui.settings.local.AddLocalLibraryFlow
import snd.komelia.ui.settings.local.BookPasswordsRow
import snd.komelia.ui.settings.local.LocalLibraryCards
import snd.komelia.ui.settings.local.LocalLibrariesViewModel
import snd.komelia.ui.theme.cornerShape
import snd.komga.client.library.KomgaLibrary
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.ui.common.looks.LookBadge
import snd.komelia.ui.common.looks.LookDot
import snd.komelia.ui.common.looks.NameColourDialog
import snd.komelia.ui.common.looks.TakenLook
import snd.komelia.ui.common.looks.lookColour
import androidx.compose.ui.graphics.Color
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_add_server
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_add_server_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_log_out_of_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_log_out_shown_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_name_and_colour
import snd.komelia.http.needsPlainHttp
import snd.komelia.offline.server.ServerConnection.Trouble
import snd.komelia.ui.settings.hub.OtherAccountScreen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_connected
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_try_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_plain_http_off_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_allow_plain_http
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_allow_plain_http_off_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.server_not_answering
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_sign_in_ran_out
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.server_getting_list
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.servers_bar_sign_in
import snd.komga.client.user.KomgaUser

/**
 * Settings › Accounts & libraries (was Account + Local libraries): a card per Komga server signed in to with a switch
 * per library (several servers, step 6), the local libraries as cards, and "+ Add" for either.
 */
class AccountsLibrariesScreen : Screen {
    @Composable
    override fun Content() {
        val factory = LocalViewModelFactory.current
        val settings = rememberSettingsVm()
        val vm = rememberScreenModel { factory.getAccountsLibrariesViewModel() }
        val localVm = if (LocalOfflineAvailable.current) rememberScreenModel { factory.getLocalLibrariesViewModel() }
        else null
        AccountsLibrariesContent(
            vm = vm,
            localVm = localVm,
            user = settings.user.collectAsState().value,
            serverUrl = settings.serverUrl.collectAsState().value,
            offline = settings.offline.collectAsState().value,
            onLogout = settings::logout,
            servers = settings.savedServers?.all?.collectAsState()?.value.orEmpty(),
            canNameServers = settings.savedServers != null,
            onServerLook = { server, name, colour -> vm.setServerLook(settings.savedServers, server, name, colour) },
            onLogOutOf = { settings.logOutOf(it.url) },
            onAddServer = settings::addServer,
            onSignInAgain = settings::signInAgain,
            onPlainHttpOff = { server ->
                vm.setPlainHttp(settings.savedServers, server, false)
                if (server.url == settings.serverUrl.value) settings.logout() else settings.logOutOf(server.url)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountsLibrariesContent(
    vm: AccountsLibrariesViewModel,
    localVm: LocalLibrariesViewModel?,
    user: KomgaUser?,
    serverUrl: String,
    offline: Boolean,
    onLogout: () -> Unit,
    servers: List<OfflineMediaServer>,
    canNameServers: Boolean,
    onServerLook: (OfflineMediaServer, String, Long) -> Unit,
    onLogOutOf: (OfflineMediaServer) -> Unit,
    onAddServer: () -> Unit,
    onSignInAgain: (OfflineMediaServer) -> Unit,
    onPlainHttpOff: (OfflineMediaServer) -> Unit,
) {
    val navigator = LocalNavigator.currentOrThrow
    // fork (several servers, step 6): every server signed in to, by name
    val current = servers.firstOrNull { it.url == serverUrl }
    val signedIn = servers.filter { it.signedIn }.sortedBy { (it.name ?: hostOf(it.url)).lowercase() }
    // fork: logged out of, they stay with their name, colour and downloads (the user, 5 Dec), below the others
    // fork (6 Dec): signed out of the last server, "Use offline" still opens on it: it gets the signed-out card too
    // (Sign in, Remove), not the signed-in one, whose Sign out only led back to the welcome screen, round and round
    val currentSignedOut = offline && current != null && !current.signedIn
    val signedOut = servers.filter { !it.signedIn && (it.url != serverUrl || currentSignedOut) }
        .sortedBy { (it.name ?: hostOf(it.url)).lowercase() }
    var plainHttpOff by remember { mutableStateOf<OfflineMediaServer?>(null) }
    var naming by remember { mutableStateOf<OfflineMediaServer?>(null) }
    var confirmLogOutOf by remember { mutableStateOf<OfflineMediaServer?>(null) }
    // "use this device" without a server signs in as the device's own user: no Komga card then
    val hasKomga = user != null && user.id != OfflineUser.ROOT
    val host = serverUrl.substringAfter("://").substringBefore("/")
    var adding by remember { mutableStateOf(false) }
    var addingLocal by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    var confirmSwitch by remember { mutableStateOf(false) }

    var showLocalHelp by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    SettingsScreenContainer(
        title = stringResource(Res.string.accounts_libraries_title),
        // fork: the Add button and the note stay at the bottom while the cards scroll
        bottomBar = {
            AddButton(stringResource(Res.string.accounts_add)) { adding = true }
            if (localVm != null) {
                Text(
                    stringResource(Res.string.accounts_footer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        },
    ) {
        Text(
            stringResource(Res.string.accounts_libraries_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        // fork: the welcome screen's two explainers
        SteadyRow(
            items = listOfNotNull(
                SteadyItem {
                    TextButton(onClick = { uriHandler.openUri(KOMGA_URL) }) {
                        ChipText(stringResource(Res.string.welcome_whats_komga))
                    }
                },
                if (localVm != null) SteadyItem {
                    TextButton(onClick = { showLocalHelp = true }) {
                        ChipText(stringResource(Res.string.local_help_link))
                    }
                } else null,
            ),
            gap = 0.dp,
        )
        Spacer(Modifier.height(4.dp))
        // the library menus on the cards ask the library's own server
        val byServer = vm.librariesByServer.collectAsState().value
        val cardKinds = LibraryKinds(
            serverUrl = serverUrl,
            otherServers = byServer.filterKeys { it != serverUrl }.flatMap { (url, libraries) ->
                val server = servers.firstOrNull { it.url == url }
                if (server == null) emptyList() else libraries.map { it.id to server }
            }.toMap(),
            servers = signedIn,
            admins = vm.accounts.collectAsState().value.filterValues { it.roleAdmin() }.keys,
        )
        CompositionLocalProvider(LocalLibraryKinds provides cardKinds) { BoxWithConstraints {
            val wide = maxWidth >= 640.dp
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (hasKomga && user != null) {
                    val accounts = vm.accounts.collectAsState().value
                    val troubles = vm.troubles.collectAsState().value
                    val needsSignIn = vm.shownNeedsSignIn.collectAsState().value
                    val unreachable = LocalServerAvailability.current?.unreachable?.collectAsState()?.value ?: false
                    // without the offline data (the web app) only the server shown is known
                    val cards = signedIn.ifEmpty { listOfNotNull(current?.takeIf { !currentSignedOut }) }
                    // offline, the device knows its servers: none here means the last one was removed,
                    // and no card stands in for it
                    if (cards.isEmpty() && !offline) KomgaCard(
                        vm = vm,
                        state = KomgaCardState(serverUrl, null, user.email, user.roleAdmin(), offline),
                        wide = wide,
                        actions = KomgaCardActions(
                            onAccount = { navigator.push(AccountHubScreen()) },
                            onLogout = { confirmLogout = true },
                        ),
                    )
                    cards.forEach { server ->
                        val shown = server.url == serverUrl
                        val account = if (shown) user else accounts[server.url]
                        val trouble = when {
                            !shown -> troubles[server.url]
                            needsSignIn -> Trouble.SIGN_IN_AGAIN
                            unreachable && !offline -> Trouble.NOT_ANSWERING
                            else -> null
                        }
                        KomgaCard(
                            vm = vm,
                            state = KomgaCardState(
                                url = server.url,
                                server = server,
                                account = account?.email ?: server.username,
                                isAdmin = account?.roleAdmin() == true,
                                offline = offline,
                                trouble = trouble,
                                downloadsOnly = offline || (shown && unreachable),
                            ),
                            wide = wide,
                            actions = KomgaCardActions(
                                onNameAndColour = if (canNameServers) ({ naming = server }) else null,
                                onAccount = when {
                                    shown -> ({ navigator.push(AccountHubScreen()) })
                                    account != null -> ({
                                        navigator.push(OtherAccountScreen(server.url, account.email))
                                    })
                                    else -> null
                                },
                                onLogout = { if (shown) confirmLogout = true else confirmLogOutOf = server },
                                onTryAgain = vm::askAgain,
                                onSignInAgain = { onSignInAgain(server) },
                                onPlainHttpOff = if (needsPlainHttp(server.url)) ({ plainHttpOff = server }) else null,
                            ),
                        )
                    }
                }
                // fork (22 Dec): also without an account, as after signing out of the last server
                signedOut.forEach { server ->
                    KomgaCard(
                        vm = vm,
                        state = KomgaCardState(
                            url = server.url,
                            server = server,
                            account = server.username,
                            isAdmin = false,
                            offline = offline,
                            downloadsOnly = true,
                            signedOut = true,
                        ),
                        wide = wide,
                        actions = KomgaCardActions(
                            onAccount = null,
                            onLogout = {},
                            onNameAndColour = if (canNameServers) ({ naming = server }) else null,
                            onSignInAgain = { onSignInAgain(server) },
                            onRemove = if (vm.canRemove) ({ vm.askRemove(server) }) else null,
                        ),
                    )
                }
                if (localVm != null) LocalLibraryCards(
                    localVm,
                    columns = if (wide) 2 else 1,
                    hidden = vm.hidden.collectAsState().value,
                    onShownChange = { id, shown -> vm.setShown(id, shown) },
                ) {
                    TypeTag(Icons.Default.TabletAndroid, stringResource(Res.string.accounts_tag_device), komga = false)
                }
                if (localVm != null) BookPasswordsRow(localVm)
            }
        } }
    }
    if (showLocalHelp) LocalLibrariesHelpDialog(onDismiss = { showLocalHelp = false })

    if (adding) {
        ModalBottomSheet(
            onDismissRequest = { adding = false },
            sheetState = rememberExpandedSheetState(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 28.dp),
            ) {
                Text(stringResource(Res.string.accounts_add), style = MaterialTheme.typography.headlineSmall)
                AddChoice(
                    icon = Icons.Default.Dns,
                    title = stringResource(
                        if (hasKomga) Res.string.accounts_add_server else Res.string.accounts_add_komga
                    ),
                    description = if (hasKomga) {
                        stringResource(Res.string.accounts_add_server_desc)
                    } else stringResource(Res.string.accounts_add_komga_desc),
                    komga = true,
                ) {
                    adding = false
                    // fork (several servers, step 1): the server used now stays signed in while another is added;
                    // so does this device, used without one
                    if (canNameServers) onAddServer()
                    else if (hasKomga) confirmSwitch = true
                    else onLogout()
                }
                if (localVm != null) {
                    AddChoice(
                        icon = Icons.Default.Folder,
                        title = stringResource(Res.string.accounts_add_local),
                        description = stringResource(Res.string.accounts_add_local_desc),
                        komga = false,
                    ) {
                        adding = false
                        addingLocal = true
                    }
                }
            }
        }
    }
    plainHttpOff?.let { server ->
        ConfirmationDialog(
            title = stringResource(Res.string.settings_allow_plain_http_off_title),
            body = stringResource(Res.string.accounts_plain_http_off_body, server.name ?: hostOf(server.url)),
            buttonConfirm = stringResource(Res.string.settings_navigation_log_out),
            buttonConfirmColor = MaterialTheme.colorScheme.errorContainer,
            onDialogConfirm = { onPlainHttpOff(server); plainHttpOff = null },
            onDialogDismiss = { plainHttpOff = null },
        )
    }
    if (addingLocal && localVm != null) {
        AddLocalLibraryFlow(localVm.libraries, onAdded = { addingLocal = false }, onCancel = { addingLocal = false })
    }
    if (confirmSwitch) {
        ConfirmationDialog(
            title = stringResource(Res.string.accounts_switch_server),
            body = stringResource(Res.string.accounts_switch_server_body, host),
            buttonConfirm = stringResource(Res.string.accounts_switch_server),
            onDialogConfirm = onLogout,
            onDialogDismiss = { confirmSwitch = false },
        )
    }
    naming?.let { server ->
        NameColourDialog(
            shownName = server.name ?: server.url.substringAfter("://").substringBefore("/"),
            currentName = server.name,
            currentColour = server.colour,
            colourKey = server.id.value,
            taken = servers.filter { it.id != server.id }.map { TakenLook(it.name, it.colour, it.id.value) },
            onSave = { name, colour -> onServerLook(server, name, colour); naming = null },
            onDismiss = { naming = null },
        )
    }
    vm.removing.collectAsState().value?.let { removing ->
        RemoveServerDialog(removing, onRemove = vm::remove, onDismiss = vm::dismissRemove)
    }
    confirmLogOutOf?.let { server ->
        ConfirmationDialog(
            title = stringResource(Res.string.settings_navigation_log_out),
            body = stringResource(Res.string.accounts_log_out_of_body, server.name ?: server.url),
            buttonConfirm = stringResource(Res.string.settings_navigation_log_out),
            buttonConfirmColor = MaterialTheme.colorScheme.errorContainer,
            onDialogConfirm = { onLogOutOf(server); confirmLogOutOf = null },
            onDialogDismiss = { confirmLogOutOf = null },
        )
    }
    if (confirmLogout) {
        ConfirmationDialog(
            title = stringResource(Res.string.settings_navigation_log_out),
            // fork (several servers, step 1): which server, as several can be signed in
            body = stringResource(Res.string.accounts_log_out_shown_body, current?.name ?: host),
            buttonConfirm = stringResource(Res.string.settings_navigation_log_out),
            buttonConfirmColor = MaterialTheme.colorScheme.errorContainer,
            onDialogConfirm = onLogout,
            onDialogDismiss = { confirmLogout = false },
        )
    }
}

private fun hostOf(url: String) = url.substringAfter("://").substringBefore("/")

/** One server's card: which server, who is signed in there, and whether there is something to say about it. */
private class KomgaCardState(
    val url: String,
    val server: OfflineMediaServer?,
    val account: String?,
    val isAdmin: Boolean,
    val offline: Boolean,
    val trouble: Trouble? = null,
    /** Its books are read from the downloads; another server's that doesn't answer, from all the device knows. */
    val downloadsOnly: Boolean = offline,
    /** fork: logged out of; kept with its name, colour and downloads */
    val signedOut: Boolean = false,
) {
    val host = hostOf(url)
    val name = server?.name ?: host
}

/** What a card's buttons do; null: not offered. */
private class KomgaCardActions(
    val onAccount: (() -> Unit)?,
    val onLogout: () -> Unit,
    val onNameAndColour: (() -> Unit)? = null,
    val onTryAgain: () -> Unit = {},
    val onSignInAgain: () -> Unit = {},
    val onPlainHttpOff: (() -> Unit)? = null,
    /** fork (6 Dec): a server logged out of can be removed; its Sign out button becomes this. */
    val onRemove: (() -> Unit)? = null,
)

@Composable
private fun KomgaCard(
    vm: AccountsLibrariesViewModel,
    state: KomgaCardState,
    wide: Boolean,
    actions: KomgaCardActions,
) {
    // fork (several servers, step 1): the server's colour marks the card and its libraries
    val colour = lookColour(state.server?.colour, state.server?.id?.value ?: state.host)
    Surface(
        shape = cornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            KomgaCardHeader(state, colour, actions)
            KomgaCardLibraries(vm, state, colour, wide)
            if (state.isAdmin && !state.offline && state.trouble == null) ServerAdminSection(
                serverUrl = state.url,
                hasMediaErrors = state.url in vm.mediaErrors.collectAsState().value,
                onOpened = { vm.checkMedia(state.url) },
            )
            if (actions.onPlainHttpOff != null) PlainHttpRow(actions.onPlainHttpOff)
            KomgaCardButtons(state, actions) { vm.scanAll(state.url) }
        }
    }
}

@Composable
private fun KomgaCardHeader(state: KomgaCardState, colour: Color, actions: KomgaCardActions) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        LookBadge(colour, Icons.Default.Dns)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(state.name, style = MaterialTheme.typography.titleMedium)
            Text(
                listOfNotNull(
                    state.host.takeIf { state.server?.name != null },
                    if (state.offline && !state.signedOut) stringResource(Res.string.settings_account_offline_mode)
                    else state.account,
                    if (state.isAdmin && !state.offline) stringResource(Res.string.accounts_admin) else null,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            KomgaCardTrouble(state, actions)
            if (state.signedOut) Text(
                stringResource(Res.string.accounts_signed_out_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.signedOut) {
            StatusTag(stringResource(Res.string.accounts_signed_out), strong = false)
        } else if (state.trouble == null && !state.offline) {
            StatusTag(stringResource(Res.string.accounts_connected), strong = true)
        } else if (state.offline) {
            TypeTag(Icons.Default.Dns, stringResource(Res.string.accounts_tag_komga), komga = true)
        }
    }
}

/** "Not answering · Try again", under the account, so it never squeezes the name on a phone. */
@Composable
private fun KomgaCardTrouble(state: KomgaCardState, actions: KomgaCardActions) {
    if (state.offline) return
    val (message, button) = when (state.trouble) {
        Trouble.NOT_ANSWERING -> Res.string.server_not_answering to Res.string.accounts_try_again
        Trouble.SIGN_IN_AGAIN -> Res.string.accounts_sign_in_ran_out to Res.string.servers_bar_sign_in
        Trouble.GETTING_ITS_LIST -> Res.string.server_getting_list to null
        null -> return
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(message),
            style = MaterialTheme.typography.bodySmall,
            color = if (button == null) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.error,
        )
        if (button != null) {
            TextButton(
                onClick = if (state.trouble == Trouble.SIGN_IN_AGAIN) actions.onSignInAgain else actions.onTryAgain,
            ) { Text(stringResource(button)) }
        }
    }
}

@Composable
private fun KomgaCardLibraries(vm: AccountsLibrariesViewModel, state: KomgaCardState, colour: Color, wide: Boolean) {
    val libraries = vm.librariesByServer.collectAsState().value[state.url].orEmpty()
    if (libraries.isEmpty()) return
    val hidden = vm.hidden.collectAsState().value
    val counts = vm.counts.collectAsState().value
    val komf = LocalKomfIntegration.current.collectAsState(false).value
    val libraryActions = remember(vm) { vm.libraryActions() }
    // the menu has something to offer: Komga's tools for admins, deleting downloads offline, Komf or Find details
    val findDetails = snd.komelia.ui.LocalFindDetailsAvailable.current
    val showMenu = state.offline || komf || (state.isAdmin && !LocalHideLibraryTools.current) || findDetails
    val rows = if (wide) libraries.chunked(2) else libraries.map { listOf(it) }
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEach { library ->
                    val count = counts[library.id]
                    LibraryLine(
                        library = library,
                        colour = colour,
                        shown = library.id !in hidden,
                        counts = count,
                        // as it was counted: a count from before the server stopped answering is still of every book
                        downloadsOnly = remember(count) { state.downloadsOnly },
                        actions = if (showMenu) libraryActions else null,
                        onShownChange = { vm.setShown(library.id, it) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (row.size < 2 && wide) Spacer(Modifier.weight(1f))
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
    Text(
        stringResource(Res.string.accounts_hidden_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Only for a server reached over plain http, where it's on: off logs out of that server only. */
@Composable
private fun PlainHttpRow(onOff: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(Res.string.settings_allow_plain_http),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = true, onCheckedChange = { onOff() })
    }
}

@Composable
private fun KomgaCardButtons(state: KomgaCardState, actions: KomgaCardActions, onScan: () -> Unit) {
    val nameAndColour = actions.onNameAndColour?.let {
        cardButton(stringResource(Res.string.looks_name_and_colour), it)
    }
    val buttons = if (state.signedOut) {
        // a server logged out of offers signing in again and removing it, and nothing that needs a sign-in
        listOfNotNull(
            nameAndColour,
            // fork (22 Dec): offline too: signed out of the last server the app is offline, and this is the way back
            cardButton(stringResource(Res.string.servers_bar_sign_in), actions.onSignInAgain),
            actions.onRemove?.let { cardButton(stringResource(Res.string.accounts_remove), it, isWarning = true) },
        )
    } else {
        val canScan = state.isAdmin && !state.offline && !LocalHideLibraryTools.current
        listOfNotNull(
            nameAndColour,
            if (canScan) cardButton(stringResource(Res.string.library_scan_files), onScan) else null,
            actions.onAccount?.let { cardButton(stringResource(Res.string.accounts_account), it) },
            cardButton(stringResource(Res.string.accounts_log_out), actions.onLogout, isWarning = true),
        )
    }
    SteadyRow(buttons, gap = 8.dp, splitBelow = CARD_ROW)
}

private fun cardButton(label: String, onClick: () -> Unit, isWarning: Boolean = false) = SteadyItem {
    OutlinedButton(onClick = onClick) {
        ChipText(label, color = if (isWarning) MaterialTheme.colorScheme.error else Color.Unspecified)
    }
}

@Composable
private fun LibraryLine(
    library: KomgaLibrary,
    colour: Color,
    shown: Boolean,
    counts: Pair<Int, Int>?,
    /** only downloaded books were counted */
    downloadsOnly: Boolean,
    actions: LibraryMenuActions?,
    onShownChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val showLabel = stringResource(Res.string.accounts_show_library, library.name)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.heightIn(min = 60.dp),
    ) {
        Switch(
            checked = shown,
            onCheckedChange = onShownChange,
            modifier = Modifier.semantics { contentDescription = showLabel },
        )
        // fork (several servers, step 1): a ring in the server's colour (grey when switched off)
        LookDot(if (shown) colour else MaterialTheme.colorScheme.outlineVariant, ring = true)
        Column(Modifier.weight(1f)) {
            Text(
                library.name,
                style = MaterialTheme.typography.bodyLarge,
                color = if (shown) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // fork: from the device's data (offline or server down) the series are the whole library's copy but
            // the books only the downloaded ones: "306 series, 0 books" read as an empty library
            val series = counts?.let { pluralStringResource(Res.plurals.series_count, it.first, it.first) }
            val books = counts?.let {
                pluralStringResource(Res.plurals.local_libraries_book_count, it.second, it.second)
            }
            val caption = when {
                !shown -> stringResource(Res.string.accounts_library_hidden)
                series == null || books == null -> null
                downloadsOnly -> stringResource(Res.string.accounts_library_counts_downloaded, series, books)
                else -> stringResource(Res.string.accounts_library_counts, series, books)
            }
            if (caption != null) Text(
                caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (actions != null) {
            var menuOpen by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, stringResource(Res.string.accounts_library_more, library.name))
                }
                LibraryActionsMenu(library, actions, menuOpen) { menuOpen = false }
            }
        }
    }
}

/** "Connected" in a card's top right corner. */
@Composable
private fun StatusTag(label: String, strong: Boolean) {
    val colors = MaterialTheme.colorScheme
    val container = if (strong) colors.primaryContainer else colors.surfaceContainerHighest
    val content = if (strong) colors.onPrimaryContainer else colors.onSurfaceVariant
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Medium,
        color = content,
        modifier = Modifier.background(container, cornerShape(50.dp)).padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** Komga in the accent's container colour, this device in the secondary one. */
@Composable
private fun tagColors(komga: Boolean) = with(MaterialTheme.colorScheme) {
    if (komga) primaryContainer to onPrimaryContainer else secondaryContainer to onSecondaryContainer
}

/** The small "Komga" / "This device" mark in a card's top right corner. */
@Composable
private fun TypeTag(icon: ImageVector, label: String, komga: Boolean) {
    val (container, content) = tagColors(komga)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.background(container, cornerShape(50.dp))
            .padding(start = 8.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
    ) {
        Icon(icon, null, tint = content, modifier = Modifier.size(14.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = content, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun AddChoice(icon: ImageVector, title: String, description: String, komga: Boolean, onClick: () -> Unit) {
    val (container, content) = tagColors(komga)
    Surface(
        shape = cornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp).background(container, cornerShape(14.dp)),
            ) { Icon(icon, null, tint = content) }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(24.dp),
            )
        }
    }
}

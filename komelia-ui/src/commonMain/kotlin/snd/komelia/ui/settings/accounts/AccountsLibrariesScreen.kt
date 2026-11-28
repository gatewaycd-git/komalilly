// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.accounts

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_library_counts_downloaded
import snd.komelia.ui.heartbeat.LocalServerAvailability
import snd.komelia.ui.LocalOfflineMode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_library_counts_one_book
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_library_hidden
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_library_more
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_log_out
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_show_library
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_switch_server
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_switch_server_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_switch_server_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_tag_device
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_tag_komga
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_scan_files
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_account_offline_mode
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_navigation_log_out
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_navigation_log_out_confirm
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
import snd.komelia.ui.settings.local.LocalLibraryCards
import snd.komelia.ui.settings.local.LocalLibrariesViewModel
import snd.komelia.ui.theme.cornerShape
import snd.komga.client.library.KomgaLibrary
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.ui.common.looks.LookBadge
import snd.komelia.ui.common.looks.LookDot
import snd.komelia.ui.common.looks.NameColourDialog
import snd.komelia.ui.common.looks.OnLookColour
import snd.komelia.ui.common.looks.lookColour
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.graphics.Color
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_add_server
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_add_server_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_log_out_of_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_log_out_shown_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_not_shown_note
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_showing_now
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_signed_in
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_switch_to
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_name_and_colour
import snd.komga.client.user.KomgaUser

/**
 * Settings › Accounts & libraries (was Account + Local libraries): the Komga account as one card with a switch per
 * library, the local libraries as cards, and "+ Add" for either. One Komga server at a time: with one signed in,
 * adding a Komga account means switching to another server.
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
            onSwitchTo = { settings.switchTo(it.url, it.username) },
            onLogOutOf = { settings.logOutOf(it.url) },
            onAddServer = settings::addServer,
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
    onSwitchTo: (OfflineMediaServer) -> Unit,
    onLogOutOf: (OfflineMediaServer) -> Unit,
    onAddServer: () -> Unit,
) {
    val navigator = LocalNavigator.currentOrThrow
    // fork (several servers, step 1): the server shown, and the others a sign-in is kept for (one tap to switch)
    val current = servers.firstOrNull { it.url == serverUrl }
    val others = servers.filter { it.signedIn && it.url != serverUrl }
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
        FlowRow {
            TextButton(onClick = { uriHandler.openUri(KOMGA_URL) }) {
                Text(stringResource(Res.string.welcome_whats_komga))
            }
            if (localVm != null) TextButton(onClick = { showLocalHelp = true }) {
                Text(stringResource(Res.string.local_help_link))
            }
        }
        Spacer(Modifier.height(4.dp))
        BoxWithConstraints {
            val wide = maxWidth >= 640.dp
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (hasKomga && user != null) {
                    KomgaCard(
                        vm = vm,
                        host = host,
                        user = user,
                        offline = offline,
                        wide = wide,
                        server = current,
                        showingNow = others.isNotEmpty(),
                        onNameAndColour = if (canNameServers && current != null) {
                            { naming = current }
                        } else null,
                        onAccount = { navigator.push(AccountHubScreen()) },
                        onLogout = { confirmLogout = true },
                    )
                }
                others.forEach { server ->
                    OtherServerCard(
                        server = server,
                        onSwitch = { onSwitchTo(server) },
                        onNameAndColour = { naming = server },
                        onLogOut = { confirmLogOutOf = server },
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
            }
        }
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
                        stringResource(Res.string.accounts_add_server_desc, current?.name ?: host)
                    } else stringResource(Res.string.accounts_add_komga_desc),
                    komga = true,
                ) {
                    adding = false
                    // fork (several servers, step 1): the server used now stays signed in while another is added;
                    // without one, the sign-in screen is where a server is added
                    if (hasKomga && canNameServers) onAddServer()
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
            taken = servers.filter { it.id != server.id }.mapNotNull { it.name },
            onSave = { name, colour -> onServerLook(server, name, colour); naming = null },
            onDismiss = { naming = null },
        )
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

@Composable
private fun KomgaCard(
    vm: AccountsLibrariesViewModel,
    host: String,
    user: KomgaUser,
    offline: Boolean,
    wide: Boolean,
    server: OfflineMediaServer?,
    showingNow: Boolean,
    onNameAndColour: (() -> Unit)?,
    onAccount: () -> Unit,
    onLogout: () -> Unit,
) {
    val libraries = vm.komgaLibraries.collectAsState().value
    // fork (several servers, step 1): the server's colour marks the card and its libraries
    val colour = lookColour(server?.colour, server?.id?.value ?: host)
    val hidden = vm.hidden.collectAsState().value
    val counts = vm.counts.collectAsState().value
    val hideTools = LocalHideLibraryTools.current
    val komf = LocalKomfIntegration.current.collectAsState(false).value
    val isAdmin = user.roleAdmin()
    val actions = remember(vm) { vm.libraryActions() }
    // the menu has something to offer: Komga's tools for admins, deleting downloads offline, Komf or Find details
    val findDetails = snd.komelia.ui.LocalFindDetailsAvailable.current
    val showMenu = offline || komf || (isAdmin && !hideTools) || findDetails

    Surface(
        shape = cornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(if (showingNow) 2.dp else 1.dp, if (showingNow) colour else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                LookBadge(colour, Icons.Default.Dns)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(server?.name ?: host, style = MaterialTheme.typography.titleMedium)
                    Text(
                        listOfNotNull(
                            host.takeIf { server?.name != null },
                            if (offline) stringResource(Res.string.settings_account_offline_mode) else user.email,
                            if (isAdmin && !offline) stringResource(Res.string.accounts_admin) else null
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (showingNow) StatusTag(stringResource(Res.string.accounts_showing_now), strong = true)
                else TypeTag(Icons.Default.Dns, stringResource(Res.string.accounts_tag_komga), komga = true)
            }

            if (libraries.isNotEmpty()) {
                val rows = if (wide) libraries.chunked(2) else libraries.map { listOf(it) }
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            row.forEach { library ->
                                LibraryLine(
                                    library = library,
                                    colour = colour,
                                    shown = library.id !in hidden,
                                    counts = counts[library.id],
                                    actions = if (showMenu) actions else null,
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

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onNameAndColour != null) {
                    OutlinedButton(onClick = onNameAndColour) { Text(stringResource(Res.string.looks_name_and_colour)) }
                }
                if (isAdmin && !offline && !hideTools) {
                    OutlinedButton(onClick = vm::scanAll) { Text(stringResource(Res.string.library_scan_files)) }
                }
                OutlinedButton(onClick = onAccount) { Text(stringResource(Res.string.accounts_account)) }
                OutlinedButton(onClick = onLogout) {
                    Text(stringResource(Res.string.accounts_log_out), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun LibraryLine(
    library: KomgaLibrary,
    colour: Color,
    shown: Boolean,
    counts: Pair<Int, Int>?,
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
            val fromDevice = LocalOfflineMode.current.collectAsState().value ||
                (LocalServerAvailability.current?.unreachable?.collectAsState()?.value ?: false)
            val caption = when {
                !shown -> stringResource(Res.string.accounts_library_hidden)
                counts == null -> null
                fromDevice -> stringResource(Res.string.accounts_library_counts_downloaded, counts.first, counts.second)
                counts.second == 1 -> stringResource(Res.string.accounts_library_counts_one_book, counts.first)
                else -> stringResource(Res.string.accounts_library_counts, counts.first, counts.second)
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

/**
 * fork (several servers, step 1): another server a sign-in is kept for. Its libraries show once switched to (step 1
 * shows one server at a time).
 */
@Composable
private fun OtherServerCard(
    server: OfflineMediaServer,
    onSwitch: () -> Unit,
    onNameAndColour: () -> Unit,
    onLogOut: () -> Unit,
) {
    val host = server.url.substringAfter("://").substringBefore("/")
    val colour = lookColour(server.colour, server.id.value)
    val name = server.name ?: host
    Surface(
        shape = cornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                LookBadge(colour, Icons.Default.Dns)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        listOfNotNull(host.takeIf { server.name != null }, server.username).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusTag(stringResource(Res.string.accounts_signed_in), strong = false)
            }
            Text(
                stringResource(Res.string.accounts_not_shown_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onSwitch,
                colors = ButtonDefaults.buttonColors(containerColor = colour, contentColor = OnLookColour),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(Res.string.accounts_switch_to, name)) }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = onNameAndColour) { Text(stringResource(Res.string.looks_name_and_colour)) }
                OutlinedButton(onClick = onLogOut) {
                    Text(stringResource(Res.string.accounts_log_out), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/** "Showing now" (the server shown) or "Signed in" (another one) in a card's top right corner. */
@Composable
private fun StatusTag(label: String, strong: Boolean) {
    val container = if (strong) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest
    val content = if (strong) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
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

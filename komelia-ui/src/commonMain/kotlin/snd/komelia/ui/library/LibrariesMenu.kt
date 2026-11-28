// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import snd.komelia.ui.LocalHideLibraryTools
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_add
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_heading_komga
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_heading_local
import snd.komelia.ui.settings.local.AddLocalLibraryFlow
import snd.komelia.offline.local.LocalLibraries as LocalLibrariesService
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.LocalLibrary
import snd.komelia.ui.common.components.OutlinedButton
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_pick
import snd.komelia.ui.LocalWindowWidth
import snd.komelia.ui.platform.WindowSizeClass.COMPACT
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import snd.komelia.ui.common.looks.LookDot
import snd.komelia.ui.common.looks.LookPill
import snd.komelia.ui.common.looks.librarySource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_add_new
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_actions
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_all_libraries
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LocalKomgaState
import snd.komelia.ui.LocalLibraries
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.common.menus.LibraryActionsMenu
import snd.komelia.ui.common.menus.LibraryMenuActions
import snd.komelia.ui.dialogs.libraryedit.LibraryEditDialogs
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId

/** Opens the library picker (the libraries drawer); provided by MainScreen. */
val LocalOpenLibrariesMenu = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Switches Browse to a library (null = all libraries); provided by MainScreen. */
val LocalSelectLibrary = staticCompositionLocalOf<((KomgaLibraryId?) -> Unit)?> { null }

/** Home's library (null = all libraries); provided by MainScreen. */
val LocalHomeLibrary = compositionLocalOf<KomgaLibraryId?> { null }

/** Switches Home to a library (null = all libraries); provided by MainScreen. */
val LocalSelectHomeLibrary = staticCompositionLocalOf<((KomgaLibraryId?) -> Unit)?> { null }

/**
 * The library button is only on Home and Browse follows it (off with "Separate library selectors"); provided by
 * MainScreen.
 */
val LocalLibraryButtonHomeOnly = compositionLocalOf { true }

/**
 * fork: which libraries are local (folders on this device), the service that adds them, and whether the
 * experimental "+ Add local library" ends the library menu; provided by MainScreen.
 */
data class LibraryKinds(
    val localIds: Set<KomgaLibraryId> = emptySet(),
    val service: LocalLibrariesService? = null,
    val addInMenu: Boolean = false,
    /** fork (several servers, step 1): how each local library is marked (its own look, or its folder's) */
    val localLooks: Map<KomgaLibraryId, snd.komelia.offline.local.LocalLibraries.Look> = emptyMap(),
    /** fork (several servers, step 1): the server shown (null: none known yet) and its address */
    val server: snd.komelia.offline.server.model.OfflineMediaServer? = null,
    val serverUrl: String = "",
)

val LocalLibraryKinds = compositionLocalOf { LibraryKinds() }

/** Hamburger that opens the libraries drawer (desktop). */
@Composable
fun LibrariesMenuButton() {
    val openMenu = LocalOpenLibrariesMenu.current ?: return
    IconButton(onClick = openMenu) { Icon(Icons.Rounded.Menu, contentDescription = null) }
}

/**
 * The library button in Home's and Browse's header: an outlined pill with the current library's name. Tapping it
 * lists the libraries ("All libraries" first when there are several); [onSelect] gets the choice. With [actions]
 * (Browse) the list also has the library's actions and "Add library" for admins, or the download actions offline.
 * Nothing is drawn when there is nothing to choose.
 */
@Composable
fun LibraryPill(
    libraryId: KomgaLibraryId?,
    onSelect: (KomgaLibraryId?) -> Unit,
    modifier: Modifier = Modifier,
    actions: LibraryMenuActions? = null,
) {
    val libraries = LocalLibraries.current.collectAsState().value
    val library = libraries.firstOrNull { it.id == libraryId }
    val isAdmin = LocalKomgaState.current.authenticatedUser.collectAsState().value?.roleAdmin() ?: true
    val isOffline = LocalOfflineMode.current.collectAsState().value
    // fork: library maintenance (scan, analyze, refresh, empty trash) and adding libraries follow
    // Settings > Library & browsing > Hide edit and library tools; offline the menu only manages downloads
    val hideTools = LocalHideLibraryTools.current
    val kinds = LocalLibraryKinds.current
    val selectedIsLocal = library != null && library.id in kinds.localIds
    // Komga's library actions (scan, analyze...) aren't for local libraries: those rescan from Settings
    // fork: or Find details for the whole library
    val findDetails = snd.komelia.ui.LocalFindDetailsAvailable.current
    val showActions = actions != null && library != null && !selectedIsLocal &&
        ((isAdmin && !hideTools) || isOffline || findDetails)
    val showAdd = actions != null && isAdmin && !isOffline && !hideTools
    val showAddLocal = kinds.addInMenu && kinds.service != null
    val hasMenuItems = showActions || showAdd || showAddLocal
    if (libraries.size < 2 && !hasMenuItems) return
    // fork (several servers, step 1): a folder of libraries' libraries together, then those added on their own
    val localLibraries = libraries.filter { it.id in kinds.localIds }
        .sortedWith(compareBy({ kinds.localLooks[it.id]?.takeIf { look -> look.inFolder } == null },
            { kinds.localLooks[it.id]?.ownerName?.lowercase() }, { it.name.lowercase() }))
    val komgaLibraries = libraries.filterNot { it.id in kinds.localIds }
    // headings only when both kinds are in the list
    val grouped = localLibraries.isNotEmpty() && komgaLibraries.isNotEmpty()

    var expanded by remember { mutableStateOf(false) }
    var actionsOpen by remember { mutableStateOf(false) }
    var showAddLibrary by remember { mutableStateOf(false) }
    if (showAddLibrary) LibraryEditDialogs(library = null, onDismissRequest = { showAddLibrary = false })
    var addingLocal by remember { mutableStateOf(false) }
    if (addingLocal && kinds.service != null) {
        AddLocalLibraryFlow(
            libraries = kinds.service,
            onAdded = { id -> addingLocal = false; id?.let(onSelect) },
            onCancel = { addingLocal = false },
        )
    }

    val pick = stringResource(Res.string.library_pick)
    Box(modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary),
            contentPadding = PaddingValues(start = 14.dp, end = 6.dp),
        ) {
            // fork (several servers, step 1): the chosen library's mark in its owner's colour
            if (library != null) {
                val source = librarySource(library.id, library.name)
                Box(Modifier.semantics { contentDescription = pick }) {
                    LookDot(source.colour, ring = source.libraryName != null, size = 12.dp)
                }
            } else Icon(Icons.Default.LocalLibrary, contentDescription = pick, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                library?.name ?: stringResource(Res.string.library_all_libraries),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = if (LocalWindowWidth.current == COMPACT) 120.dp else 220.dp),
            )
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (libraries.size > 1) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.library_all_libraries)) },
                    trailingIcon = { if (library == null) Icon(Icons.Default.Check, null) },
                    onClick = { expanded = false; if (libraryId != null) onSelect(null) },
                )
            }
            val groups = if (grouped) {
                listOf(
                    Res.string.library_heading_local to localLibraries,
                    Res.string.library_heading_komga to komgaLibraries,
                )
            } else {
                listOf(null to libraries)
            }
            groups.forEachIndexed { index, (heading, group) ->
                if (heading != null) {
                    if (index > 0) HorizontalDivider()
                    // fork (several servers, step 1): Komga's heading is the server's pill, in its colour
                    val komgaHeading = heading == Res.string.library_heading_komga
                    val server = group.firstOrNull()?.let { librarySource(it.id, it.name) }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
                    ) {
                        if (komgaHeading && server != null) {
                            LookPill(server.ownerName, server.colour, filled = true, icon = Icons.Default.Dns)
                        } else Text(
                            stringResource(heading),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                // fork (several servers, step 1): a folder of libraries' libraries under its own pill
                var lastFolder: String? = null
                group.forEach { lib ->
                    val source = librarySource(lib.id, lib.name)
                    val folder = kinds.localLooks[lib.id]?.takeIf { it.inFolder }
                    if (folder != null && folder.ownerId != lastFolder) {
                        LookPill(
                            source.ownerName, source.colour, filled = true, icon = Icons.Default.Folder,
                            modifier = Modifier.padding(start = 16.dp, top = 6.dp, bottom = 2.dp),
                        )
                    }
                    lastFolder = folder?.ownerId
                    DropdownMenuItem(
                        text = { Text(lib.name) },
                        leadingIcon = { LookDot(source.colour, ring = source.libraryName != null) },
                        trailingIcon = { if (lib.id == library?.id) Icon(Icons.Default.Check, null) },
                        onClick = { expanded = false; if (lib.id != library?.id) onSelect(lib.id) },
                    )
                }
            }
            if (showAddLocal) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = {
                        Text(stringResource(Res.string.local_libraries_add), color = MaterialTheme.colorScheme.primary)
                    },
                    leadingIcon = { Icon(Icons.Default.Add, null, tint = MaterialTheme.colorScheme.primary) },
                    onClick = { expanded = false; addingLocal = true },
                )
            }
            if (showActions || showAdd) HorizontalDivider()
            if (showActions) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.library_actions)) },
                    leadingIcon = { Icon(Icons.Default.Settings, null) },
                    onClick = { expanded = false; actionsOpen = true },
                )
            }
            if (showAdd) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.library_add_new)) },
                    leadingIcon = { Icon(Icons.Default.Add, null) },
                    onClick = { expanded = false; showAddLibrary = true },
                )
            }
        }
        // the existing actions menu (scan, refresh metadata, ...) opens in the same place
        if (actions != null && library != null) {
            LibraryActionsMenu(
                library = library,
                actions = actions,
                expanded = actionsOpen,
                onDismissRequest = { actionsOpen = false },
            )
        }
    }
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import org.jetbrains.compose.resources.pluralStringResource
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.collection.KomgaCollectionId
import snd.komelia.ui.settings.server.LocalAdminServer
import snd.komelia.ui.common.isAdminOf
import androidx.compose.runtime.CompositionLocalProvider
import snd.komelia.ui.LocalHideLibraryTools
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_add
import snd.komelia.ui.settings.local.AddLocalLibraryFlow
import snd.komelia.offline.local.LocalLibraries as LocalLibrariesService
import snd.komelia.offline.server.ServerConnection
import snd.komelia.offline.server.model.OfflineMediaServer
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_add_on
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_several
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import snd.komelia.ui.common.looks.LookDot
import snd.komelia.ui.common.looks.librarySource
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_add_new
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_actions
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_all_libraries
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_libraries
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LocalLibraries
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.common.menus.LibraryActionsMenu
import snd.komelia.ui.common.menus.LibraryMenuActions
import snd.komelia.ui.dialogs.libraryedit.LibraryEditDialogs
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId

/** Opens the library picker (the libraries drawer); provided by MainScreen. */
val LocalOpenLibrariesMenu = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Switches Browse to some libraries (empty = all libraries); provided by MainScreen. */
val LocalSelectLibraries = staticCompositionLocalOf<((List<KomgaLibraryId>) -> Unit)?> { null }

/** Home's libraries (empty = all libraries); provided by MainScreen. */
val LocalHomeLibraries = compositionLocalOf<List<KomgaLibraryId>> { emptyList() }

/** Switches Home to some libraries (empty = all libraries); provided by MainScreen. */
val LocalSelectHomeLibraries = staticCompositionLocalOf<((List<KomgaLibraryId>) -> Unit)?> { null }

/**
 * The library actions (scan, analyze, Find details, add library; offline the downloads) that Home's and Browse's
 * library buttons offer; provided by MainScreen.
 */
val LocalLibraryMenuActions = staticCompositionLocalOf<LibraryMenuActions?> { null }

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
    val server: OfflineMediaServer? = null,
    val serverUrl: String = "",
    /** fork (several servers, step 4): the other servers' libraries, with their server */
    val otherServers: Map<KomgaLibraryId, OfflineMediaServer> = emptyMap(),
    /** fork (several servers, step 4): what there is to say about the other servers, by address */
    val troubles: Map<String, ServerConnection.Trouble> = emptyMap(),
    /** fork (several servers, step 4): the menu has boxes to show several libraries at once */
    val chooseSeveral: Boolean = true,
    val onChooseSeveral: (Boolean) -> Unit = {},
    /** fork (several servers, step 7): the servers signed in to, where you're an admin, and whose each list is */
    val servers: List<OfflineMediaServer> = emptyList(),
    val admins: Set<String> = emptySet(),
    /** asks every server whether it answers, now */
    val onAskAgain: () -> Unit = {},
    val collectionServers: Map<KomgaCollectionId, String> = emptyMap(),
    val readListServers: Map<KomgaReadListId, String> = emptyMap(),
    /** fork: greyed: their server isn't answering and none of their books is on this device */
    val nothingHere: Set<KomgaLibraryId> = emptySet(),
) {
    /** The server a library that isn't local is on; null when it has no name or colour known yet. */
    fun serverOf(library: KomgaLibraryId): OfflineMediaServer? = otherServers[library] ?: server
    fun urlOf(library: KomgaLibraryId): String = otherServers[library]?.url ?: serverUrl
}

val LocalLibraryKinds = compositionLocalOf { LibraryKinds() }

/** Hamburger that opens the libraries drawer (desktop). */
@Composable
fun LibrariesMenuButton() {
    val openMenu = LocalOpenLibrariesMenu.current ?: return
    IconButton(onClick = openMenu) {
        Icon(Icons.Rounded.Menu, contentDescription = stringResource(Res.string.button_libraries))
    }
}

/**
 * The library button in Home's and Browse's header: an outlined pill with the chosen library's name (or how many there
 * are). Tapping it lists the libraries under their server or folder ("All libraries" first when there are several):
 * a name shows just that, a box adds it to what's shown; [onSelect] gets the choice. Ticks take effect when the menu
 * closes: the button changes width with them, and the menu would move from under the finger. With [actions] (Home and
 * Browse alike) the list also has the library's actions and "Add library" for admins, or the download actions
 * offline. The button is there even with one library, so Home and Browse look the same; only with no library at all
 * is nothing drawn.
 */
@Composable
fun LibraryPill(
    chosen: List<KomgaLibraryId>,
    onSelect: (List<KomgaLibraryId>) -> Unit,
    modifier: Modifier = Modifier,
    actions: LibraryMenuActions? = LocalLibraryMenuActions.current,
) {
    val libraries = LocalLibraries.current.collectAsState().value
    val library = libraries.firstOrNull { it.id == chosen.singleOrNull() }
    val isAdmin = isAdminOf(library?.id)
    val isOffline = LocalOfflineMode.current.collectAsState().value
    // fork: library maintenance (scan, analyze, refresh, empty trash) and adding libraries follow
    // Settings > Library & browsing > Hide edit and library tools; offline the menu only manages downloads
    val hideTools = LocalHideLibraryTools.current
    val kinds = LocalLibraryKinds.current
    // Komga's library actions (scan, analyze...) aren't for local libraries: those rescan from Settings
    // fork: or Find details for the whole library
    val findDetails = snd.komelia.ui.LocalFindDetailsAvailable.current
    val hasActions = (isAdmin && !hideTools) || isOffline || findDetails
    val isKomgaLibrary = library != null && library.id !in kinds.localIds
    val showActions = actions != null && isKomgaLibrary && hasActions
    // fork (several servers, step 7): a library is added to one of the servers you're an admin on
    val addTo = if (actions == null || isOffline || hideTools) emptyList() else libraryAddTargets()
    val showAdd = addTo.isNotEmpty()
    val showAddLocal = kinds.addInMenu && kinds.service != null
    if (libraries.isEmpty()) return
    val groups = libraryMenuGroups(libraries, kinds)

    var expanded by remember { mutableStateOf(false) }
    // the boxes as they are in the open menu
    var ticked by remember(chosen) { mutableStateOf(chosen) }
    var actionsOpen by remember { mutableStateOf(false) }
    var addingTo by remember { mutableStateOf<LibraryAddTarget?>(null) }
    addingTo?.let { target ->
        CompositionLocalProvider(LocalAdminServer provides target.url) {
            LibraryEditDialogs(library = null, onDismissRequest = { addingTo = null })
        }
    }
    var addingLocal by remember { mutableStateOf(false) }
    if (addingLocal && kinds.service != null) {
        AddLocalLibraryFlow(
            libraries = kinds.service,
            onAdded = { id -> addingLocal = false; id?.let { onSelect(listOf(it)) } },
            onCancel = { addingLocal = false },
        )
    }

    Box(modifier) {
        LibraryPillButton(chosen, libraries, groups) { expanded = true }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false; if (ticked != chosen) onSelect(ticked) },
        ) {
            LibraryMenuList(
                chosen = ticked,
                libraries = libraries,
                groups = groups,
                onShowOnly = { ids -> expanded = false; if (ids != chosen) onSelect(ids) },
                onTick = { ids -> ticked = ids },
            )
            if (libraries.size > 1) {
                HorizontalDivider()
                ChooseSeveralItem(kinds.chooseSeveral) { several ->
                    kinds.onChooseSeveral(several)
                    if (!several) {
                        val kept = LibraryChoice.withoutSeveral(ticked, groups.map { it.ids })
                        ticked = kept
                    }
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
            addTo.forEach { target ->
                DropdownMenuItem(
                    text = {
                        Text(
                            if (target.name == null) stringResource(Res.string.library_add_new)
                            else stringResource(Res.string.library_add_on, target.name)
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Add, null) },
                    onClick = { expanded = false; addingTo = target },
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

/** A server a library can be added to; [name] only with several servers. */
private class LibraryAddTarget(val url: String?, val name: String?)

@Composable
private fun libraryAddTargets(): List<LibraryAddTarget> {
    val kinds = LocalLibraryKinds.current
    if (kinds.servers.size < 2) return if (isAdminOf(null)) listOf(LibraryAddTarget(null, null)) else emptyList()
    return kinds.servers.filter { it.url in kinds.admins }
        .map { LibraryAddTarget(it.url, it.name ?: it.url.substringAfter("://")) }
}

/** The button itself: a dot per server or folder shown, and the library's, the server's or "3 libraries"' name. */
@Composable
private fun LibraryPillButton(
    chosen: List<KomgaLibraryId>,
    libraries: List<KomgaLibrary>,
    groups: List<LibraryMenuGroup>,
    onClick: () -> Unit,
) {
    val pick = stringResource(Res.string.library_pick)
    val library = libraries.firstOrNull { it.id == chosen.singleOrNull() }
    val whole = groups.firstOrNull { it.named && it.ids.toSet() == chosen.toSet() }
    val label = when {
        library != null -> library.name
        whole != null -> whole.name
        chosen.isNotEmpty() -> pluralStringResource(Res.plurals.library_several, chosen.size, chosen.size)
        else -> stringResource(Res.string.library_all_libraries)
    }
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary),
        contentPadding = PaddingValues(start = 14.dp, end = 6.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.semantics { contentDescription = pick },
        ) {
            when {
                // fork (several servers, step 1): the chosen library's mark in its owner's colour
                library != null -> {
                    val source = librarySource(library.id, library.name)
                    LookDot(source.colour, ring = source.libraryName != null, size = 12.dp)
                }

                chosen.isNotEmpty() -> libraries.filter { it.id in chosen }
                    .map { librarySource(it.id, it.name) }
                    .distinctBy { it.ownerName to it.colour }
                    .take(MAX_DOTS)
                    .forEach { LookDot(it.colour, ring = false, size = 12.dp) }

                else -> Icon(Icons.Default.LocalLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = if (LocalWindowWidth.current == COMPACT) 120.dp else 220.dp),
        )
        Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
    }
}

private const val MAX_DOTS = 4

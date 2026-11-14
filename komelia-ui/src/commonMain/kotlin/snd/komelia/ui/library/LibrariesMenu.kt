// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import snd.komelia.ui.LocalHideLibraryTools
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

/** The library button is only on Home and Browse follows it (off with "Separate library selectors"); provided by MainScreen. */
val LocalLibraryButtonHomeOnly = compositionLocalOf { true }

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
    val showActions = actions != null && library != null && ((isAdmin && !hideTools) || isOffline)
    val showAdd = actions != null && isAdmin && !isOffline && !hideTools
    if (libraries.size < 2 && !showActions && !showAdd) return

    var expanded by remember { mutableStateOf(false) }
    var actionsOpen by remember { mutableStateOf(false) }
    var showAddLibrary by remember { mutableStateOf(false) }
    if (showAddLibrary) LibraryEditDialogs(library = null, onDismissRequest = { showAddLibrary = false })

    val pick = stringResource(Res.string.library_pick)
    Box(modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary),
            contentPadding = PaddingValues(start = 14.dp, end = 6.dp),
        ) {
            Icon(Icons.Default.LocalLibrary, contentDescription = pick, modifier = Modifier.size(18.dp))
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
            libraries.forEach { lib ->
                DropdownMenuItem(
                    text = { Text(lib.name) },
                    trailingIcon = { if (lib.id == library?.id) Icon(Icons.Default.Check, null) },
                    onClick = { expanded = false; if (lib.id != library?.id) onSelect(lib.id) },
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

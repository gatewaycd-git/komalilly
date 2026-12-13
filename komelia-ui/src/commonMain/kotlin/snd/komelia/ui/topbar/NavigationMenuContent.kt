// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.topbar

import snd.komelia.ui.common.isAdminOf
import snd.komelia.ui.common.isLocalLibrary
import snd.komelia.ui.common.looks.LibrarySource
import snd.komelia.ui.common.looks.LookDot
import snd.komelia.ui.common.looks.librarySource
import snd.komelia.ui.theme.cornerShape
import snd.komelia.ui.LocalHideLibraryTools
import androidx.compose.foundation.BasicTooltipBox
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberBasicTooltipState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipDefaults.rememberTooltipPositionProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.navbar_home
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.navbar_libraries
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.navbar_libraries_unavailable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.navbar_settings
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.sidebar_task_count
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_add
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_more
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LocalKomgaState
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.common.menus.LibraryActionsMenu
import snd.komelia.ui.common.menus.LibraryMenuActions
import snd.komelia.ui.dialogs.libraryedit.LibraryEditDialogs
import snd.komelia.ui.home.HomeScreen
import snd.komelia.ui.library.LibraryScreen
import snd.komelia.ui.library.greyedIfNothingHere
import snd.komelia.ui.platform.VerticalScrollbar
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.sse.KomgaEvent.TaskQueueStatus

@Composable
fun NavBarContent(
    currentScreen: Screen,
    libraries: List<KomgaLibrary>,
    libraryActions: LibraryMenuActions,
    /** fork: how the servers are doing and what is folded */
    sidebar: SidebarState,
    onHomeClick: () -> Unit,
    onLibrariesClick: () -> Unit,
    onLibraryClick: (KomgaLibraryId) -> Unit,
    onSettingsClick: () -> Unit,
    taskQueueStatus: TaskQueueStatus?,
) {
    Surface(Modifier.width(250.dp)) {
        NavMenu(
            currentScreen = currentScreen,
            libraries = libraries,
            libraryActions = libraryActions,
            sidebar = sidebar,
            onHomeClick = onHomeClick,
            onLibrariesClick = onLibrariesClick,
            onLibraryClick = onLibraryClick,
            onSettingsClick = onSettingsClick
        )
        if (taskQueueStatus != null && taskQueueStatus.count > 0) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                TaskQueueIndicator(taskQueueStatus)
            }
        }
    }
}

@Composable
fun LibrariesNavBarContent(
    modifier: Modifier,
    currentScreen: Screen,
    libraries: List<KomgaLibrary>,
    libraryActions: LibraryMenuActions,
    onLibrariesClick: () -> Unit,
    onLibraryClick: (KomgaLibraryId) -> Unit,
) {
    Surface(Modifier.width(230.dp)) {
        val scrollState: ScrollState = rememberScrollState()
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
        ) {

            LibrariesNavBarContent(
                currentScreen = currentScreen,
                libraries = libraries,
                libraryActions = libraryActions,
                onLibrariesClick = onLibrariesClick,
                onLibraryClick = onLibraryClick
            )
            Spacer(Modifier.size(30.dp))
        }
    }

}

@Composable
fun ColumnScope.LibrariesNavBarContent(
    currentScreen: Screen,
    libraries: List<KomgaLibrary>,
    libraryActions: LibraryMenuActions,
    onLibrariesClick: () -> Unit,
    onLibraryClick: (KomgaLibraryId) -> Unit,
    /** fork: the desktop sidebar's: libraries under their server or folder; null: one list */
    sidebar: SidebarState? = null,
) {
    var showLibraryAddDialog by remember { mutableStateOf(false) }
    if (showLibraryAddDialog) {
        LibraryEditDialogs(
            library = null,
            onDismissRequest = { showLibraryAddDialog = false }
        )
    }

    val groups = if (sidebar == null) emptyList() else sidebarGroups(libraries, sidebar.troubles)
    val grouped = needsHeadings(groups)
    val isAdmin = LocalKomgaState.current.authenticatedUser.collectAsState().value?.roleAdmin() ?: true
    val isOffline = LocalOfflineMode.current.collectAsState().value
    val toolsOff = isOffline || LocalHideLibraryTools.current // fork: Hide edit and library tools
    NavButton(
        onClick = { onLibrariesClick() },
        icon = Icons.AutoMirrored.Filled.LibraryBooks,
        label = stringResource(Res.string.navbar_libraries),
        isSelected = false,
        // fork: under headings each server has its own
        actionButton = if (grouped || !isAdmin || toolsOff) null else {
            {
                IconButton(onClick = { showLibraryAddDialog = true }) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = stringResource(Res.string.button_add),
                    )
                }
            }
        }
    )

    if (sidebar != null && grouped) {
        groups.forEach { group ->
            val folded = group.key in sidebar.folded
            SidebarHeading(group, folded, sidebar)
            if (!folded) group.libraries.forEach {
                LibraryNavButton(it, currentScreen, libraryActions, onLibraryClick, dotted = true)
            }
        }
    } else libraries.forEach { LibraryNavButton(it, currentScreen, libraryActions, onLibraryClick) }
}

@Composable
private fun LibraryNavButton(
    library: KomgaLibrary,
    currentScreen: Screen,
    libraryActions: LibraryMenuActions,
    onLibraryClick: (KomgaLibraryId) -> Unit,
    /** fork: with the mark of its server or folder, under its heading */
    dotted: Boolean = false,
) {
    val isAdmin = isAdminOf(library.id)
    val isOffline = LocalOfflineMode.current.collectAsState().value
    val hideTools = LocalHideLibraryTools.current
    // fork: no Komga library menu for local libraries (managed in Accounts & libraries)
    val toolsShown = isOffline || (isAdmin && !hideTools) || snd.komelia.ui.LocalFindDetailsAvailable.current
    val hasMenu = toolsShown && !isLocalLibrary(library.id)
    NavButton(
        onClick = { onLibraryClick(library.id) },
        icon = null,
        dot = if (dotted) librarySource(library.id, library.name) else null,
        labelModifier = greyedIfNothingHere(library.id),
        label = library.name,
        errorLabel = if (library.unavailable) stringResource(Res.string.navbar_libraries_unavailable) else null,
        isSelected = currentScreen is LibraryScreen && currentScreen.libraryId == library.id,
        actionButton = if (!hasMenu) null else {
            {
                var showMenu by remember { mutableStateOf(false) }
                IconButton(onClick = { showMenu = true }) {

                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = stringResource(Res.string.button_more),
                    )

                    LibraryActionsMenu(
                        library = library,
                        actions = libraryActions,
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    )
                }
            }
        }
    )
}

@Composable
private fun NavMenu(
    currentScreen: Screen,
    libraries: List<KomgaLibrary>,
    libraryActions: LibraryMenuActions,
    sidebar: SidebarState,
    onHomeClick: () -> Unit,
    onLibrariesClick: () -> Unit,
    onLibraryClick: (KomgaLibraryId) -> Unit,
    onSettingsClick: () -> Unit,
) {
    val scrollState: ScrollState = rememberScrollState()
    val navBarInteractionSource = remember { MutableInteractionSource() }
    val isHovered = navBarInteractionSource.collectIsHoveredAsState()
    var showLibraryAddDialog by remember { mutableStateOf(false) }
    if (showLibraryAddDialog) {
        LibraryEditDialogs(
            library = null,
            onDismissRequest = { showLibraryAddDialog = false }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .hoverable(navBarInteractionSource)
    ) {
        Column(modifier = Modifier.verticalScroll(scrollState)) {


            NavButton(
                onClick = { onHomeClick() },
                icon = Icons.Default.Home,
                label = stringResource(Res.string.navbar_home),
                isSelected = currentScreen is HomeScreen
            )
            LibrariesNavBarContent(
                currentScreen = currentScreen,
                libraries = libraries,
                libraryActions = libraryActions,
                onLibrariesClick = onLibrariesClick,
                onLibraryClick = onLibraryClick,
                sidebar = sidebar,
            )

            HorizontalDivider(Modifier.padding(0.dp, 20.dp))
            NavButton(
                onClick = onSettingsClick,
                icon = Icons.Default.Settings,
                label = stringResource(Res.string.navbar_settings),
                isSelected = false
            )

            Spacer(Modifier.height(20.dp))
        }

        if (isHovered.value) VerticalScrollbar(scrollState, Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
private fun NavButton(
    onClick: () -> Unit,
    icon: ImageVector?,
    label: String,
    dot: LibrarySource? = null,
    labelModifier: Modifier = Modifier,
    errorLabel: String? = null,
    actionButton: (@Composable () -> Unit)? = null,
    isSelected: Boolean,
) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(0.dp),
        shape = cornerShape(10.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .background(
                    if (isSelected) MaterialTheme.colorScheme.surfaceVariant
                    else MaterialTheme.colorScheme.surface
                )
        ) {

            if (icon != null) {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.padding(10.dp, 0.dp, 20.dp, 0.dp)
                )
            } else if (dot != null) {
                Box(labelModifier.padding(start = 42.dp, end = 12.dp)) {
                    LookDot(dot.colour, ring = dot.libraryName != null)
                }
            } else {
                Box(Modifier.padding(30.dp, 0.dp)) {}
            }

            Column(modifier = Modifier.weight(1.0f)) {
                Text(label, style = MaterialTheme.typography.labelLarge, modifier = labelModifier)
                if (errorLabel != null) {
                    Text(
                        text = errorLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            if (actionButton != null) {
                actionButton()
            }

        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TaskQueueIndicator(queueStatus: TaskQueueStatus) {
    BasicTooltipBox(
        positionProvider = rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .9f)) {
                Column(Modifier.padding(10.dp)) {
                    Text(
                        pluralStringResource(Res.plurals.sidebar_task_count, queueStatus.count, queueStatus.count)
                    )
                    Spacer(Modifier.height(10.dp))
                    queueStatus.countByType.forEach { (task, count) ->
                        Text("$task: $count")
                    }
                }
            }
        },
        state = rememberBasicTooltipState()
    ) {
        Box(
            modifier = Modifier.clickable {}.height(20.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            LinearProgressIndicator(
                modifier = Modifier.height(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                trackColor = MaterialTheme.colorScheme.tertiary
            )
        }
    }
}

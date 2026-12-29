// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.topbar

import snd.komelia.ui.theme.cornerShape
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberBasicTooltipState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipDefaults.rememberTooltipPositionProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.navbar_home
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_tab_books
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_tab_series
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.navbar_browse
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.navbar_settings
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.sidebar_task_count
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.home.HomeScreen
import snd.komelia.ui.library.LibraryScreen
import snd.komelia.ui.library.LibraryTab
import snd.komelia.ui.platform.VerticalScrollbar
import snd.komga.client.sse.KomgaEvent.TaskQueueStatus

/** The desktop sidebar: the same parts as the phone's bottom bar, with Browse's two main tabs under it. */
@Composable
fun NavBarContent(
    currentScreen: Screen,
    /** Browse's open tab, while it is the page shown */
    browseTab: LibraryTab,
    onHomeClick: () -> Unit,
    onBrowseClick: () -> Unit,
    onBrowseTabClick: (LibraryTab) -> Unit,
    onSettingsClick: () -> Unit,
    taskQueueStatus: TaskQueueStatus?,
) {
    Surface(Modifier.width(250.dp)) {
        NavMenu(currentScreen, browseTab, onHomeClick, onBrowseClick, onBrowseTabClick, onSettingsClick)
        if (taskQueueStatus != null && taskQueueStatus.count > 0) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                TaskQueueIndicator(taskQueueStatus)
            }
        }
    }
}

@Composable
private fun NavMenu(
    currentScreen: Screen,
    browseTab: LibraryTab,
    onHomeClick: () -> Unit,
    onBrowseClick: () -> Unit,
    onBrowseTabClick: (LibraryTab) -> Unit,
    onSettingsClick: () -> Unit,
) {
    val scrollState: ScrollState = rememberScrollState()
    val navBarInteractionSource = remember { MutableInteractionSource() }
    val isHovered = navBarInteractionSource.collectIsHoveredAsState()
    val shownTab = browseTab.takeIf { currentScreen is LibraryScreen }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .hoverable(navBarInteractionSource)
    ) {
        Column(modifier = Modifier.verticalScroll(scrollState)) {
            NavButton(
                onClick = onHomeClick,
                icon = Icons.Default.Home,
                label = stringResource(Res.string.navbar_home),
                isSelected = currentScreen is HomeScreen
            )
            NavButton(
                onClick = onBrowseClick,
                icon = Icons.Default.CollectionsBookmark,
                label = stringResource(Res.string.navbar_browse),
                // its other tabs (collections, read lists) have no button of their own here
                isSelected = shownTab != null && shownTab != LibraryTab.SERIES && shownTab != LibraryTab.BOOKS
            )
            NavButton(
                onClick = { onBrowseTabClick(LibraryTab.SERIES) },
                icon = null,
                label = stringResource(Res.string.library_tab_series),
                isSelected = shownTab == LibraryTab.SERIES
            )
            NavButton(
                onClick = { onBrowseTabClick(LibraryTab.BOOKS) },
                icon = null,
                label = stringResource(Res.string.library_tab_books),
                isSelected = shownTab == LibraryTab.BOOKS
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
            } else {
                Spacer(Modifier.width(72.dp))
            }

            Text(label, style = MaterialTheme.typography.labelLarge)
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

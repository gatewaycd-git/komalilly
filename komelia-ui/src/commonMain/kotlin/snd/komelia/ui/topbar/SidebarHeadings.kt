// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.topbar

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_add_on
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.server_getting_list
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.server_not_answering
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.server_sign_in_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.sidebar_asking
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.sidebar_fold
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.sidebar_sign_in
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.sidebar_try_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.sidebar_unfold
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import snd.komelia.offline.server.ServerConnection.Trouble
import snd.komelia.ui.LocalHideLibraryTools
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.LocalTheme
import snd.komelia.ui.common.isAdminOf
import snd.komelia.ui.common.looks.LibrarySource
import snd.komelia.ui.common.looks.LookDot
import snd.komelia.ui.common.looks.lookColour
import snd.komelia.ui.dialogs.libraryedit.LibraryEditDialogs
import snd.komelia.ui.library.LibraryMenuGroup
import snd.komelia.ui.library.LocalLibraryKinds
import snd.komelia.ui.library.inMenuOrder
import snd.komelia.ui.library.libraryMenuGroups
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.settings.server.LocalAdminServer
import snd.komga.client.library.KomgaLibrary

/** The library menu's groups; with the servers in trouble that have no libraries here (yet). */
@Composable
fun sidebarGroups(libraries: List<KomgaLibrary>, troubles: Map<String, Trouble>): List<LibraryMenuGroup> {
    val kinds = LocalLibraryKinds.current
    val groups = libraryMenuGroups(libraries, kinds.copy(troubles = troubles))
    val withLibraries = groups.mapNotNull { it.serverUrl }
    val others = kinds.servers.filter { it.url in troubles && it.url !in withLibraries }.map { server ->
        LibraryMenuGroup(
            name = server.name ?: server.url.substringAfter("://").substringBefore("/"),
            colour = lookColour(server.colour, server.id.value),
            kind = LibrarySource.Kind.SERVER,
            libraries = emptyList(),
            trouble = troubles[server.url],
            key = "server:" + server.url,
            serverUrl = server.url,
        )
    }
    return (groups + others).inMenuOrder()
}

/** One server (or only local libraries) needs no heading, unless there is something to say about it. */
fun needsHeadings(groups: List<LibraryMenuGroup>): Boolean = groups.size > 1 || groups.any { it.trouble != null }

/** A server or folder in the sidebar: a click folds it; trouble is said beside its name. */
@Composable
fun SidebarHeading(group: LibraryMenuGroup, folded: Boolean, sidebar: SidebarState) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val turn by animateFloatAsState(if (folded) -90f else 0f)
    val foldLabel = stringResource(if (folded) Res.string.sidebar_unfold else Res.string.sidebar_fold, group.name)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .hoverable(hover)
            .clickable(onClickLabel = foldLabel) { sidebar.onFold(group.key) }
            .cursorForHand()
            .heightIn(min = 40.dp)
            .padding(start = 10.dp, end = 8.dp),
    ) {
        Icon(Icons.Default.ExpandMore, null, Modifier.size(20.dp).rotate(turn))
        // single local libraries each have their own colour: their shared heading has none
        LookDot(if (group.named) group.colour else MaterialTheme.colorScheme.outline, ring = !group.named)
        Text(
            group.name,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            // a single word would be broken in its middle
            maxLines = if (' ' in group.name.trim()) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        val trouble = group.trouble
        if (trouble != null) TroubleLabel(group, trouble, sidebar)
        else {
            if (hovered) AddLibraryButton(group)
            if (folded) Text(
                group.libraries.size.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** What is wrong with the server; a click asks it again or opens its sign-in. */
@Composable
private fun TroubleLabel(group: LibraryMenuGroup, trouble: Trouble, sidebar: SidebarState) {
    var asking by remember(trouble) { mutableStateOf(false) }
    if (asking) LaunchedEffect(Unit) {
        delay(ASKING_SHOWN_MILLIS)
        asking = false
    }
    when (trouble) {
        Trouble.NOT_ANSWERING -> ActionLabel(
            text = stringResource(if (asking) Res.string.sidebar_asking else Res.string.server_not_answering),
            action = stringResource(Res.string.sidebar_try_again, group.name),
            icon = { if (!asking) Icon(Icons.Default.Refresh, null, Modifier.size(14.dp)) },
            onClick = {
                asking = true
                sidebar.onTryAgain()
            },
        )

        Trouble.SIGN_IN_AGAIN -> ActionLabel(
            text = stringResource(Res.string.server_sign_in_again),
            action = stringResource(Res.string.sidebar_sign_in, group.name),
            icon = { Icon(Icons.AutoMirrored.Filled.Login, null, Modifier.size(14.dp)) },
            onClick = { group.serverUrl?.let(sidebar.onSignIn) },
            color = LocalTheme.current.colors.warning,
            contentColor = LocalTheme.current.colors.onWarning,
        )

        Trouble.GETTING_ITS_LIST -> Text(
            stringResource(Res.string.server_getting_list),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ActionLabel(
    text: String,
    action: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    color: Color = MaterialTheme.colorScheme.errorContainer,
    contentColor: Color = MaterialTheme.colorScheme.onErrorContainer,
) {
    Surface(
        shape = CircleShape,
        color = color,
        contentColor = contentColor,
        modifier = Modifier.clip(CircleShape).clickable(onClick = onClick).cursorForHand()
            .semantics { contentDescription = action },
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            icon()
        }
    }
}

/** "Add library" on a server you're an admin of. */
@Composable
private fun AddLibraryButton(group: LibraryMenuGroup) {
    val url = group.serverUrl ?: return
    val isOffline = LocalOfflineMode.current.collectAsState().value
    val isAdmin = isAdminOf(group.libraries.firstOrNull()?.id)
    if (isOffline || !isAdmin || LocalHideLibraryTools.current) return
    var adding by remember { mutableStateOf(false) }
    IconButton(onClick = { adding = true }, modifier = Modifier.size(32.dp)) {
        Icon(Icons.Default.Add, stringResource(Res.string.library_add_on, group.name), Modifier.size(18.dp))
    }
    if (adding) CompositionLocalProvider(LocalAdminServer provides url) {
        LibraryEditDialogs(library = null, onDismissRequest = { adding = false })
    }
}

private const val ASKING_SHOWN_MILLIS = 3_000L

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_all_libraries
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_choose_several
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_heading_local
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_on_this_device
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_tick
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_unavailable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.server_getting_list
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.server_not_answering
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.server_sign_in_again
import org.jetbrains.compose.resources.stringResource
import snd.komelia.offline.server.ServerConnection.Trouble
import snd.komelia.ui.common.looks.LibrarySource
import snd.komelia.ui.common.looks.LookDot
import snd.komelia.ui.common.looks.LookPill
import snd.komelia.ui.common.looks.librarySource
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId

/** A heading in the library menu with its libraries: a server, a folder of libraries, or the other local libraries. */
class LibraryMenuGroup(
    val name: String,
    val colour: Color,
    val kind: LibrarySource.Kind,
    val libraries: List<KomgaLibrary>,
    val trouble: Trouble? = null,
) {
    val ids: List<KomgaLibraryId> = libraries.map { it.id }

    /** A server or a folder has a name of its own; local libraries added one by one only share a heading. */
    val named: Boolean get() = kind != LibrarySource.Kind.LOCAL_LIBRARY

    /** Its heading shows or ticks all of it (a heading over a single local library adds nothing to that library). */
    val actsAsOne: Boolean get() = named || libraries.size > 1
}

/** The menu's groups, always in this order: servers, folders of libraries, single local libraries; each A-Z. */
@Composable
fun libraryMenuGroups(libraries: List<KomgaLibrary>, kinds: LibraryKinds): List<LibraryMenuGroup> {
    val local = stringResource(Res.string.library_heading_local)
    val sources = libraries.associate { it.id to librarySource(it.id, it.name) }
    val keyOf: (KomgaLibrary) -> String = { library ->
        when (sources.getValue(library.id).kind) {
            LibrarySource.Kind.FOLDER -> "folder:" + kinds.localLooks[library.id]?.ownerId
            LibrarySource.Kind.LOCAL_LIBRARY -> "local"
            LibrarySource.Kind.SERVER -> "server:" + kinds.urlOf(library.id)
        }
    }
    return libraries.groupBy(keyOf).values.map { group ->
        val first = group.first()
        val source = sources.getValue(first.id)
        val isServer = source.kind == LibrarySource.Kind.SERVER
        LibraryMenuGroup(
            name = if (source.kind == LibrarySource.Kind.LOCAL_LIBRARY) local else source.ownerName,
            colour = source.colour,
            kind = source.kind,
            libraries = if (isServer) group else group.sortedBy { it.name.lowercase() },
            trouble = if (isServer) kinds.troubles[kinds.urlOf(first.id)] else null,
        )
    }.inMenuOrder()
}

/** Servers, folders of libraries, single local libraries; each A-Z. */
private fun List<LibraryMenuGroup>.inMenuOrder(): List<LibraryMenuGroup> = sortedWith(
    compareBy(
        { group ->
            when (group.kind) {
                LibrarySource.Kind.SERVER -> 0
                LibrarySource.Kind.FOLDER -> 1
                LibrarySource.Kind.LOCAL_LIBRARY -> 2
            }
        },
        { it.name.lowercase() },
    )
)

/** "All libraries" and every group's libraries. A name shows just that ([onShowOnly]); a box adds it ([onTick]). */
@Composable
fun LibraryMenuList(
    chosen: List<KomgaLibraryId>,
    libraries: List<KomgaLibrary>,
    groups: List<LibraryMenuGroup>,
    onShowOnly: (List<KomgaLibraryId>) -> Unit,
    onTick: (List<KomgaLibraryId>) -> Unit,
) {
    val several = LocalLibraryKinds.current.chooseSeveral && libraries.size > 1
    val existing = libraries.map { it.id }
    if (libraries.size > 1) {
        DropdownMenuItem(
            text = { Text(stringResource(Res.string.library_all_libraries)) },
            trailingIcon = { if (chosen.isEmpty()) Icon(Icons.Default.Check, null) },
            onClick = { onShowOnly(emptyList()) },
        )
    }
    groups.forEach { group ->
        // one server (or only local libraries) needs no heading
        if (groups.size > 1) {
            HorizontalDivider()
            MenuRow(
                name = group.name,
                isChosen = false,
                tick = if (several && group.actsAsOne) tickState(chosen, group.ids) else null,
                onShowOnly = if (group.actsAsOne) ({ onShowOnly(group.ids) }) else null,
                onTick = { onTick(LibraryChoice.toggle(chosen, group.ids, existing)) },
            ) { GroupHeading(group) }
        }
        group.libraries.forEach { library ->
            val source = librarySource(library.id, library.name)
            MenuRow(
                name = library.name,
                isChosen = library.id in chosen,
                tick = if (several) tickState(chosen, listOf(library.id)) else null,
                onShowOnly = { onShowOnly(listOf(library.id)) },
                onTick = { onTick(LibraryChoice.toggle(chosen, listOf(library.id), existing)) },
            ) {
                val greyed = greyedIfNothingHere(library.id)
                LookDot(source.colour, ring = source.libraryName != null, modifier = greyed)
                Text(
                    library.name,
                    modifier = greyed,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (library.unavailable) Text(
                    stringResource(Res.string.library_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun tickState(chosen: List<KomgaLibraryId>, ids: List<KomgaLibraryId>): ToggleableState = when {
    chosen.containsAll(ids) -> ToggleableState.On
    chosen.any { it in ids } -> ToggleableState.Indeterminate
    else -> ToggleableState.Off
}

@Composable
private fun MenuRow(
    name: String,
    isChosen: Boolean,
    /** null: no box, and a check mark on the one chosen */
    tick: ToggleableState?,
    /** null: only a heading */
    onShowOnly: (() -> Unit)?,
    onTick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val tickLabel = stringResource(Res.string.library_tick, name)
    val background = if (isChosen) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().widthIn(min = 240.dp).heightIn(min = 48.dp).background(background),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
                .clickable(enabled = onShowOnly != null) { onShowOnly?.invoke() }
                .heightIn(min = 48.dp)
                .padding(start = 16.dp, end = 12.dp),
        ) { content() }
        when {
            tick != null -> TriStateCheckbox(
                state = tick,
                onClick = onTick,
                modifier = Modifier.semantics { contentDescription = tickLabel },
            )

            // as wide as a box: the menu keeps its width when the boxes come and go
            else -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                if (isChosen) Icon(Icons.Default.Check, null)
            }
        }
    }
}

@Composable
private fun GroupHeading(group: LibraryMenuGroup) {
    // local libraries added one by one each have their own colour: their shared heading has none
    val colour = if (group.named) group.colour else MaterialTheme.colorScheme.outline
    LookPill(group.name, colour, filled = group.named, icon = group.kind.icon)
    val note = when (group.trouble) {
        Trouble.NOT_ANSWERING -> stringResource(Res.string.server_not_answering)
        Trouble.SIGN_IN_AGAIN -> stringResource(Res.string.server_sign_in_again)
        Trouble.GETTING_ITS_LIST -> stringResource(Res.string.server_getting_list)
        null -> if (group.kind == LibrarySource.Kind.FOLDER) stringResource(Res.string.library_on_this_device) else null
    }
    if (note != null) Text(
        note,
        style = MaterialTheme.typography.bodySmall,
        color = if (group.trouble != null) MaterialTheme.colorScheme.error
        else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** For a library whose server isn't answering and that has no book on this device; it can still be opened. */
@Composable
fun greyedIfNothingHere(id: KomgaLibraryId): Modifier =
    if (id in LocalLibraryKinds.current.nothingHere) Modifier.alpha(0.45f) else Modifier

/** The switch that puts boxes in the menu, or takes them away. */
@Composable
fun ChooseSeveralItem(several: Boolean, onChange: (Boolean) -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(Res.string.library_choose_several)) },
        trailingIcon = { Switch(checked = several, onCheckedChange = onChange) },
        onClick = { onChange(!several) },
    )
}

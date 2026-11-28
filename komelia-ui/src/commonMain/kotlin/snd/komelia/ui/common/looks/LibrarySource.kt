// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.looks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.draw.clip
import snd.komelia.ui.LocalLibraries
import snd.komelia.ui.platform.cursorForHand
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_tag_device
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.library.LocalLibraryKinds
import snd.komga.client.library.KomgaLibraryId

/**
 * Where a library comes from (several servers, step 1): its owner, the thing you named (a Komga server, a folder of
 * libraries, or the library itself when it was added on its own), in its colour; and the library's own name when it
 * is one of several in that owner (null for a library added on its own, whose owner is itself).
 */
data class LibrarySource(
    val ownerName: String,
    val colour: Color,
    val kind: Kind,
    val libraryName: String?,
) {
    enum class Kind(val icon: ImageVector) {
        SERVER(Icons.Default.Dns),

        /** A folder of libraries: two folders, to tell it from a library added on its own. */
        FOLDER(Icons.Default.FolderCopy),
        LOCAL_LIBRARY(Icons.Default.Folder),
    }

    val isLocal: Boolean get() = kind != Kind.SERVER
}

@Composable
fun librarySource(libraryId: KomgaLibraryId, libraryName: String): LibrarySource {
    val kinds = LocalLibraryKinds.current
    val local = kinds.localLooks[libraryId]
    return when {
        local != null && local.inFolder -> LibrarySource(
            ownerName = local.ownerName,
            colour = lookColour(local.ownerColour, local.ownerId),
            kind = LibrarySource.Kind.FOLDER,
            libraryName = libraryName,
        )

        local != null || libraryId in kinds.localIds -> LibrarySource(
            ownerName = local?.ownerName ?: libraryName,
            colour = lookColour(local?.ownerColour, local?.ownerId ?: libraryId.value),
            kind = LibrarySource.Kind.LOCAL_LIBRARY,
            libraryName = null,
        )

        else -> {
            val server = kinds.serverOf(libraryId)
            val host = kinds.urlOf(libraryId).substringAfter("://").substringBefore("/")
            LibrarySource(
                ownerName = server?.name ?: host,
                colour = lookColour(server?.colour, server?.id?.value ?: host),
                kind = LibrarySource.Kind.SERVER,
                libraryName = libraryName,
            )
        }
    }
}

/** fork: what each source pill opens: this device's libraries, the server's or folder's, or the library itself. */
class SourceTaps(val device: (() -> Unit)?, val owner: (() -> Unit)?, val library: () -> Unit)

private fun tapModifier(onClick: (() -> Unit)?): Modifier =
    if (onClick == null) Modifier else Modifier.clip(CircleShape).clickable(onClick = onClick).cursorForHand()

/**
 * fork: the libraries a source pill stands for: [device] all of this device's, [owner] the server's or the folder of
 * libraries' own. Shown in Browse as a filter on all libraries.
 */
class SourceGroups(val device: List<KomgaLibraryId>, val owner: List<KomgaLibraryId>)

@Composable
fun sourceGroups(libraryId: KomgaLibraryId): SourceGroups {
    val kinds = LocalLibraryKinds.current
    val all = LocalLibraries.current.collectAsState().value.map { it.id }
    val local = all.filter { it in kinds.localIds }
    val folder = kinds.localLooks[libraryId]?.takeIf { it.inFolder }?.ownerId
    val owner = when {
        folder != null -> kinds.localLooks.filterValues { it.inFolder && it.ownerId == folder }.keys
            .filter { it in all }
        libraryId in kinds.localIds -> listOf(libraryId)
        else -> all.filter { it !in kinds.localIds && kinds.urlOf(it) == kinds.urlOf(libraryId) }
    }
    return SourceGroups(device = local, owner = owner)
}

/**
 * The "From" field's pills: a Komga book or series shows its server (filled) and library (outlined); a local one
 * "This device", then its folder of libraries and library, or the library added on its own.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibrarySourcePills(
    source: LibrarySource,
    modifier: Modifier = Modifier,
    /** fork: each pill's own tap ("This device", the server or folder, the library); null: not tappable */
    taps: SourceTaps? = null,
    /** fork: the phone size (series and book pages) */
    compact: Boolean = false,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier,
    ) {
        if (source.isLocal) {
            LookPill(
                label = stringResource(Res.string.accounts_tag_device),
                colour = MaterialTheme.colorScheme.outline,
                filled = false,
                icon = Icons.Default.TabletAndroid,
                modifier = tapModifier(taps?.device),
                compact = compact,
            )
        }
        LookPill(
            label = source.ownerName,
            colour = source.colour,
            filled = true,
            icon = source.kind.icon,
            // a library added on its own is its own owner: its pill opens it
            modifier = tapModifier(if (source.libraryName == null) taps?.library else taps?.owner),
            compact = compact,
        )
        source.libraryName?.let {
            LookPill(
                label = it, colour = source.colour, filled = false, modifier = tapModifier(taps?.library),
                compact = compact,
            )
        }
    }
}

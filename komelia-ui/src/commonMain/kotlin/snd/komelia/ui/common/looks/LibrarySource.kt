// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.looks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
    enum class Kind { SERVER, FOLDER, LOCAL_LIBRARY }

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
            val server = kinds.server
            val host = kinds.serverUrl.substringAfter("://").substringBefore("/")
            LibrarySource(
                ownerName = server?.name ?: host,
                colour = lookColour(server?.colour, server?.id?.value ?: host),
                kind = LibrarySource.Kind.SERVER,
                libraryName = libraryName,
            )
        }
    }
}

/**
 * The "From" field's pills: a Komga book or series shows its server (filled) and library (outlined); a local one
 * "This device", then its folder of libraries and library, or the library added on its own.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibrarySourcePills(source: LibrarySource, modifier: Modifier = Modifier) {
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
            )
        }
        LookPill(
            label = source.ownerName,
            colour = source.colour,
            filled = true,
            icon = if (source.kind == LibrarySource.Kind.SERVER) Icons.Default.Dns else Icons.Default.Folder,
        )
        source.libraryName?.let { LookPill(label = it, colour = source.colour, filled = false) }
    }
}

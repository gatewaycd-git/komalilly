// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_source_local
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_source_remote
import org.jetbrains.compose.resources.stringResource

/**
 * Shows where the current book's content comes from: a tablet for a copy on this device, a cloud when it streams
 * from the server. States, not actions: neither looks like a download button (user, 2026-11-10).
 * The tablet also marks downloaded books on covers (DownloadedBadge).
 *
 * @param backgroundColor kept for callers; no longer needed (no struck-through variant)
 */
@Composable
fun BookSourceIcon(
    isLocal: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
    @Suppress("UNUSED_PARAMETER") backgroundColor: Color = MaterialTheme.colorScheme.surfaceVariant,
) {
    val description = stringResource(
        if (isLocal) Res.string.reader_source_local else Res.string.reader_source_remote
    )
    Box(modifier.size(size).semantics { contentDescription = description }) {
        Icon(
            imageVector = if (isLocal) Icons.Filled.TabletAndroid else Icons.Filled.Cloud,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.matchParentSize(),
        )
    }
}

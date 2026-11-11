package snd.komelia.ui.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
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
 * Shows where the current book's content comes from: the download symbol (arrow onto a line) for a downloaded
 * (local) copy, or the same symbol struck through, Material "off" icon style, when streaming from the server.
 * The same symbol marks downloaded books on covers (DownloadedBadge).
 *
 * @param backgroundColor color behind the icon, used to cut a gap around the slash so it stays legible
 */
@Composable
fun BookSourceIcon(
    isLocal: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
    backgroundColor: Color = MaterialTheme.colorScheme.surfaceVariant,
) {
    val description = stringResource(
        if (isLocal) Res.string.reader_source_local else Res.string.reader_source_remote
    )
    Box(modifier.size(size).semantics { contentDescription = description }) {
        Icon(
            imageVector = Icons.Filled.Download,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.matchParentSize(),
        )
        if (!isLocal) {
            Canvas(Modifier.matchParentSize()) {
                val start = Offset(this.size.width * 0.12f, this.size.height * 0.12f)
                val end = Offset(this.size.width * 0.88f, this.size.height * 0.88f)
                val stroke = this.size.minDimension * 0.09f
                // background-colored gap first, then the slash on top
                drawLine(backgroundColor, start, end, strokeWidth = stroke * 2.6f, cap = StrokeCap.Round)
                drawLine(tint, start, end, strokeWidth = stroke, cap = StrokeCap.Round)
            }
        }
    }
}

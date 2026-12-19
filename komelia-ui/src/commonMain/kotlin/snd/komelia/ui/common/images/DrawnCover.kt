// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.images

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.komalilly_mark
import org.jetbrains.compose.resources.painterResource

/**
 * fork (19 Dec, owner's ask): the cover of a book or series that has no picture to show (an EPUB with text only, or
 * a cover that couldn't be had): the Komalilly bud, and under it the title where one is given and there is room.
 * It was an empty grey or white card.
 */
@Composable
fun DrawnCover(title: String?, modifier: Modifier = Modifier) {
    BoxWithConstraints(
        modifier.background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        // a small cover (a list row, the preview) has room for the bud only
        val withTitle = title != null && maxWidth >= 100.dp
        val markSize = maxWidth * 0.4f
        val fontSize = with(LocalDensity.current) { (maxWidth * 0.1f).coerceIn(12.dp, 28.dp).toSp() }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(maxWidth * 0.06f, Alignment.CenterVertically),
            modifier = Modifier.fillMaxSize().padding(maxWidth * 0.1f),
        ) {
            Icon(
                painterResource(Res.drawable.komalilly_mark),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                modifier = Modifier.size(markSize),
            )
            if (withTitle) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall
                        .copy(fontSize = fontSize, lineHeight = fontSize * 1.2f),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

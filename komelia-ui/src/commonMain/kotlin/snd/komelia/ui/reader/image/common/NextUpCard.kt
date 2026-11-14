// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import snd.komelia.ui.theme.coverShape
import snd.komelia.ui.theme.cornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import snd.komelia.ui.common.components.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_next_up
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_next_up_continue
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_finished
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_no_next_book
import org.jetbrains.compose.resources.stringResource
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.common.images.BookThumbnail
import snd.komelia.ui.reader.BookSourceIcon

/**
 * End-of-book page: what was finished, then a "Next up" card with the next book's cover, whether it will be
 * read from the device (house icon) or streamed, and a one-tap Continue. Turning the page still works too.
 */
@Composable
fun NextUpCard(
    finished: KomeliaBook,
    next: KomeliaBook?,
    onContinue: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.widthIn(max = 420.dp).padding(horizontal = 24.dp),
    ) {
        Text(stringResource(Res.string.reader_finished), style = MaterialTheme.typography.bodyMedium)
        Text(
            finished.metadata.title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))

        if (next == null) {
            Text(stringResource(Res.string.reader_no_next_book), style = MaterialTheme.typography.bodyLarge)
            return@Column
        }

        ElevatedCard(shape = cornerShape(12.dp)) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(16.dp),
            ) {
                Text(
                    stringResource(Res.string.reader_next_up),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                BookThumbnail(
                    next.id,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(width = 160.dp, height = 230.dp).clip(coverShape(6.dp)),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BookSourceIcon(isLocal = next.downloaded, size = 20.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        next.metadata.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(onClick = onContinue) {
                    Text(stringResource(Res.string.reader_next_up_continue))
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                }
            }
        }
    }
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.series.view

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_read_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_read_again_number
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_read_continue
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_read_continue_number
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_read_start
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_read_start_number
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_next_label_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_next_label_reading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_next_label_up_next
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.common.BookReadButton
import snd.komelia.ui.common.cards.isUnavailableOffline
import snd.komelia.ui.common.readIsSupported
import snd.komelia.ui.heartbeat.guardBookClick
import snd.komelia.ui.series.SeriesViewModel.NextRead

/**
 * The series page's main action: "Start #1", "Continue #3" or "Read #1 again", opening the reader on the
 * first book that isn't finished. Hidden when that book can't be read here (e.g. offline and not downloaded).
 */
@Composable
fun SeriesReadButton(
    nextRead: NextRead?,
    onRefresh: suspend () -> Unit,
    onRead: (KomeliaBook, markProgress: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** fork: false when the book's title goes elsewhere ([SeriesNextReadTitle] under a row of buttons) */
    showTitle: Boolean = true,
    /** fork: the button fills the width it's given (phones: the row beside Download and Find details) */
    stretch: Boolean = false,
) {
    // re-check whenever the page is shown again, e.g. coming back from the reader
    LaunchedEffect(Unit) { onRefresh() }
    val next = nextRead ?: return
    val book = next.book
    if (book.deleted || isUnavailableOffline(book) || !readIsSupported(book)) return

    val number = book.metadata.number.trim()
    val label = if (number.isEmpty()) when (next.kind) {
        NextRead.Kind.START -> stringResource(Res.string.series_read_start)
        NextRead.Kind.CONTINUE -> stringResource(Res.string.series_read_continue)
        NextRead.Kind.AGAIN -> stringResource(Res.string.series_read_again)
    } else when (next.kind) {
        NextRead.Kind.START -> stringResource(Res.string.series_read_start_number, number)
        NextRead.Kind.CONTINUE -> stringResource(Res.string.series_read_continue_number, number)
        NextRead.Kind.AGAIN -> stringResource(Res.string.series_read_again_number, number)
    }
    // while the server is down, a streamed book explains itself instead of failing in the reader
    val read = guardBookClick(book) { onRead(book, true) } ?: return

    Column(modifier) {
        BookReadButton(
            onRead = read,
            onIncognitoRead = { onRead(book, false) },
            label = label,
            stretch = stretch,
        )
        if (showTitle) {
            Spacer(Modifier.height(4.dp))
            SeriesNextReadTitle(nextRead)
        }
    }
}

/**
 * fork: which book the Read button opens, under the button (or under its row of buttons): "Up next: …", "Reading: …"
 * or "Again: …", the label in bold and some space below so it doesn't run into the description.
 */
@Composable
fun SeriesNextReadTitle(nextRead: NextRead?) {
    val book = nextRead?.book ?: return
    if (book.deleted || isUnavailableOffline(book) || !readIsSupported(book)) return
    val label = stringResource(
        when (nextRead.kind) {
            NextRead.Kind.START -> Res.string.series_next_label_up_next
            NextRead.Kind.CONTINUE -> Res.string.series_next_label_reading
            NextRead.Kind.AGAIN -> Res.string.series_next_label_again
        }
    )
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.tertiary)) {
                append(label)
            }
            append("  ")
            append(book.metadata.title)
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 2.dp),
    )
}

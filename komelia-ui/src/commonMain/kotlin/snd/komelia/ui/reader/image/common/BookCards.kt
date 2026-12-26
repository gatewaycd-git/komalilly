// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import snd.komelia.ui.common.components.CARD_ROW
import snd.komelia.ui.common.components.SteadyRow
import snd.komelia.ui.common.components.SteadyItem
import snd.komelia.ui.common.components.ChipText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ElevatedCard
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
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_continue_from
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_finished
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_next_up
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_opens_alone_open
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_no_next_book
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_no_previous_book
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_now_reading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_from_cover
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_turn_previous_book
import org.jetbrains.compose.resources.stringResource
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.common.components.Button
import snd.komelia.ui.common.components.OutlinedButton
import snd.komelia.ui.common.images.BookThumbnail
import snd.komelia.ui.reader.BookSourceIcon
import snd.komelia.ui.reader.image.ReaderState.WayIn
import snd.komelia.ui.reader.image.paged.PagedReaderState.TransitionPage
import snd.komelia.ui.theme.cornerShape
import snd.komelia.ui.theme.coverShape

/**
 * What is shown past a book's last page and before its first one: the book that was read, and a card with the one
 * that comes next, or before, with its cover and the ways into it. Turning the page goes there too: on to the next
 * book's cover, or back to the last page of the book before.
 */
@Composable
fun BookCards(
    page: TransitionPage,
    wayInto: (KomeliaBook) -> WayIn,
    onOpen: (page: Int) -> Unit,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val isAfter = page is TransitionPage.BookEnd
    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        // a phone held sideways: the cover beside the words, or the buttons are below the screen
        val isLow = maxHeight < LOW_SCREEN
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.widthIn(max = if (isLow) 600.dp else 420.dp).padding(horizontal = 24.dp),
        ) {
            Text(
                stringResource(if (isAfter) Res.string.reader_finished else Res.string.reader_now_reading),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                page.currentBook.metadata.title,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                maxLines = if (isLow) 1 else 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(if (isLow) 6.dp else 24.dp))
            val other = page.otherBook
            if (other == null) Text(
                stringResource(if (isAfter) Res.string.reader_no_next_book else Res.string.reader_no_previous_book),
                style = MaterialTheme.typography.bodyLarge,
            ) else BookCard(
                label = stringResource(
                    if (isAfter) Res.string.reader_next_up else Res.string.reader_turn_previous_book
                ),
                book = other,
                isLow = isLow,
            ) { WaysIn(wayInto(other), onOpen) }
        }
    }
}

/** On from the page the book was left on, when there is one, and from its cover. */
@Composable
private fun WaysIn(way: WayIn, onOpen: (page: Int) -> Unit) {
    val fromCover = stringResource(Res.string.reader_from_cover)
    val open = stringResource(Res.string.reader_opens_alone_open)
    val leftOffAt = way.leftOffAt
    val items = when {
        way.opensAlone -> listOf(SteadyItem { Button(onClick = { onOpen(1) }) { ChipText(open) } })
        leftOffAt == null -> listOf(SteadyItem { Button(onClick = { onOpen(1) }) { ChipText(fromCover) } })
        else -> listOf(
            SteadyItem {
                Button(onClick = { onOpen(leftOffAt) }) {
                    ChipText(stringResource(Res.string.reader_continue_from, leftOffAt))
                }
            },
            SteadyItem { OutlinedButton(onClick = { onOpen(1) }) { ChipText(fromCover) } },
        )
    }
    // on a phone one below the other: "Continue from page 120" must stay readable in every language
    SteadyRow(
        items,
        gap = 8.dp,
        rowGap = 0.dp,
        splitBelow = CARD_ROW,
        perNarrowRow = 1,
        alignment = Alignment.CenterHorizontally,
    )
}

/** A book's cover and title, whether it is read from the device (house icon) or streamed, and the way to it. */
@Composable
private fun BookCard(label: String, book: KomeliaBook, isLow: Boolean, button: @Composable () -> Unit) {
    val cover = @Composable {
        BookThumbnail(
            book.id,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(width = if (isLow) 110.dp else 160.dp, height = if (isLow) 158.dp else 230.dp)
                .clip(coverShape(6.dp)),
        )
    }
    val labelText = @Composable {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
    val title = @Composable {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BookSourceIcon(isLocal = book.downloaded, size = 20.dp)
            Spacer(Modifier.width(6.dp))
            Text(
                book.metadata.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    ElevatedCard(shape = cornerShape(12.dp)) {
        if (isLow) Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            cover()
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { labelText(); title(); button() }
        } else Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp),
        ) { labelText(); cover(); title(); button() }
    }
}

/** Below this the card with the cover above the words, both buttons and a long title may not fit. */
private val LOW_SCREEN = 600.dp

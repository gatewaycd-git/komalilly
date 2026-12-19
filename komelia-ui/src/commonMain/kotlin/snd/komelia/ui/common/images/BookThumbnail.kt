// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.images

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.flow.filterIsInstance
import snd.komelia.image.coil.BookDefaultThumbnailRequest
import snd.komelia.ui.LocalKomgaEvents
import snd.komga.client.book.KomgaBookId
import snd.komga.client.sse.KomgaEvent.ThumbnailBookEvent

@Composable
fun BookThumbnail(
    bookId: KomgaBookId,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    // fork (19 Dec): written on the drawn cover shown when there is no picture; null where the title is on the card
    drawnTitle: String? = null,
) {
    val komgaEvents = LocalKomgaEvents.current
    // fork: a cover changed on the server is shown at once. Asking again with the same request did nothing (an equal
    // value changes no state, and an identical image request isn't loaded again), so the image is started afresh.
    var changes by remember(bookId) { mutableIntStateOf(0) }

    LaunchedEffect(bookId) {
        komgaEvents.filterIsInstance<ThumbnailBookEvent>().collect {
            if (bookId == it.bookId) {
                changes++
            }
        }
    }

    key(changes) {
        ThumbnailImage(
            data = BookDefaultThumbnailRequest(bookId),
            cacheKey = bookId.value,
            contentScale = contentScale,
            modifier = modifier,
            drawnTitle = drawnTitle,
            drawWhenMissing = true,
        )
    }
}


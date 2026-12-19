// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.images

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import coil3.compose.AsyncImage
import snd.komelia.ui.settings.finddetails.FindDetailsPreview
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import snd.komelia.image.coil.SeriesDefaultThumbnailRequest
import snd.komelia.ui.LocalKomgaEvents
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent.ThumbnailBookEvent
import snd.komga.client.sse.KomgaEvent.ThumbnailSeriesEvent

@Composable
fun SeriesThumbnail(
    seriesId: KomgaSeriesId,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    // fork (19 Dec): written on the drawn cover shown when there is no picture; null where the title is on the card
    drawnTitle: String? = null,
) {
    val komgaEvents = LocalKomgaEvents.current
    // fork: a cover changed on the server is shown at once. Asking again with the same request did nothing (an equal
    // value changes no state, and an identical image request isn't loaded again), so the image is started afresh.
    var changes by remember(seriesId) { mutableIntStateOf(0) }

    LaunchedEffect(seriesId) {
        komgaEvents.collect {
            val eventSeriesId = when (it) {
                is ThumbnailSeriesEvent -> it.seriesId
                is ThumbnailBookEvent -> it.seriesId
                else -> null
            }
            if (eventSeriesId == seriesId) {
                changes++
            }
        }
    }
    // fork: the cover ticked in the Find details sheet, shown live until the sheet closes
    val previewCover = FindDetailsPreview.state.collectAsState().value[seriesId]?.coverUrl
    if (previewCover != null) {
        AsyncImage(model = previewCover, contentDescription = null, contentScale = contentScale, modifier = modifier)
        return
    }
    key(changes) {
        ThumbnailImage(
            data = SeriesDefaultThumbnailRequest(seriesId),
            cacheKey = seriesId.value,
            contentScale = contentScale,
            modifier = modifier,
            drawnTitle = drawnTitle,
            drawWhenMissing = true,
        )
    }
}


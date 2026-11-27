// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.images

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import coil3.compose.AsyncImage
import snd.komelia.ui.settings.finddetails.FindDetailsPreview
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
) {
    val komgaEvents = LocalKomgaEvents.current
    var requestData by remember(seriesId) { mutableStateOf(SeriesDefaultThumbnailRequest(seriesId)) }

    LaunchedEffect(seriesId) {
        komgaEvents.collect {
            val eventSeriesId = when (it) {
                is ThumbnailSeriesEvent -> it.seriesId
                is ThumbnailBookEvent -> it.seriesId
                else -> null
            }
            if (eventSeriesId == seriesId) {
                requestData = SeriesDefaultThumbnailRequest(seriesId)
            }
        }
    }
    // fork: the cover ticked in the Find details sheet, shown live until the sheet closes
    val previewCover = FindDetailsPreview.state.collectAsState().value[seriesId]?.coverUrl
    if (previewCover != null) {
        AsyncImage(model = previewCover, contentDescription = null, contentScale = contentScale, modifier = modifier)
        return
    }
    ThumbnailImage(
        data = requestData,
        cacheKey = seriesId.value,
        contentScale = contentScale,
        modifier = modifier
    )
}


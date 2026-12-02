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
import snd.komelia.image.coil.ReadListDefaultThumbnailRequest
import snd.komelia.ui.LocalKomgaEvents
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.sse.KomgaEvent.ThumbnailReadListEvent

@Composable
fun ReadListThumbnail(
    readListId: KomgaReadListId,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
) {

    val komgaEvents = LocalKomgaEvents.current
    // fork: a cover changed on the server is shown at once. Asking again with the same request did nothing (an equal
    // value changes no state, and an identical image request isn't loaded again), so the image is started afresh.
    var changes by remember(readListId) { mutableIntStateOf(0) }
    LaunchedEffect(readListId) {
        komgaEvents.filterIsInstance<ThumbnailReadListEvent>().collect {
            if (it.readListId == readListId) changes++
        }
    }

    key(changes) {
        ThumbnailImage(
            data = ReadListDefaultThumbnailRequest(readListId),
            cacheKey = readListId.value,
            contentScale = contentScale,
            modifier = modifier
        )
    }

}

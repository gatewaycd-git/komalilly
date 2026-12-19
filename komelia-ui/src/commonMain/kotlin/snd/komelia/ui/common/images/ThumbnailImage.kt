// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.images

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision

@Composable
fun ThumbnailImage(
    data: Any,
    cacheKey: String,
    contentScale: ContentScale = ContentScale.Fit,
    placeholder: Painter? = NoopPainter,
    modifier: Modifier = Modifier,
    // fork (19 Dec): no picture to show: a drawn cover ([DrawnCover]) with this title, where [drawWhenMissing]
    drawnTitle: String? = null,
    drawWhenMissing: Boolean = false,
) {
    val context = LocalPlatformContext.current
    val request = remember(data, cacheKey) {
        ImageRequest.Builder(context)
            .data(data)
            .memoryCacheKey(cacheKey)
            .memoryCacheKeyExtra(
                "scale",
                when (contentScale) {
                    ContentScale.Fit -> "Fit"
                    ContentScale.Crop -> "Crop"
                    else -> ""
                }
            )
            .diskCacheKey(cacheKey)
            .precision(Precision.EXACT)
            .crossfade(true)
            .build()
    }

    var missing by remember(data, cacheKey) { mutableStateOf(false) }
    if (drawWhenMissing && missing) {
        DrawnCover(drawnTitle, modifier)
        return
    }
    AsyncImage(
        onError = { missing = true },
        model = request,
        contentDescription = null,
        modifier = modifier,
        placeholder = placeholder,
        contentScale = contentScale,
        filterQuality = FilterQuality.None
    )
}

object NoopPainter : Painter() {
    override val intrinsicSize: Size = Size.Zero
    override fun DrawScope.onDraw() {}
}

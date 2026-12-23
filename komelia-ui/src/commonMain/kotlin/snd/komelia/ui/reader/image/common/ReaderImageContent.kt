// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_page_loading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_page_downloading
import snd.komelia.ui.reader.BookSourceIcon
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import snd.komelia.image.ReaderImage
import snd.komelia.image.ReaderImageResult

/** fork: whether the open book's pages come from a downloaded copy (null: not known), for the page placeholder. */
val LocalReaderIsLocalCopy = compositionLocalOf<Boolean?> { null }

/** fork: whether the open book is in a library added from the device, for the words about a page that failed. */
val LocalReaderIsLocalLibrary = compositionLocalOf { false }

/** fork (19 Dec): the library of the book being read, to find its folder's mark beside the bud. */
val LocalReaderLibraryId = compositionLocalOf<String?> { null }

/** Width to height of the sheet shown while a page is loaded. */
internal const val LOADING_PAGE_RATIO = 0.7f

@Composable
fun ReaderImageContent(imageResult: ReaderImageResult?) {
    when (imageResult) {
        is ReaderImageResult.Success -> ImageContent(imageResult.image)
        is ReaderImageResult.Error -> PageErrorCard(imageResult.throwable)

        null -> Box(
            modifier = Modifier.fillMaxHeight().aspectRatio(LOADING_PAGE_RATIO).background(Color.White),
            contentAlignment = Alignment.Center,
            content = {
                // fork: the tablet and "Loading" for a downloaded copy, the cloud and "Downloading" when streaming
                val isLocal = LocalReaderIsLocalCopy.current
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(color = Color.Black)
                    if (isLocal != null) BookSourceIcon(isLocal = isLocal, tint = Color.Black)
                    Text(
                        stringResource(
                            if (isLocal == true) Res.string.reader_page_loading else Res.string.reader_page_downloading
                        ),
                        color = Color.Black,
                    )
                }
            }
        )
    }
}

@Composable
private fun ImageContent(image: ReaderImage) {
    // reimplement collectAsState and call remember with image key,
    // this avoids unnecessary recomposition and flickering caused by attempt to render old value on image change
    // without remember key, old painter value is remembered until new value is collected from flow

    // could've been avoided by extracting flow collection to the top ancestor
    // and just accepting painter as function param here
    val painterState = remember(image) { mutableStateOf(image.painter.value) }
    LaunchedEffect(image) { image.painter.collect { painterState.value = it } }
    val errorState = remember(image) { mutableStateOf(image.error.value) }
    LaunchedEffect(image) { image.error.collect { errorState.value = it } }

    val error = errorState.value
    val painter = painterState.value
    if (error != null) {
        PageErrorCard(error)
    } else if (painter == null) {
        val density = LocalDensity.current
        val imageDisplaySize = image.displaySize.collectAsState().value
        val sizeModifier = remember(imageDisplaySize) {
            if (imageDisplaySize != null) {
                Modifier.size(with(density) {
                    DpSize(
                        imageDisplaySize.width.toDp(),
                        imageDisplaySize.height.toDp()
                    )
                })
            } else {
                Modifier.fillMaxHeight().aspectRatio(0.7f)
            }
        }
        Column(
            modifier = Modifier.animateContentSize().background(Color.White).then(sizeModifier),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator(color = Color.Black)
            // fork: where the page comes from, as in the loading placeholder
            LocalReaderIsLocalCopy.current?.let {
                BookSourceIcon(isLocal = it, tint = Color.Black, modifier = Modifier.padding(top = 8.dp))
            }
            Text("Processing...", color = Color.Black)
        }

    } else {
        Image(
            painter = painter,
            contentDescription = null,
        )
    }
}
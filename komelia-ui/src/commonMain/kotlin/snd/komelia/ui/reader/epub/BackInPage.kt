// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.epub

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import snd.webview.KomeliaWebview
import kotlin.time.Duration.Companion.seconds

/** For a page that was told of Back and doesn't listen for the next one. */
private val HANGS_AFTER = 1.seconds

/**
 * fork (25 Dec, 1.1): Back, and Escape while the app and not the page has the keyboard, close what is open in the page
 * first (a list, the grown covers, the bar), as in the reader for pictures. They closed the whole book. The page keeps
 * one question open with the app ([next], see back.ts) and does the rest, up to asking for the book to be closed.
 * A page that loads, hangs or has ended asks nothing: then the book is closed from here, with [close].
 */
internal class BackInPage(private val scope: CoroutineScope, private val close: () -> Unit) {
    private val listening = MutableStateFlow<CompletableDeferred<Unit>?>(null)

    suspend fun bind(webview: KomeliaWebview) = webview.bind<Unit, Unit>("nextBack") { next() }

    /** Until Back is pressed the next time. */
    suspend fun next() {
        val pressed = CompletableDeferred<Unit>()
        listening.value = pressed
        pressed.await()
    }

    fun onBack() {
        val page = listening.getAndUpdate { null }
        if (page == null) return close()
        page.complete(Unit)
        scope.launch {
            withTimeoutOrNull(HANGS_AFTER) { listening.first { it != null } } ?: close()
        }
    }
}

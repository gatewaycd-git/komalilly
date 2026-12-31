// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview.compose

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.unit.dp
import snd.webview.KomeliaWebview
import snd.webview.PageListener
import snd.webview.WebviewPanel
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.SwingUtilities
import kotlin.concurrent.thread

actual fun signInPageIsAvailable() = KomeliaWebview.hasPages

@Composable
actual fun SignInPage(
    address: String,
    portalCookies: Map<String, Map<String, String>>,
    onEvent: (SignInPageEvent) -> Unit,
    control: SignInPageControl,
    isCovered: Boolean,
    modifier: Modifier,
) {
    val currentOnEvent = rememberUpdatedState(onEvent)
    val panel = remember {
        val tell = { event: SignInPageEvent -> SwingUtilities.invokeLater { currentOnEvent.value(event) } }
        val pages = DesktopSignInPages(address, portalCookies, tell)
        WebviewPanel(onCreated = pages::open, onFailed = { tell(SignInPageEvent.Failed) }, onClosing = pages::forget)
    }
    SwingPanel(factory = { panel }, modifier = if (isCovered) Modifier.size(0.dp) else modifier)
}

private class DesktopSignInPages(
    private val address: String,
    private val portalCookies: Map<String, Map<String, String>>,
    private val onEvent: (SignInPageEvent) -> Unit,
) : PageListener {
    @Volatile
    private var browser: KomeliaWebview? = null
    private val watch = SignInPageWatch(
        address = address,
        load = { url -> browser?.run { ifOpen { loadPage(url) } } },
        onEvent = onEvent,
    )
    private val lastRequest = AtomicInteger()
    private val asked = ConcurrentHashMap<Int, CompletableFuture<String>>()

    fun open(created: KomeliaWebview) {
        browser = created
        // it is made in the thread that its loop runs in, so that one can't wait for the loop
        thread(name = "sign-in-page", isDaemon = true) {
            runCatching {
                created.start()
                val cookies = portalCookies.flatMap { (portal, own) ->
                    watch.knows(portal)
                    own.flatMap { (name, value) -> listOf(hostOf(portal), secureOf(portal), name, value) }
                }
                created.ifOpen { created.openPages(address, cookies.toTypedArray(), this) }
            }.onFailure {
                snd.webview.logger.warn(it) { "the sign-in page can't be opened" }
                onEvent(SignInPageEvent.Failed)
            }
        }
    }

    /** The sign-in is the app's to keep, not the browser's. */
    fun forget(closing: KomeliaWebview) {
        closing.ifOpen { closing.forgetPages(watch.portals.toTypedArray()) }
    }

    override fun page(event: Int, address: String): Boolean {
        when (event) {
            PageListener.MAY_OPEN -> return watch.mayOpen(address)
            PageListener.OPENED -> watch.opened(address)
            PageListener.SHOWN -> if (watch.shown(address)) readCookies()
            PageListener.EMPTY -> watch.empty()
            PageListener.CERTIFICATE_REFUSED -> watch.certificateRefused(address)
            PageListener.FAILED -> onEvent(SignInPageEvent.Failed)
        }
        return true
    }

    private fun readCookies() {
        val server = read(address)
        val portals = watch.portals.associateWith(::read)
        CompletableFuture.allOf(server, *portals.values.toTypedArray()).thenRun {
            val own = portals.mapValues { cookiesOf(it.value.join()) }.filterValues { it.isNotEmpty() }
            onEvent(SignInPageEvent.AtServer(cookiesOf(server.join()), own))
        }
    }

    private fun read(from: String): CompletableFuture<String> {
        val request = lastRequest.incrementAndGet()
        val answer = CompletableFuture<String>()
        asked[request] = answer
        browser?.run { ifOpen { readCookies(request, from, this@DesktopSignInPages) } }
        return answer
    }

    override fun cookies(request: Int, line: String) {
        asked.remove(request)?.complete(line)
    }

    private fun hostOf(portal: String) = originOf(portal).substringAfter("://").substringBefore(':')
    private fun secureOf(portal: String) = if (portal.startsWith("https://")) "secure" else ""
}

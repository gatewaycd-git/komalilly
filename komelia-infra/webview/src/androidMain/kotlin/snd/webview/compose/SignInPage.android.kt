// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview.compose

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import snd.webview.embeddedBrowser

actual fun signInPageIsAvailable() = embeddedBrowser() != null

@SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun SignInPage(
    address: String,
    portalCookies: Map<String, Map<String, String>>,
    onEvent: (SignInPageEvent) -> Unit,
    control: SignInPageControl,
    modifier: Modifier,
) {
    val currentOnEvent = rememberUpdatedState(onEvent)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView.setWebContentsDebuggingEnabled(false)
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                )
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                val client = SignInPageClient(Uri.parse(address)) { currentOnEvent.value(it) }
                webViewClient = client
                control.goBack = { canGoBack().also { if (it) goBack() } }
                client.start(this, address, portalCookies)
            }
        },
        onRelease = { view ->
            control.goBack = { false }
            (view.webViewClient as SignInPageClient).clean()
            view.destroy()
        },
    )
}

private class SignInPageClient(
    private val server: Uri,
    private val onEvent: (SignInPageEvent) -> Unit,
) : WebViewClient() {
    private val cookies = CookieManager.getInstance()
    private val portals = mutableSetOf<String>()

    /** The page being opened, also before the browser says that it starts. */
    private var opening: Uri? = server
    private var startedOver = false

    fun start(view: WebView, address: String, portalCookies: Map<String, Map<String, String>>) {
        cookies.setAcceptCookie(true)
        // whoever signed in here before is nobody any more
        cookies.removeAllCookies {
            for ((portal, own) in portalCookies) {
                portals += portal
                val secure = if (portal.startsWith("https://")) "; Secure" else ""
                for ((name, value) in own) cookies.setCookie(portal, "$name=$value; Path=/$secure")
            }
            view.loadUrl(address)
        }
    }

    /** The sign-in is the app's to keep, not the browser's. What books' pages keep there stays. */
    fun clean() {
        cookies.removeAllCookies(null)
        cookies.flush()
        portals.forEach { WebStorage.getInstance().deleteOrigin(it) }
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        if (!request.isForMainFrame) return false
        val unsafe = isUnsafe(request.url)
        if (unsafe) onEvent(SignInPageEvent.Failed)
        // another app's: the sign-in would end up there, not here
        val elsewhere = request.url.scheme != "https" && request.url.scheme != "http"
        if (!unsafe && !elsewhere) opening = request.url
        return unsafe || elsewhere
    }

    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
        opening = Uri.parse(url)
        // a form's answer comes here without being asked about above
        if (isUnsafe(Uri.parse(url))) {
            view.stopLoading()
            onEvent(SignInPageEvent.Failed)
        } else onEvent(SignInPageEvent.At(url))
    }

    override fun onPageFinished(view: WebView, url: String) {
        // an answer without a page gets the browser's own, technical one, and nothing else tells that it is shown
        view.evaluateJavascript("location.protocol") { protocol ->
            when {
                "chrome-error" !in protocol.orEmpty() -> pageShown(url)
                startedOver -> onEvent(SignInPageEvent.Failed)
                // the way back to the server is only open for a while: signed in too late, a new start goes through
                else -> {
                    startedOver = true
                    view.loadUrl(server.toString())
                }
            }
        }
    }

    private fun pageShown(url: String) {
        val at = Uri.parse(url)
        val origin = at.origin()
        if (origin != server.origin()) {
            if (at.scheme == "https" || at.scheme == "http") portals += origin
            return
        }
        val own = portals.associateWith { cookiesOf(cookies.getCookie(it)) }.filterValues { it.isNotEmpty() }
        onEvent(SignInPageEvent.AtServer(cookiesOf(cookies.getCookie(server.toString())), own))
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) onEvent(SignInPageEvent.Failed)
    }

    /** Without this, the page stays blank and nothing says why. */
    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        handler.cancel()
        // a picture's or a script's is left out, as in any browser
        val refused = Uri.parse(error.url)
        if (refused.origin() == opening?.origin()) onEvent(SignInPageEvent.CertificateRefused)
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        onEvent(SignInPageEvent.Failed)
        return true
    }

    /** What is typed there would be sent in the clear, though the server itself is reached securely. */
    private fun isUnsafe(url: Uri) = url.scheme == "http" && server.scheme == "https"

    private fun Uri.origin(): String = "$scheme://${encodedAuthority.orEmpty().substringAfterLast('@').lowercase()}"
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview.compose

import android.annotation.SuppressLint
import android.graphics.Bitmap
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
    isCovered: Boolean,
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
                val client = SignInPageClient(this, address) { currentOnEvent.value(it) }
                webViewClient = client
                control.goBack = { canGoBack().also { if (it) goBack() } }
                client.start(portalCookies)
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
    private val view: WebView,
    private val address: String,
    private val onEvent: (SignInPageEvent) -> Unit,
) : WebViewClient() {
    private val cookies = CookieManager.getInstance()
    private val watch = SignInPageWatch(address, view::loadUrl, onEvent)

    fun start(portalCookies: Map<String, Map<String, String>>) {
        cookies.setAcceptCookie(true)
        // whoever signed in here before is nobody any more
        cookies.removeAllCookies {
            for ((portal, own) in portalCookies) {
                watch.knows(portal)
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
        watch.portals.forEach { WebStorage.getInstance().deleteOrigin(it) }
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
        request.isForMainFrame && !watch.mayOpen(request.url.toString())

    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
        // a form's answer comes here without being asked about above
        if (url.startsWith("http") && !watch.mayOpen(url)) view.stopLoading() else watch.opened(url)
    }

    override fun onPageFinished(view: WebView, url: String) {
        // an answer without a page gets the browser's own, technical one, and nothing else tells that it is shown
        view.evaluateJavascript("location.protocol") { protocol ->
            if ("chrome-error" in protocol.orEmpty()) watch.empty() else if (watch.shown(url)) atServer()
        }
    }

    private fun atServer() {
        val own = watch.portals.associateWith { cookiesOf(cookies.getCookie(it)) }.filterValues { it.isNotEmpty() }
        onEvent(SignInPageEvent.AtServer(cookiesOf(cookies.getCookie(address)), own))
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) onEvent(SignInPageEvent.Failed)
    }

    /** Without this, the page stays blank and nothing says why. */
    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        handler.cancel()
        watch.certificateRefused(error.url)
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        onEvent(SignInPageEvent.Failed)
        return true
    }
}

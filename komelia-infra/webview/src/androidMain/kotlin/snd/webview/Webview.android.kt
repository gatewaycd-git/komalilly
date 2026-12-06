// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Message
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebMessagePort.WebMessageCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
import android.webkit.WebView
import android.webkit.WebViewClient
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.DataNode
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.parseInputStream
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.http.HeadersBuilder
import io.ktor.http.HttpMethod
import io.ktor.http.Url
import io.ktor.http.append
import io.ktor.http.contentType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import snd.webview.WebviewCallback.CallbackResponse
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.reflect.KClass
import kotlin.reflect.typeOf


val logger = KotlinLogging.logger("snd.webview.Webview")

@SuppressLint("SetJavaScriptEnabled")
actual class KomeliaWebview(private val webview: WebView) : WebViewClient(), AutoCloseable {
    val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }
    val mainDispatcherScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    /** fork: see [onRenderProcessGone] */
    internal var onGone: () -> Unit = {}
    private val isRunning = AtomicBoolean(false)
    private var currentUrl: Uri? = null
    private val bindFunctions = mutableMapOf<String, WebviewCallback>()
    private var interceptor: RequestInterceptor? = null
    private var incomingPort: WebMessagePort? = null
    private var outgoingPort: WebMessagePort? = null

    init {
        webview.settings.javaScriptEnabled = true
        webview.settings.mixedContentMode = MIXED_CONTENT_ALWAYS_ALLOW
        webview.settings.layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL
        webview.settings.setSupportZoom(true)
        webview.webViewClient = this
        webview.settings.setSupportMultipleWindows(true)
        webview.webChromeClient = newWindows()

        //TODO look into WebViewCompat.addWebMessageListener() and WebViewCompat.addDocumentStartJavaScript()
        // should be possible to inject js without modifying original html document
//        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
//            WebViewCompat.addDocumentStartJavaScript(webview, INIT_SCRIPT, setOf("*"))
//        }
    }

    actual suspend inline fun <reified JsArgs, reified Result> bind(
        name: String,
        function: JsCallback<JsArgs, Result>
    ) {
        bind(name) { id, jsRequest ->
            mainDispatcherScope.launch {
                runCatching {
                    val argsClass = typeOf<JsArgs>().classifier as KClass<*>
                    val resultClass = typeOf<Result>().classifier as KClass<*>

                    val arguments = json.decodeFromString<List<JsArgs>>(jsRequest)
                    val argument = if (argsClass == Unit::class) {
                        Unit as JsArgs
                    } else {
                        arguments[0]
                    }

                    val result = function.run(argument)

                    if (resultClass == Unit::class) {
                        bindReturn(id, json.encodeToString(CallbackResponse("")))
                    } else {
                        val json = json.encodeToString<CallbackResponse<Result>>(CallbackResponse(result))
                        bindReturn(id, json)
                    }
                }.onFailure { error ->
                    logger.error(error) {
                        "Encountered error during execution of bind function \"$name\"; js params: $jsRequest"
                    }
                    val message = json.encodeToString<CallbackResponse<String>>(
                        CallbackResponse(error.message ?: error.stackTraceToString())
                    )
                    bindReject(id, message)
                }
            }
        }
    }

    actual fun navigate(uri: String) {
        mainDispatcherScope.launch {
            currentUrl = Uri.parse(uri)
            if (isRunning.get()) {
                webview.loadUrl(uri)
            }
        }
    }

    actual fun registerRequestInterceptor(handler: RequestInterceptor) {
        mainDispatcherScope.launch {
            interceptor = handler
        }
    }

    actual fun start() {
        mainDispatcherScope.launch {
            if (!isRunning.compareAndSet(false, true)) return@launch
            currentUrl?.let {
                webview.loadUrl(it.toString())
            }
        }
    }

    override fun close() {}

    /** fork: the page's process crashed or was ended for memory. Not answered with true, the whole app ends with it. */
    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        logger.warn { "The web page's process ended (crashed: ${detail.didCrash()})" }
        isRunning.set(false)
        onGone()
        return true
    }

    suspend fun bind(name: String, callback: WebviewCallback) {
        withContext(Dispatchers.Main) {
            bindFunctions[name] = callback

            webview.evaluateJavascript(
                """
                  if (window.__webview__) {
                    window.__webview__.onBind(${json.encodeToString(name)});
                  }
                """,
                null
            )
        }
    }

    private suspend fun resolve(id: String, status: Int, result: String) {
        withContext(Dispatchers.Main) {
            webview.evaluateJavascript(
                """
              window.__webview__.onReply(
                ${json.encodeToString(id)}, $status, ${json.encodeToString(result)}
              )
            """,
                null
            )
        }
    }

    suspend fun bindReturn(id: String, result: String) {
        resolve(id, 0, result)
    }

    suspend fun bindReject(id: String, message: String) {
        resolve(id, -1, message)
    }

    // TODO non blocking
    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        // fork: what the app refuses (an address outside the book's server) is refused. With null, as it was, the
        // browser fetched it from the network itself, so a book could reach the internet
        val response = runBlocking { interceptor?.run(request = request.toResourceRequest()) } ?: return refused()

        if (currentUrl == request.url) {
            val htmlDocument = Ksoup.parseInputStream(response.data.inputStream(), "")

            val bindScriptElement = Element("script")
            bindScriptElement.appendChild(DataNode(createBindScript()))
            htmlDocument.head().prependChild(bindScriptElement)

            val initScriptElement = Element("script")
            initScriptElement.appendChild(DataNode(INIT_SCRIPT))
            htmlDocument.head().prependChild(initScriptElement)

            return WebResourceResponse(
                "text/html",
                "utf-8",
                htmlDocument.outerHtml().byteInputStream(Charsets.UTF_8)
            )
        }

        return WebResourceResponse(response.contentType, null, response.data.inputStream())
    }

    private fun refused() = WebResourceResponse(
        "text/plain", "utf-8", FORBIDDEN, "Forbidden", emptyMap(), ByteArray(0).inputStream()
    )

    /**
     * fork: the page is never left for another. A link in a book that leads to a website opens in the browser when
     * tapped, and only then.
     */
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        if (request.url == currentUrl) return false
        if (request.hasGesture()) openWebsite(view.context, request.url)
        return true
    }

    private fun openWebsite(context: Context, url: Uri) {
        val website = url.scheme == "https" || url.scheme == "http"
        if (!website || url.host == currentUrl?.host) return
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            logger.warn(e) { "No app to open a book's link" }
        }
    }

    /** fork: the Komga reader opens a book's link to a website in a new window; that is the browser's */
    private fun newWindows() = object : WebChromeClient() {
        override fun onCreateWindow(
            view: WebView, isDialog: Boolean, isUserGesture: Boolean, result: Message
        ): Boolean {
            if (!isUserGesture) return false
            val window = WebView(view.context)
            window.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    openWebsite(view.context, request.url)
                    view.post { view.destroy() }
                    return true
                }

                // only the address is wanted, nothing is loaded
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) = refused()
            }
            (result.obj as WebView.WebViewTransport).webView = window
            result.sendToTarget()
            return true
        }
    }

    private fun WebResourceRequest.toResourceRequest() = ResourceRequest(
        url = Url(this.url.toString()),
        method = HttpMethod.parse(this.method),
        requestHeaders = HeadersBuilder()
            .apply { this@toResourceRequest.requestHeaders.forEach { (k, v) -> append(k, v) } }
            .build()
    )

    override fun onPageFinished(view: WebView, url: String) {
        val channel = view.createWebMessageChannel()
        this.incomingPort = channel[0]
        this.outgoingPort = channel[1]
        channel[0].setWebMessageCallback(object : WebMessageCallback() {
            override fun onMessage(port: WebMessagePort, message: WebMessage) {
                val webMessage = json.decodeFromString<WebviewMessage>(message.data)
                val callback = bindFunctions[webMessage.method]
                if (callback == null) {
                    mainDispatcherScope.launch {
                        bindReject(webMessage.id, "Function not found")
                    }
                    return
                }
                callback.run(webMessage.id, webMessage.params.toString())
            }
        })
        view.postWebMessage(WebMessage("", arrayOf(outgoingPort)), requireNotNull(currentUrl))
    }


    private fun createBindScript(): String {
        val jsNames = json.encodeToString(bindFunctions.keys)
        return """
                'use strict';
                var methods = $jsNames;
                methods.forEach(function(name){
                  window.__webview__.onBind(name);
                })
            """
    }
}

private const val FORBIDDEN = 403

actual fun webviewIsAvailable() = true

// adapted from https://github.com/webview/webview/blob/1e1298331e687e23871a61854a016df45c8e419c/core/include/webview/detail/engine_base.hh#L203
private const val INIT_SCRIPT = """
(function() {
  'use strict';
  var port;
  var initQueue = [];
  window.onmessage = function(e) {
    port = e.ports[0];
    initQueue.forEach((el) => port.postMessage(JSON.stringify(el)));
    initQueue = [];
    window.onmessage = undefined;
  }
  
  function generateId() {
    var crypto = window.crypto || window.msCrypto;
    var bytes = new Uint8Array(16);
    crypto.getRandomValues(bytes);
    return Array.prototype.slice.call(bytes).map(function(n) {
      var s = n.toString(16);
      return ((s.length % 2) == 1 ? '0' : '') + s;
    }).join('');
  }
  var Webview = (function() {
    var _promises = {};
    function Webview_() {}
    Webview_.prototype.call = function(method) {
      var _id = generateId();
      var _params = Array.prototype.slice.call(arguments, 1);
      var promise = new Promise(function(resolve, reject) {
        _promises[_id] = { resolve, reject };
      });
      var message = { id: _id, method: method, params: _params};
      if(port == undefined){
        initQueue.push(message);
      } else{
        port.postMessage(JSON.stringify(message))
      }
      return promise;
    };
    Webview_.prototype.onReply = function(id, status, result) {
      var promise = _promises[id];
      if (result !== undefined) {
        try {
          result = JSON.parse(result);
        } catch (e) {
          promise.reject(new Error("Failed to parse binding result as JSON"));
          return;
        }
      }
      if (status === 0) {
        promise.resolve(result);
      } else {
        promise.reject(result);
      }
    };
    Webview_.prototype.onBind = function(name) {
      if (window.hasOwnProperty(name)) {
        throw new Error('Property "' + name + '" already exists');
      }
      window[name] = (function() {
        var params = [name].concat(Array.prototype.slice.call(arguments));
        return Webview_.prototype.call.apply(this, params);
      }).bind(this);
    };
    Webview_.prototype.onUnbind = function(name) {
      if (!window.hasOwnProperty(name)) {
        throw new Error('Property "' + name + '" does not exist');
      }
      delete window[name];
    };
    return Webview_;
  })();
  window.__webview__ = new Webview();
})(); 
"""

fun interface WebviewCallback {
    fun run(id: String, request: String)

    @Serializable
    data class CallbackResponse<T>(
        val result: T
    )
}

@Serializable
data class WebviewMessage(
    val id: String,
    val method: String,
    val params: JsonArray
)

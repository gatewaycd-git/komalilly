// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview

import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.http.Headers
import io.ktor.http.HttpMethod
import io.ktor.http.Url
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.future.asCompletableFuture
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import snd.jni.Managed
import snd.jni.NativePointer
import snd.webview.WebviewCallback.CallbackResponse
import java.awt.Component
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.io.encoding.Base64
import kotlin.reflect.KClass
import kotlin.reflect.typeOf

val logger = KotlinLogging.logger("snd.webview.Webview")

actual class KomeliaWebview private constructor(
    ptr: NativePointer,
) : AutoCloseable, Managed(ptr, WebViewFinalizer(ptr)) {
    val coroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }
    val base64 = Base64.Default

    private val isLoopAskedFor = AtomicBoolean(false)
    private val running = CompletableFuture<Unit>()
    private var isClosing = false

    private class WebViewFinalizer(private var ptr: Long) : Runnable {
        override fun run() = destroy(ptr)
    }

    actual fun start() {
        runLoop()
        running.get()
    }

    private fun runLoop() {
        if (!isLoopAskedFor.compareAndSet(false, true)) return
        mainLoopExecutor.execute {
            runCatching { runMainLoop { running.complete(Unit) } }.onFailure {
                logger.error(it) { "the web view's loop ended with an error" }
                running.completeExceptionally(it)
            }
        }
    }

    /**
     * fork (24 Dec): its window is taken down by its own loop only. Left before that ran, the window stayed, and the
     * app waited for it without end; so then the loop runs for that.
     */
    override fun close() {
        synchronized(this) { isClosing = true }
        runLoop()
        running.whenComplete { _, _ -> synchronized(this) { super.close() } }
    }

    actual suspend inline fun <reified JsArgs, reified Result> bind(
        name: String,
        function: JsCallback<JsArgs, Result>
    ) {
        val callback = WebviewCallback { id, jsRequest ->
            coroutineScope.launch {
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
                    if (isClosed) return@launch

                    if (resultClass == Unit::class) {
                        val jsonString = json.encodeToString(CallbackResponse(""))
                        val base64 = base64.encode(jsonString.encodeToByteArray())
                        ifOpen { bindReturn(id, base64) }
                    } else {
                        val jsonString = json.encodeToString<CallbackResponse<Result>>(CallbackResponse(result))
                        val base64 = base64.encode(jsonString.encodeToByteArray())
                        ifOpen { bindReturn(id, base64) }
                    }
                }.onFailure { error ->
                    logger.error(error) {
                        "Encountered error during execution of bind function \"$name\"; js params: $jsRequest"
                    }
                    val message = json.encodeToString<CallbackResponse<String>>(
                        CallbackResponse(error.message ?: error.stackTraceToString())
                    )
                    ifOpen { bindReject(id, message) }
                }
            }
        }
        ifOpen { bind(name, callback) }
    }

    actual fun registerRequestInterceptor(handler: RequestInterceptor) {
        val callback = RequestInterceptorCallback { uri ->
            coroutineScope.async {
                handler.run(
                    ResourceRequest(
                        url = Url(uri),
                        method = HttpMethod.Get,
                        requestHeaders = Headers.Empty
                    )
                )
            }.asCompletableFuture()
        }
        ifOpen { setRequestInterceptor(callback) }
    }

    actual fun navigate(uri: String) = ifOpen { load(uri) }

    /**
     * fork: not while it is being closed: a call to a web view that is gone ends the app, and so can one from here
     * while its own thread takes it down.
     */
    fun ifOpen(call: () -> Unit) = synchronized(this) { if (!isClosing && !isClosed) call() }

    private external fun setRequestInterceptor(handler: RequestInterceptorCallback)

    private external fun load(uri: String)

    external fun updateSize(width: Int, height: Int)

    /** fork: the keyboard to the page, as if it had been clicked. Only while its window is the one in use. */
    external fun focus()

    /**
     * fork (27 Dec): makes this a browser for the pages of a sign-in service, which go where they like: it starts at
     * [address] with these [cookies] and no others. Each is a host, "secure" or "", its name and its value.
     */
    external fun openPages(address: String, cookies: Array<String>, listener: PageListener)

    /** After [openPages]: goes to [address]. */
    external fun loadPage(address: String)

    /** After [openPages]: the cookies the browser would send to [address], to the listener as [request]. */
    external fun readCookies(request: Int, address: String, listener: PageListener)

    /** After [openPages]: no cookies are left, nor what these [origins] kept. */
    external fun forgetPages(origins: Array<String>)

    external fun bind(name: String, callback: WebviewCallback)

    external fun bindReturn(id: String, result: String)

    external fun bindReject(id: String, message: String)

    private external fun runMainLoop(startCallback: Runnable)

    companion object {
        val mainLoopExecutor: ExecutorService by lazy { Executors.newSingleThreadExecutor() }

        /**
         * fork (24 Dec): [onFailed] when there is no web view, for instance as the computer has none; it was an empty
         * reader, or the end of the app. The web views are made and run in one thread, so also when another one has it.
         */
        fun webview(window: Component, onLoad: (KomeliaWebview) -> Unit, onFailed: (WebviewFailure) -> Unit) {
            val isDecided = AtomicBoolean(false)
            CompletableFuture.delayedExecutor(THREAD_WAIT_SECONDS, TimeUnit.SECONDS).execute {
                if (isDecided.compareAndSet(false, true)) onFailed(WebviewFailure.OTHER_IS_OPEN)
            }
            mainLoopExecutor.execute {
                if (!isDecided.compareAndSet(false, true)) return@execute
                val webview = runCatching {
                    val ptr = create(window)
                    if (ptr == 0L) throw WebviewException("no web view")
                    KomeliaWebview(ptr)
                }.onFailure { logger.error(it) { "can't make a web view" } }.getOrNull()
                if (webview != null) onLoad(webview) else onFailed(WebviewFailure.NOT_STARTED)
            }
        }

        /** One that is being closed is gone well before. */
        private const val THREAD_WAIT_SECONDS = 5L

        /** Whether the library this was built with has [openPages]. */
        val hasPages: Boolean by lazy {
            WebviewSharedLibraries.isAvailable && try {
                canOpenPages()
            } catch (e: UnsatisfiedLinkError) {
                logger.warn(e) { "an older library: no sign-in pages" }
                false
            }
        }

        @JvmStatic
        private external fun canOpenPages(): Boolean

        @JvmStatic
        private external fun create(window: Component): NativePointer

        @JvmStatic
        private external fun destroy(ptr: Long)
    }
}

fun interface WebviewCallback {
    fun run(id: String, request: String)

    @Serializable
    data class CallbackResponse<T>(val result: T)
}

fun interface RequestInterceptorCallback {
    fun run(uri: String): Future<ResourceLoadResult?>
}

actual fun webviewIsAvailable() = WebviewSharedLibraries.isAvailable
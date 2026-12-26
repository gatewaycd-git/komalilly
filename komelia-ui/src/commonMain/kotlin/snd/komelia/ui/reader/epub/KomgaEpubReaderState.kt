// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.epub

import cafe.adriel.voyager.navigator.Navigator
import snd.komelia.offline.local.LocalEpubMap
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.parser.Parser.Companion.xmlParser
import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import org.jetbrains.compose.resources.ExperimentalResourceApi
import snd.komelia.AppNotifications
import snd.komelia.AppWindowState
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.settings.EpubReaderSettingsRepository
import snd.komelia.ui.appLanguage
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.LoadState
import snd.komelia.ui.LoadState.Uninitialized
import snd.komelia.ui.MainScreen
import snd.komelia.ui.book.BookScreen
import snd.komelia.ui.book.bookScreen
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.reader.issues.EpubIssues
import snd.komelia.ui.reader.issues.IssueList
import snd.komelia.ui.reader.readerScreen
import snd.komelia.ui.platform.PlatformType.WEB_KOMF
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.R2Progression
import snd.komga.client.readlist.KomgaReadListId
import snd.webview.KomeliaWebview
import snd.webview.ResourceLoadResult

import kotlin.coroutines.cancellation.CancellationException

private val logger = KotlinLogging.logger("snd.komelia.ui.reader.epub.KomgaEpubReaderState")
private val resourceBaseUriRegex = "^http(s)?://.*/resource/".toRegex()

class KomgaEpubReaderState(
    bookId: KomgaBookId,
    book: KomeliaBook?,
    private val bookApi: KomgaBookApi,
    private val readListApi: KomgaReadListApi,
    /** fork (several servers): the address of the book's own server */
    private val serverUrl: Flow<String>,
    private val epubSettingsRepository: EpubReaderSettingsRepository,
    private val notifications: AppNotifications,
    private val markReadProgress: Boolean,
    private val windowState: AppWindowState,
    private val platformType: PlatformType,
    private val coroutineScope: CoroutineScope,
    private val bookSiblingsContext: BookSiblingsContext,
    private val onLoadFailed: (Throwable) -> Unit = {},
) : EpubReaderState {
    override val state = MutableStateFlow<LoadState<Unit>>(Uninitialized)
    override val book = MutableStateFlow(book)

    val bookId = MutableStateFlow(bookId)
    private val webview = MutableStateFlow<KomeliaWebview?>(null)
    private val navigator = MutableStateFlow<Navigator?>(null)

    override suspend fun initialize(navigator: Navigator) {
        this.navigator.value = navigator
        if (platformType == PlatformType.MOBILE) windowState.setFullscreen(true)
        if (state.value !is Uninitialized) return

        state.value = LoadState.Loading
        notifications.runCatchingToNotifications {
            Res.getUri("files/komga.html")
            if (book.value == null) book.value = bookApi.getOne(bookId.value)
            state.value = LoadState.Success(Unit)
        }.onFailure {
            state.value = LoadState.Error(it)
        }
    }

    override fun onWebviewCreated(webview: KomeliaWebview) {
        this.webview.value = webview
        coroutineScope.launch { loadEpub(webview) }
    }

    private val back = BackInPage(coroutineScope, ::closeWebview)

    override fun onBackButtonPress() = back.onBack()

    private fun leave(goOn: (Navigator) -> Unit) {
        webview.value?.close()
        if (platformType == PlatformType.MOBILE) windowState.setFullscreen(false)
        // once: a key or button pressed twice would leave two screens
        navigator.getAndUpdate { null }?.let(goOn)
    }

    override fun closeWebview() = leave { nav ->
        if (nav.canPop) nav.pop()
        else {
            val screen = book.value?.let { bookScreen(book = it, bookSiblingsContext = bookSiblingsContext) }
                ?: BookScreen(bookId = bookId.value, bookSiblingsContext = bookSiblingsContext)
            nav.replaceAll(MainScreen(screen))
        }
    }

    /** fork (25 Dec, 1.1): to another issue, from the strip of covers; whichever reader it needs opens it. */
    private fun jumpTo(issue: KomeliaBook) = leave { nav ->
        nav.replace(readerScreen(issue, markReadProgress, bookSiblingsContext))
    }

    private val issues = EpubIssues(
        issueList = IssueList(bookApi, readListApi, bookSiblingsContext, coroutineScope),
        bookApi = bookApi,
        book = this.book,
        theme = { appTheme },
        onOpen = ::jumpTo,
    )

    override var appTheme: snd.komelia.ui.Theme? = null

    // fork: split into the groups of calls the reader page makes (was one long function; same bindings)
    private suspend fun loadEpub(webview: KomeliaWebview) {
        bindBookCalls(webview, serverUrl)
        bindReaderCalls(webview)
        issues.bind(webview)
        back.bind(webview)
        interceptRequests(webview, serverUrl)

        webview.navigate("http://komelia/komga.html")
        webview.start()
    }

    /** The book, its progress, siblings, series, read list and contents, asked for by the reader page. */
    private suspend fun bindBookCalls(webview: KomeliaWebview, serverUrl: Flow<String>) {
        // fork: the reader's toolbars and menus follow the app theme (light/dark, accent, surfaces)
        webview.bind<Unit, JsonObject?>("getAppTheme") { appTheme?.let { epubThemeJson(it) } }
        webview.bind<Unit, String>("getLanguage") { appLanguage() }
        webview.bind<Unit, String>("bookId") {
            bookId.value.value
        }
        webview.bind<Unit, Boolean>("incognito") {
            !markReadProgress
        }
        webview.bind<KomgaBookId, KomeliaBook>("bookGet") { bookId: KomgaBookId ->
            val book = needed { bookApi.getOne(bookId) }
            this.book.value = book
            this.bookId.value = book.id
            book
        }
        webview.bind("bookGetProgression") { bookId: KomgaBookId ->
            // without it the book would open at its start, and that be saved as the place
            needed { bookApi.getReadiumProgression(bookId) }
                ?.let { progressionToWebview(it) }
        }

        @Serializable
        data class BookUpdateProgression(val bookId: KomgaBookId, val progression: R2Progression)
        webview.bind("bookUpdateProgression") { request: BookUpdateProgression ->
            bookApi.updateReadiumProgression(request.bookId, progressionFromWebview(request.progression))
        }

        webview.bind("bookGetBookSiblingNext") { bookId: KomgaBookId ->
            bookApi.getBookSiblingNext(bookId)
        }

        webview.bind("bookGetBookSiblingPrevious") { bookId: KomgaBookId ->
            bookApi.getBookSiblingPrevious(bookId)
        }

        webview.bind("readListGetOne") { readListId: KomgaReadListId ->
            readListApi.getOne(readListId)
        }

        webview.bind("d2ReaderGetContent") { href: String ->
            getD2Content(href)
        }
        webview.bind("d2ReaderGetContentBytesLength") { href: String ->
            proxyResourceRequest(bookApi, href, serverUrl).data.size
        }

        webview.bind("externalFetch") { href: String ->
            proxyResourceRequest(bookApi, href, serverUrl).data.decodeToString()
        }

        webview.bind("getPublication") { bookId: KomgaBookId ->
            bookApi.getWebPubManifest(bookId)
        }

    }

    /** fork (25 Dec): what the page can't do without: the app says so when it fails, the page would wait for ever. */
    private suspend fun <T> needed(call: suspend () -> T): T = try {
        call()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        onLoadFailed(e)
        throw e
    }

    /** Closing, the server address, the reader's own settings and fullscreen. */
    private suspend fun bindReaderCalls(webview: KomeliaWebview) {
        webview.bind<Unit, Unit>("closeBook") { closeWebview() }

        webview.bind<Unit, String>("getServerUrl") { baseUrlFor(bookId.value) }

        webview.bind<Unit, JsonObject>("getSettings") {
            epubSettingsRepository.getKomgaReaderSettings()
        }

        webview.bind<JsonObject, Unit>("saveSettings") { newSettings ->
            epubSettingsRepository.putKomgaReaderSettings(newSettings)
        }
        webview.bind<Unit, Boolean>("isFullscreenAvailable") {
            platformType != PlatformType.MOBILE
        }
        webview.bind<Unit, Boolean>("isFullscreen") { windowState.isFullscreen.first() }
        webview.bind<Unit, Unit>("toggleFullscreen") {
            val fullscreen = windowState.isFullscreen.first()
            windowState.setFullscreen(!fullscreen)
        }
    }

    /** The reader page itself from the app's files; everything else it loads goes through the app to Komga. */
    @OptIn(ExperimentalResourceApi::class)
    private fun interceptRequests(webview: KomeliaWebview, serverUrl: Flow<String>) {
        webview.registerRequestInterceptor { request ->
            runCatching {
                when (val urlString = request.url.toString()) {
                    "http://komelia/komga.html" -> {
                        val bytes = Res.readBytes("files/komga.html")
                        // fork: nothing in a book runs or reaches out (the web app's page is made another way)
                        val page = if (platformType == WEB_KOMF) bytes else withBookPolicy(bytes, serverUrl.first())
                        ResourceLoadResult(data = page, contentType = "text/html")
                    }

                    "http://komelia/favicon.ico" -> null
                    else -> proxyResourceRequest(bookApi, urlString, serverUrl)
                }
            }.onFailure { logger.catching(it) }.getOrNull()
        }
    }

    private val localEpubs = mutableMapOf<KomgaBookId, Boolean>()

    /** fork: a local library's EPUB has no server, so the reader addresses it on its own internal host. */
    private suspend fun baseUrlFor(id: KomgaBookId): String {
        val local = localEpubs.getOrPut(id) {
            runCatching { LocalEpubMap.isLocal(bookApi.getWebPubManifest(id)) }.getOrDefault(false)
        }
        return if (local) LocalEpubMap.BASE else serverUrl.first()
    }

    private suspend fun progressionToWebview(progress: R2Progression): R2Progression {
        val baseUrl = baseUrlFor(bookId.value)
        return progress.copy(
            locator = progress.locator.copy(
                href = "$baseUrl/api/v1/books/${bookId.value}/resource/${progress.locator.href}"
            )
        )
    }

    private fun progressionFromWebview(progress: R2Progression): R2Progression {
        return progress.copy(
            locator = progress.locator.copy(
                href = progress.locator.href.replace(resourceBaseUriRegex, "")
            )
        )
    }

    private suspend fun getD2Content(url: String): String? {
        return runCatching {
            val textResponse = proxyResourceRequest(
                bookApi = bookApi,
                urlString = url,
                serverUrl = serverUrl
            ).data.decodeToString()
            if (platformType == WEB_KOMF) {
                val document = Ksoup.parse(textResponse, xmlParser()) //strict xhtml rules
                addCrossOriginToElements(document)
                document.outerHtml()
            } else cleanBookXhtml(textResponse)
        }
            .onFailure {
                logger.catching(it)
                // the book's list of contents: the page can't show anything of it then
                if (url.endsWith("/manifest") && it !is CancellationException) onLoadFailed(it)
            }
            .getOrNull()
    }

    private fun addCrossOriginToElements(body: Element) {
        buildList {
            addAll(body.getElementsByTag("link"))
            addAll(body.getElementsByTag("img"))
            addAll(body.getElementsByTag("image"))
        }.forEach { it.attr("crossorigin", "use-credentials") }
    }
}
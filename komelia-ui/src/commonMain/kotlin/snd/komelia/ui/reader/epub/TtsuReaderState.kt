// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.epub

import org.jetbrains.compose.resources.getString
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.epub_preface
import kotlinx.serialization.json.JsonObject
import cafe.adriel.voyager.navigator.Navigator
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitMode
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.openFilePicker
import io.github.vinceglb.filekit.name
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.encodeURLPath
import io.ktor.http.path
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.ExperimentalResourceApi
import snd.komelia.AppNotifications
import snd.komelia.AppWindowState
import snd.komelia.fonts.UserFont
import snd.komelia.fonts.UserFontsRepository
import snd.komelia.fonts.getSystemFontNames
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.offline.local.LocalEpubMap
import snd.komelia.resolve
import snd.komelia.settings.EpubReaderSettingsRepository
import snd.komelia.settings.model.TtsuReaderSettings
import snd.komelia.settings.model.TtsuUserFont
import snd.komelia.ui.appLanguage
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.LoadState
import snd.komelia.ui.MainScreen
import snd.komelia.ui.book.BookScreen
import snd.komelia.ui.book.bookScreen
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.reader.issues.EpubIssues
import snd.komelia.ui.reader.issues.IssueList
import snd.komelia.ui.reader.readerScreen
import snd.komelia.ui.platform.PlatformType.WEB_KOMF
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.book.R2Device
import snd.komga.client.book.R2Location
import snd.komga.client.book.R2Locator
import snd.komga.client.book.R2LocatorText
import snd.komga.client.book.R2Positions
import snd.komga.client.book.R2Progression
import snd.komga.client.book.WPLink
import snd.komga.client.book.WPPublication
import snd.webview.KomeliaWebview
import snd.webview.ResourceLoadResult
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToLong
import kotlin.time.Clock
import kotlin.time.Instant

private val logger = KotlinLogging.logger("snd.komelia.ui.reader.epub.TtsuReaderState")
private val resourceBaseUriRegex = "^http(s)?://.*/resource/".toRegex()

class TtsuReaderState(
    bookId: KomgaBookId,
    book: KomeliaBook?,
    private val bookApi: KomgaBookApi,
    private val readListApi: KomgaReadListApi,
    private val notifications: AppNotifications,
    private val markReadProgress: Boolean,
    /** fork (several servers): the address of the book's own server */
    private val serverUrl: Flow<String>,
    private val epubSettingsRepository: EpubReaderSettingsRepository,
    private val fontsRepository: UserFontsRepository,
    private val windowState: AppWindowState,
    private val platformType: PlatformType,
    private val coroutineScope: CoroutineScope,
    private val bookSiblingsContext: BookSiblingsContext,
    private val onLoadFailed: (Throwable) -> Unit = {},
) : EpubReaderState {
    override val state = MutableStateFlow<LoadState<Unit>>(LoadState.Uninitialized)
    override val book = MutableStateFlow(book)

    val bookId = MutableStateFlow(bookId)
    private val webview = MutableStateFlow<KomeliaWebview?>(null)
    private val epubLoadTask = CompletableDeferred<TtuEpubData>()
    private val availableSystemFonts = MutableStateFlow<List<String>>(emptyList())
    private val selectedFontFile = MutableStateFlow<PlatformFile?>(null)
    private val navigator = MutableStateFlow<Navigator?>(null)

    /** Where the reader is, until that is saved; never set for a book read without recording. */
    private val unsavedPlace = MutableStateFlow<TtuBookmarkData?>(null)

    @OptIn(ExperimentalResourceApi::class)
    override suspend fun initialize(navigator: Navigator) {
        this.navigator.value = navigator
        if (platformType == PlatformType.MOBILE) windowState.setFullscreen(true)
        if (state.value !is LoadState.Uninitialized) return

        state.value = LoadState.Loading
        notifications.runCatchingToNotifications {
            Res.getUri("files/ttsu.html")

            if (book.value == null) book.value = bookApi.getOne(bookId.value)
            coroutineScope.launch {
                runCatching { epubLoadTask.complete(generateEpubHtml(bookId.value)) }
                    .onFailure {
                        logger.catching(it)
                        // told when the page asks for the book, see needed
                        epubLoadTask.completeExceptionally(it)
                    }
            }
            availableSystemFonts.value = getSystemFontNames()
            state.value = LoadState.Success(Unit)
        }.onFailure {
            state.value = LoadState.Error(it)
        }
    }

    override var appTheme: snd.komelia.ui.Theme? = null

    override fun onWebviewCreated(webview: KomeliaWebview) {
        this.webview.value = webview
        coroutineScope.launch { loadEpub(webview) }
    }

    private val back = BackInPage(coroutineScope, ::closeWebview)

    override fun onBackButtonPress() = back.onBack()

    private fun leave(goOn: (Navigator) -> Unit) {
        savePlaceOnLeaving()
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

    /** fork: the page saves the place after some seconds of rest; a book left sooner opened at the old place again. */
    private fun savePlaceOnLeaving() {
        val place = unsavedPlace.getAndUpdate { null } ?: return
        // this screen, and its scope with it, is gone in a moment
        coroutineScope.launch(NonCancellable) {
            notifications.runCatchingToNotifications { putBookmark(place) }
        }
    }

    // fork: split into the groups of calls the reader page makes (was one long function; same bindings)
    private suspend fun loadEpub(webview: KomeliaWebview) {
        bindBookCalls(webview)
        bindFontCalls(webview)
        bindWindowCalls(webview)
        issues.bind(webview)
        back.bind(webview)
        interceptRequests(webview)

        webview.navigate("http://komelia/ttsu.html")
        webview.start()
    }

    /** The book's contents, settings, bookmark (reading progress) and finishing the book. */
    private suspend fun bindBookCalls(webview: KomeliaWebview) {
        // fork: the reader's header, menus, settings and dialogs follow the app theme (light/dark, accent, surfaces)
        webview.bind<Unit, JsonObject?>("getAppTheme") { appTheme?.let { epubThemeJson(it) } }
        webview.bind<Unit, String>("getLanguage") { appLanguage() }
        webview.bind<Unit, String>("getCurrentBookId") { bookId.value.value }
        webview.bind<Unit, TtuBookData>("getBookData") {
            val data = needed { epubLoadTask.await() }
            TtuBookData(
                id = bookId.value.value,
                title = requireNotNull(book.value?.seriesTitle),
                styleSheet = data.stylesheet,
                elementHtml = data.element.html(),
                imageUrls = data.images.map { it.toString() },
                coverImage = null,
                hasThumb = false,
                characters = data.characterCount,
                sections = data.sections,
                lastBookModified = Clock.System.now().toEpochMilliseconds(),
                lastBookOpen = Clock.System.now().toEpochMilliseconds()
            )
        }

        webview.bind<Unit, TtsuReaderSettings>("getSettings") {
            val settings = epubSettingsRepository.getTtsuReaderSettings()
            // fork: manualBookmark too, or closing the book still recorded the place
            if (!markReadProgress) settings.copy(autoBookmark = false, manualBookmark = true)
            else settings
        }
        webview.bind<TtsuReaderSettings, Unit>("putSettings") {
            epubSettingsRepository.putTtsuReaderSettings(
                if (markReadProgress) it
                else {
                    // fork: those two are for this book only; any other change of a setting would have kept them
                    val stored = epubSettingsRepository.getTtsuReaderSettings()
                    it.copy(autoBookmark = stored.autoBookmark, manualBookmark = stored.manualBookmark)
                }
            )
        }
        // without it the book opened at its start, and that was then saved as the place
        webview.bind<Unit, TtuBookmarkData>("getBookmark") { needed { getBookmark() } }

        webview.bind<TtuBookmarkData, Unit>("putBookmark") {
            // unsaved until it is: the page doesn't wait long for a server when the book is left
            unsavedPlace.value = it
            putBookmark(it)
            unsavedPlace.compareAndSet(it, null)
        }
        webview.bind<TtuBookmarkData, Unit>("placeMoved") { if (markReadProgress) unsavedPlace.value = it }

        webview.bind<Unit, Unit>("closeBook") { closeWebview() }

        webview.bind<Unit, Unit>("completeBook") {
            bookApi.markReadProgress(bookId.value, KomgaBookReadProgressUpdateRequest(completed = true))
            unsavedPlace.value = null // the book is read: no place in it any more
            closeWebview()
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

    /** The system fonts, and fonts the user adds from a file. */
    private suspend fun bindFontCalls(webview: KomeliaWebview) {
        webview.bind<Unit, List<String>>("getAvailableFonts") {
            availableSystemFonts.value
        }

        webview.bind<Unit, String?>("openFilePickerForFonts") {
            val file: PlatformFile? = FileKit.openFilePicker(
                type = FileKitType.File(listOf("ttf", "otf", "woff2", "woff")),
                mode = FileKitMode.Single
            )
            selectedFontFile.value = file
            file?.name?.substringBeforeLast(".")
        }

        webview.bind<String, TtsuUserFont>("saveSelectedFont") { name ->
            val selectedFile = requireNotNull(selectedFontFile.value)
            val userFont = requireNotNull(UserFont.saveFontToAppDirectory(name, selectedFile))
            fontsRepository.putFont(userFont)
            TtsuUserFont(
                displayName = userFont.name,
                familyName = userFont.canonicalName,
                path = "/userfonts/${userFont.name}".encodeURLPath(),
                fileName = userFont.path.name
            )
        }
        webview.bind<Unit, List<TtsuUserFont>>("getStoredFonts") {
            fontsRepository.getAllFonts().map {
                TtsuUserFont(
                    displayName = it.name,
                    familyName = it.canonicalName,
                    path = "/userfonts/${it.name}".encodeURLPath(),
                    fileName = it.path.name
                )
            }
        }

        webview.bind<TtsuUserFont, Unit>("removeStoredFont") { font ->
            fontsRepository.getFont(font.displayName)?.let {
                it.deleteFontFile()
                fontsRepository.deleteFont(it)
            }
        }
    }

    private suspend fun bindWindowCalls(webview: KomeliaWebview) {
        webview.bind<Unit, Boolean>("isFullscreenAvailable") {
            platformType == PlatformType.DESKTOP
        }
        webview.bind<Unit, Boolean>("isFullscreen") {
            windowState.isFullscreen.first()
        }
        webview.bind<Boolean, Unit>("setFullscreen") {
            windowState.setFullscreen(it)
        }
    }

    /** The reader page and user fonts from the app's files; everything else it loads goes through the app. */
    @OptIn(ExperimentalResourceApi::class)
    private suspend fun interceptRequests(webview: KomeliaWebview) {
        webview.registerRequestInterceptor { request ->
            runCatching {
                val urlString = request.url.toString()
                when {
                    urlString == "http://komelia/ttsu.html" -> {
                        val bytes = Res.readBytes("files/ttsu.html")
                        // fork: nothing in a book runs or reaches out (the web app's page is made another way)
                        val page = if (platformType == WEB_KOMF) bytes else withBookPolicy(bytes, serverUrl.first())
                        ResourceLoadResult(data = page, contentType = "text/html")
                    }

                    urlString == "http://komelia/favicon.ico" -> null

                    urlString.startsWith("http://komelia/userfonts") -> {
                        val fontName = request.url.rawSegments.last()
                        val font = fontsRepository.getFont(fontName)?.let {
                            ResourceLoadResult(
                                data = it.getBytes(),
                                contentType = null
                            )
                        }
                        font
                    }

                    // fork: a local book's own pictures and fonts are on this host too; they were refused with the rest
                    urlString.startsWith("${LocalEpubMap.BASE}/api/") ->
                        proxyResourceRequest(bookApi, urlString, serverUrl)

                    urlString.startsWith("http://komelia") -> error("invalid request uri $urlString")
                    else -> proxyResourceRequest(bookApi, urlString, serverUrl)
                }
            }.onFailure { logger.catching(it) }.getOrNull()
        }
    }

    private suspend fun getBookmark(): TtuBookmarkData {
        val data = epubLoadTask.await()
        val progress = bookApi.getReadiumProgression(bookId.value)
            ?: return TtuBookmarkData(
                bookId = bookId.value.value,
                scrollX = null,
                scrollY = null,
                exploredCharCount = 0,
                progress = 0.0,
                lastBookmarkModified = Clock.System.now().toEpochMilliseconds(),
                chapterIndex = 0,
                chapterReference = requireNotNull(data.manifest.readingOrder.first().href),
            )

        val foundIndex = data.manifest.readingOrder
            .indexOfFirst { it.href?.replace(resourceBaseUriRegex, "") == progress.locator.href }
        // fork: progress in a chapter this list doesn't name (saved by another reader) used sections[-1] and
        // crashed opening the book; it now goes by the book's total progress, from the first chapter
        val section = data.sections.getOrNull(foundIndex)
        val chapterIndex = if (section == null) 0 else foundIndex
        val totalProgress = progress.locator.locations?.totalProgression?.toDouble() ?: .0
        val exploredCharCount = section?.let { placeInSection(data, it, progress.locator) }
            ?: (data.characterCount * totalProgress).roundToLong()

        return TtuBookmarkData(
            bookId = bookId.value.value,
            scrollX = null,
            scrollY = null,
            exploredCharCount = exploredCharCount,
            progress = totalProgress,
            lastBookmarkModified = Clock.System.now().toEpochMilliseconds(),
            chapterIndex = chapterIndex,
            chapterReference = requireNotNull(data.manifest.readingOrder.first().href),
        )
    }

    /**
     * The characters of the book before [place] in [section], or null when the place tells only the part of the book.
     * fork: by the words saved with it, if they are found (another reader's may not be), or else by the part of the
     * chapter. Komga's part of the book counts the page one is on as read: by it (until 25 Dec) a book just begun
     * opened a page after its start, so its cover was never seen.
     */
    private fun placeInSection(data: TtuEpubData, section: TtuSection, place: R2Locator): Long? {
        val part = place.locations?.progression
        val expected = (section.charactersWeight * (part ?: 0f)).roundToLong()
        val element = data.element.getElementById(section.reference)
        val byWords = place.text?.let { words -> element?.let { placeOf(it, words, expected) } }
        return (byWords ?: expected.takeIf { part != null })?.let { section.startCharacter + it }
    }

    private suspend fun putBookmark(bookmark: TtuBookmarkData) {
        val epubData = epubLoadTask.await()

        val manifestIndex = epubData.manifest.readingOrder.indexOfFirst { it.href == bookmark.chapterReference }
        if (manifestIndex == -1) return
        val manifestLink = epubData.manifest.readingOrder[manifestIndex]
        val type = manifestLink.type ?: return
        val epubSection = epubData.sections.find { it.reference == bookmark.chapterReference } ?: return

        val text = bookmark.exploredCharCount?.let { wordsAround(epubData, epubSection, it) }

        val chapterProgressPercentage = chapterProgress(epubSection, bookmark.exploredCharCount)

        // the chapter's known positions (page-like marks) just before and just after the reading point
        val chapterHref = bookmark.chapterReference.replace(resourceBaseUriRegex, "")
        val chapterPositions = epubData.positions.positions
            .filter { it.href == chapterHref }
            .mapNotNull { locator -> locator.locations?.let { ChapterPosition.of(it) } }
        val before = chapterPositions
            .filter { it.progression <= chapterProgressPercentage }
            .maxByOrNull { it.position }
        val after = chapterPositions
            .filter { it.progression > chapterProgressPercentage }
            .minByOrNull { it.position }

        if (before == null) return
        if (after != null && before.position > after.position) return

        val newProgression = R2Progression(
            modified = Instant.fromEpochMilliseconds(bookmark.lastBookmarkModified),
            device = R2Device("unused", "Komelia"),
            locator = R2Locator(
                href = bookmark.chapterReference.replace(resourceBaseUriRegex, ""),
                type = type,
                title = manifestLink.title,
                locations = R2Location(
                    fragment = emptyList(),
                    position = before.position,
                    progression = if (after == null) before.progression else chapterProgressPercentage,
                    totalProgression = bookmark.exploredCharCount
                        ?.let { it.toDouble() / epubData.characterCount }?.toFloat()
                ),
                text = text,
            )
        )
        bookApi.updateReadiumProgression(bookId.value, newProgression)
    }

    /**
     * How far into [section]'s own file (0 to 1) the reader is after [exploredCharCount] characters of the book.
     * fork (24 Dec): its own characters are charactersWeight; `characters` counts the files after it too when they
     * belong to the same chapter, and Komga was sent 17% for the middle of a file.
     */
    private fun chapterProgress(section: TtuSection, exploredCharCount: Long?): Float {
        if (exploredCharCount == null || section.charactersWeight == 0L) return 0f
        val read = (exploredCharCount - section.startCharacter).toDouble() / section.charactersWeight
        return read.toFloat().coerceIn(0f, 1f)
    }

    private fun wordsAround(epubData: TtuEpubData, epubSection: TtuSection, exploredCharCount: Long): R2LocatorText? {
        val elem = epubData.element.getElementById(epubSection.reference) ?: return null
        return wordsAround(elem, exploredCharCount - epubSection.startCharacter)
    }

    data class Chapter(
        val href: String,
        val data: String,
    )

    /** A position mark of a chapter that has both its number and its progression. */
    private data class ChapterPosition(val position: Int, val progression: Float) {
        companion object {
            fun of(locations: R2Location): ChapterPosition? {
                val position = locations.position ?: return null
                val progression = locations.progression ?: return null
                return ChapterPosition(position, progression)
            }
        }
    }

    // fork: split into wrapChapter / addSection / combinedStylesheet (was one long function; same steps)
    private suspend fun generateEpubHtml(bookId: KomgaBookId): TtuEpubData {
        val manifest = bookApi.getWebPubManifest(bookId)
        val positions = bookApi.getReadiumPositions(bookId)
        val sections = mutableListOf<TtuSection>()
        val result = Element("div")

        var currentCharCount = 0L
        var currentMainChapterIndex: Int? = null
        val images = mutableListOf<Url>()

        val tocEntries: Map<String, String> = flattenToc(manifest.toc)
        val preface = getString(Res.string.epub_preface)
        // every chapter is fetched at once, then read in order
        val chapters = manifest.readingOrder
            .mapNotNull { it.href }
            .map { href ->
                coroutineScope.async {
                    Chapter(href, proxyResourceRequest(bookApi, href, serverUrl).data.decodeToString())
                }
            }

        for (deferredChapter in chapters) {
            val chapter = deferredChapter.await()
            val chapterElement = wrapChapter(chapter, manifest, images)
            result.appendChild(chapterElement)

            val chapterCharCount = charCountForElement(chapterElement)
            currentMainChapterIndex = addSection(
                sections = sections,
                chapter = chapter,
                tocTitle = tocEntries[chapter.href],
                preface = preface,
                chapterCharCount = chapterCharCount,
                currentCharCount = currentCharCount,
                currentMainChapterIndex = currentMainChapterIndex,
            )
            currentCharCount += chapterCharCount
        }

        return TtuEpubData(
            element = result,
            stylesheet = combinedStylesheet(manifest, serverUrl),
            characterCount = currentCharCount,
            sections = sections,
            images = images,
            manifest = manifest,
            positions = positions
        )
    }

    /**
     * [chapter]'s body in the wrappers the ttsu reader expects (keeping the chapter's own html and body classes),
     * with its pictures pointed at the book's files and added to [images].
     */
    private fun wrapChapter(chapter: Chapter, manifest: WPPublication, images: MutableList<Url>): Element {
        val chapterDocument = Ksoup.parse(chapter.data)
        if (platformType == WEB_KOMF) {
            addCrossOriginToElements(chapterDocument)
        }

        val chapterBody = chapterDocument.body()
        cleanBookHtml(chapterBody)
        // fork (24 Dec): one blank page, or one with nothing but bare text, kept the whole book from opening
        val htmlClass = chapterDocument.selectFirst("html")?.className() ?: ""
        val chapterBodyId = chapterBody.id().ifBlank { null }
        val chapterBodyClass = chapterBody.className()

        images.addAll(scanAndReplaceImagePaths(manifest, Url(chapter.href), chapterBody))

        val childBodyDiv = Element("div")
        childBodyDiv.addClass("ttu-book-body-wrapper $chapterBodyClass")
        chapterBodyId?.let { childBodyDiv.id(it) }
        childBodyDiv.html(chapterBody.html())

        val childHtmlDiv = Element("div")
        childHtmlDiv.addClass("ttu-book-html-wrapper $htmlClass")
        childHtmlDiv.appendChild(childBodyDiv)

        val childWrapperDiv = Element("div")
        childWrapperDiv.id(chapter.href)
        childWrapperDiv.appendChild(childHtmlDiv)
        return childWrapperDiv
    }

    /**
     * Adds [chapter] to the reader's chapter list: a chapter named in the table of contents starts a main chapter;
     * one that isn't counts toward the main chapter before it (or, before any, makes one called [preface]). Returns the
     * index of the main chapter now current.
     */
    private fun addSection(
        sections: MutableList<TtuSection>,
        chapter: Chapter,
        tocTitle: String?,
        preface: String,
        chapterCharCount: Long,
        currentCharCount: Long,
        currentMainChapterIndex: Int?,
    ): Int {
        if (tocTitle != null) {
            val startCharacter = currentMainChapterIndex
                ?.let { sections[it].startCharacter + sections[it].characters }
                ?: 0L
            sections.add(
                TtuSection(
                    reference = chapter.href,
                    charactersWeight = chapterCharCount,
                    label = tocTitle,
                    startCharacter = startCharacter,
                    characters = chapterCharCount,
                    parentChapter = null
                )
            )
            return sections.size - 1
        }

        if (currentMainChapterIndex == null) {
            sections.add(
                TtuSection(
                    reference = chapter.href,
                    charactersWeight = chapterCharCount,
                    startCharacter = currentCharCount,
                    characters = chapterCharCount,
                    parentChapter = null,
                    label = preface,
                )
            )
            return sections.size - 1
        }

        val mainChapter = sections[currentMainChapterIndex]
        sections[currentMainChapterIndex] = mainChapter.copy(characters = mainChapter.characters + chapterCharCount)
        sections.add(
            TtuSection(
                reference = chapter.href,
                charactersWeight = chapterCharCount,
                startCharacter = currentCharCount,
                characters = currentCharCount + chapterCharCount,
                parentChapter = mainChapter.reference,
                label = null,
            )
        )
        return currentMainChapterIndex
    }

    /** Every stylesheet of the book, one after another. */
    private suspend fun combinedStylesheet(manifest: WPPublication, serverUrl: Flow<String>): String =
        manifest.resources
            .filter { it.type == "text/css" }
            .mapNotNull { res ->
                res.href?.let { proxyResourceRequest(bookApi, it, serverUrl).data.decodeToString() }
            }
            .fold("") { acc, css -> acc + css }

    private fun addCrossOriginToElements(body: Element) {
        buildList {
            addAll(body.getElementsByTag("link"))
            addAll(body.getElementsByTag("img"))
            addAll(body.getElementsByTag("image"))
        }.forEach { it.attr("crossorigin", "use-credentials") }
    }

    /**
     * Points each picture in [body] at its file in [manifest] (as an absolute address); returns those addresses,
     * gaiji (pictures used as characters) left out.
     */
    private fun scanAndReplaceImagePaths(
        manifest: WPPublication,
        baseUrl: Url,
        body: Element,
    ): List<Url> {
        val images = body.getElementsByTag("img") + body.getElementsByTag("image")
        val imageResources = manifest.resources
            .filter { it.type?.startsWith("image") == true }
            .mapNotNull { resource -> resource.href?.let { Url(it) } }

        val processedImageUrls = mutableListOf<Url>()
        for (resourceUrl in imageResources) {
            for (image in images) {
                val srcAttr = imageSourceAttribute(image)
                val imageUri = image.attr(srcAttr).ifBlank { null } ?: continue
                if (baseUrl.resolve(imageUri) != resourceUrl) continue

                image.attr(srcAttr, resourceUrl.toString())
                if (!image.classNames().contains("gaiji")) processedImageUrls.add(resourceUrl)
            }
        }
        return processedImageUrls
    }

    /** Where an <img> or SVG <image> keeps its picture's address. */
    private fun imageSourceAttribute(image: Element): String = when (image.tag().normalName()) {
        "img" -> "src"
        "image" -> if (image.hasAttr("xlink:href")) "xlink:href" else "href"
        else -> error("unexpected image tag ${image.tag().name()}")
    }

    private fun flattenToc(entries: List<WPLink>): Map<String, String> {
        val flattened = mutableMapOf<String, String>()

        for (entry in entries) {
            if (entry.children.isNotEmpty()) {
                flattened.putAll(flattenToc(entry.children))
            }
            entry.href?.let {
                val urlString = URLBuilder(it).apply { fragment = "" }.buildString()
                flattened[urlString] = requireNotNull(entry.title)
            }
        }
        return flattened
    }

    data class TtuEpubData(
        val element: Element,
        val stylesheet: String,
        val characterCount: Long,
        val sections: List<TtuSection>,
        val images: List<Url>,
        val manifest: WPPublication,
        val positions: R2Positions,
    )

    @Serializable
    data class TtuSection(
        val reference: String,
        val charactersWeight: Long,
        val startCharacter: Long,
        val characters: Long,
        val label: String?,
        val parentChapter: String? = null
    )

    @Serializable
    data class TtuBookData(
        val id: String,
        val title: String,
        val styleSheet: String,
        val elementHtml: String,
        val imageUrls: List<String>,
        val coverImage: String?,
        val hasThumb: Boolean,
        val characters: Long,
        val sections: List<TtuSection>?,
        val lastBookModified: Long,
        val lastBookOpen: Long
    )

    @Serializable
    data class TtuBookmarkData(
        val bookId: String,
        val progress: Double?,
        val exploredCharCount: Long? = null,
        val scrollX: Float? = null,
        val scrollY: Float? = null,
        val lastBookmarkModified: Long,
        val chapterIndex: Int,
        val chapterReference: String,
    )
}

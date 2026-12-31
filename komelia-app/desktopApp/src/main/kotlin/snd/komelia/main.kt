// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import kotlinx.coroutines.runBlocking
import snd.komelia.ui.error.runningButSilentText
import snd.komelia.ui.error.logsWindowTitle
import snd.komelia.ui.error.errorWindowTitle
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyUp
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.res.useResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowDecoration.Companion.Undecorated
import androidx.compose.ui.window.WindowDecoration.SystemDefault
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowExceptionHandlerFactory
import androidx.compose.ui.window.WindowPlacement.Floating
import androidx.compose.ui.window.WindowPlacement.Maximized
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import ch.qos.logback.classic.Level
import ch.qos.logback.classic.LoggerContext
import ch.qos.logback.classic.encoder.PatternLayoutEncoder
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.FileAppender
import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.vinceglb.filekit.FileKit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import org.slf4j.Logger.ROOT_LOGGER_NAME
import org.slf4j.LoggerFactory
import snd.jni.DesktopFolders
import kotlinx.io.files.Path
import snd.komelia.DesktopPlatform.Linux
import snd.komelia.db.DataCopyException
import snd.komelia.db.damagedDatabaseIn
import snd.komelia.faults.Fault
import snd.komelia.faults.FaultLog
import snd.komelia.image.VipsSharedLibraries
import snd.komelia.db.KomeliaDataCopy
import snd.komelia.secrets.AppKeyring
import snd.komelia.settings.copyKomeliaSignIns
import snd.komelia.ui.error.DataCopyProblem
import snd.komelia.ui.error.DataCopyProblemView
import snd.komelia.ui.DependencyContainer
import snd.komelia.ui.LocalAwtWindowState
import snd.komelia.ui.LocalWindow
import snd.komelia.ui.MainView
import snd.komelia.ui.error.ErrorView
import snd.komelia.ui.log.LogView
import snd.komelia.ui.log.LogbackFlowAppender
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.WindowSizeClass
import snd.komelia.ui.platform.canIntegrateWithSystemBar
import snd.komelia.ui.windowBorder
import java.awt.Dimension
import java.awt.EventQueue
import java.nio.file.InvalidPathException
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.JOptionPane
import kotlin.system.exitProcess
import kotlinx.coroutines.flow.update


private val logger = KotlinLogging.logger("snd.komelia.main")
private var shouldRestart = true

/** Chosen when the old data can't be copied; from then on there is new data, and nothing is copied over it. */
@Volatile
private var startWithoutOldData = false
private val appWindow = MutableStateFlow<ComposeWindow?>(null)
private val windowState = AwtWindowState(appWindow.filterNotNull())

private val initScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
private val keyEvents = MutableSharedFlow<KeyEvent>(extraBufferCapacity = Int.MAX_VALUE)

/** fork (20 Dec): a book opened from the file manager, shown in a window of its own. */
private class BookWindow(val path: String) {
    val id = nextBookWindow.incrementAndGet()
    val toFront = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
}

private val nextBookWindow = AtomicInteger()
private val bookWindows = MutableStateFlow<List<BookWindow>>(emptyList())
private val mainWindowShown = MutableStateFlow(true)
private val mainWindowToFront = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

/** fork: this copy among the ones started; told when the app ends. */
private val singleCopy = SingleCopy(AppDirectories.databaseDirectory)


/** fork (25 Dec): the language chosen in the app, in a file next to its data; in use before main() begins. */
private val languageChoice = DesktopLanguageChoice(AppDirectories.databaseDirectory.resolve("language.txt"))
    .apply { useTheOneKept() }

/** fork: the faults no code caught, for Settings > Advanced > Problems. */
internal val faults = FaultLog(
    file = Path(AppDirectories.databaseDirectory.resolve("faults.json").toString()),
    system = System.getProperty("os.name") + " " + System.getProperty("os.version"),
)

private val vanishedPopups = VanishedPopups()

@OptIn(ExperimentalComposeUiApi::class)
fun main(args: Array<String>) {
    // fork (19 Dec): with a language setting that isn't UTF-8, names like "Café" can't be read: started again
    // with one that is, or said in the Problems list
    val notUtf8 = if (DesktopPlatform.Current == Linux) FileNameEncoding.startAgainIfNeeded() else null

    // fork (20 Dec): books the file manager asked to have opened ("Open with", a double click), each in its own
    // window; a copy already running takes them, and a start without any brings its main window forward. Before
    // the log is set up, which starts its file afresh: a later start leaves the running copy's log alone
    openBooksOrHandOver(args)

    configureLogging()
    FileKit.init(appId = "komalilly")
    notUtf8?.let { faults.add(it, Fault.Outcome.WENT_ON) }

    if (DesktopPlatform.Current == Linux) {
        // fork: the bundled glib2 and libstdc++ go first when they are newer than the system's
        VipsSharedLibraries.loadNewerThanTheSystems()
        // try to load system glib2 and gtk libraries by loading webkit2gtk first
        // loading in this order should prevent conflict between system gtk and bundled glib2 version
        loadWebviewLibraries()
        loadVipsLibraries()

        // use xembed enabled canvas for webview embedding
        System.setProperty("sun.awt.xembedserver", "true")
    }

    // fork: without its drawing library (libGL on Linux) the app ended saying nothing; now it says what is missing
    DrawingLibraryCheck.loadOrExplain()?.let {
        faults.add(it, Fault.Outcome.CLOSED)
        exitProcess(1)
    }
    // only now: it starts Java's window system, which the libraries above must come before
    LinuxSideButtons.installOnLinux { faults.add(it, Fault.Outcome.WENT_ON) }

    val lastError = MutableStateFlow<Throwable?>(null)
    val dependencies = MutableStateFlow<DependencyContainer?>(null)
    val initError = MutableStateFlow<Throwable?>(null)

    fun start() = initScope.launch {
        try {
            if (!startWithoutOldData) komeliaDataCopy().run()
            val module = DesktopAppModule(windowState)
            dependencies.value = module.initDependencies().copy(languageChoice = languageChoice)
        } catch (e: Throwable) {
            ensureActive()
            // the data folder isn't touched while the old one's data isn't in it yet
            // fork (19 Dec): a damaged database is shown with its repair, not as a fault
            if (e !is DataCopyException && damagedDatabaseIn(e) == null) faults.add(e, Fault.Outcome.CLOSED)
            initError.value = e
        }
    }
    start()

    while (shouldRestart) {
        application(exitProcessOnExit = false) {
            LaunchedEffect(Unit) {
                initError.filterNotNull().collect {
                    lastError.value = it
                    initError.value = null
                    exitApplication()
                }
            }


            CompositionLocalProvider(
                LocalWindowExceptionHandlerFactory provides WindowExceptionHandlerFactory { window ->
                    WindowExceptionHandler { onWindowFault(window, it, lastError, ::exitApplication) }
                },
            ) {

                AppWindows(dependencies.collectAsState().value)
            }
        }

        val error = lastError.value
        if (error != null) {
            errorApp(
                initialWindowState = windowState,
                error = error,
                onRestart = {
                    shouldRestart = true
                    lastError.value = null
                    // fork (20 Dec, review): with no window to come back to, the app ended at once instead of
                    // restarting
                    if (bookWindows.value.isEmpty()) mainWindowShown.value = true
                    // fork: the start itself failed: it is done again (the window waited for it forever)
                    if (dependencies.value == null) start()
                },
                onExit = ::noRestart
            )
        }
    }

    exitProcess(0)
}

@OptIn(ExperimentalComposeUiApi::class)
private fun onWindowFault(
    window: java.awt.Window,
    fault: Throwable,
    lastError: MutableStateFlow<Throwable?>,
    exitApplication: () -> Unit,
) {
    // fork (29 Dec): a menu or tooltip gone in the middle of a frame: the window is drawn again, and the app goes on
    if (vanishedPopups.isOnlyALostFrame(fault)) {
        logger.warn(fault) { "a popup went away while its window was laid out: one frame is lost" }
        faults.add(fault, Fault.Outcome.WENT_ON)
        EventQueue.invokeLater { if (window.isDisplayable) (window as? ComposeWindow)?.renderImmediately() }
        return
    }
    logger.error(fault) { fault.message }
    faults.add(fault, Fault.Outcome.CLOSED)
    lastError.value = fault
    // fork (20 Dec, review): the error is shown now, not when the last other window is closed one
    // day: the whole app ends, as with one window before. The books' windows aren't opened again
    // by Restart (the one that failed would fail again); the main window is
    bookWindows.value = emptyList()
    exitApplication()
}

/** fork (24 Dec): the app ends: a book asked for from now on is for the next start. */
private fun noRestart() {
    shouldRestart = false
    singleCopy.end()
}

/** fork (20 Dec): the main window and the books' windows; the app ends with the last of them. */
@Composable
private fun ApplicationScope.AppWindows(loaded: DependencyContainer?) {
    val shown by mainWindowShown.collectAsState()
    val openBooks by bookWindows.collectAsState()
    val end = {
        noRestart()
        exitApplication()
    }
    // fork (24 Dec): as it is by now: a book can have been asked for since the last window closed
    LaunchedEffect(shown, openBooks.isEmpty()) { if (!mainWindowShown.value && bookWindows.value.isEmpty()) end() }
    if (shown) {
        MainAppContent(
            windowState = windowState,
            dependencies = loaded,
            onCloseRequest = { if (bookWindows.value.isEmpty()) end() else mainWindowShown.value = false }
        )
    }
    for (book in openBooks) {
        key(book.id) {
            BookWindowContent(book.path, loaded, book.toFront, onClose = { bookWindows.update { it - book } })
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ApplicationScope.MainAppContent(
    windowState: AwtWindowState,
    dependencies: DependencyContainer?,
    onCloseRequest: () -> Unit,
) {
    var showLogWindow by remember { mutableStateOf(false) }
    val fullScreenKeys = remember {
        FullScreenKeys({ windowState.isFullscreenNow }, windowState::toggleFullscreen, { keyEvents.tryEmit(it) })
    }
    val undecorated = remember { canIntegrateWithSystemBar() && DesktopPlatform.Current == Linux }

    Window(
        title = "Komalilly",
        onCloseRequest = onCloseRequest,
        state = windowState,
        icon = BitmapPainter(useResource("ic_launcher.png", ::loadImageBitmap)),
        decoration = if (undecorated) Undecorated() else SystemDefault,
        //Loses transparency on secondary monitor. See https://bugs.openjdk.org/browse/JDK-8304900
        // fixed in jdk22
//        transparent = undecorated,
        transparent = false,
        onPreviewKeyEvent = fullScreenKeys::before,
        onKeyEvent = fullScreenKeys::after,
    ) {
        // fork (20 Dec): a later start of the app brings this window forward
        LaunchedEffect(Unit) {
            mainWindowToFront.collect {
                windowState.isMinimized = false
                window.bringForward()
            }
        }
        LaunchedEffect(Unit) {
            window.minimumSize = Dimension(800, 540)
            appWindow.value = window
            keyEvents.collect {
                if (it.key == Key.F12 && it.type == KeyUp) {
                    showLogWindow = !showLogWindow
                }
            }
        }

        val verticalInsets = remember { window.insets.left + window.insets.right }
        val horizontalInsets = remember { window.insets.top + window.insets.bottom }
        val widthClass = WindowSizeClass.fromDp(windowState.size.width - verticalInsets.dp)
        val heightClass = WindowSizeClass.fromHeightDp(windowState.size.height - horizontalInsets.dp)

        CompositionLocalProvider(
            LocalWindow provides window,
            LocalAwtWindowState provides windowState
        ) {
            val borderModifier = derivedStateOf {
                if (undecorated && windowState.placement == Floating)
                    Modifier
                        //Loses transparency on secondary monitor. See https://bugs.openjdk.org/browse/JDK-8304900
                        // fixed in jdk22
//                        .clip(RoundedCornerShape(5.dp))
                        .border(1.dp, windowBorder.value)
                else Modifier
            }

            Box(borderModifier.value) {
                MainView(
                    dependencies = dependencies,
                    windowWidth = widthClass,
                    windowHeight = heightClass,
                    platformType = PlatformType.DESKTOP,
                    keyEvents = keyEvents
                )
            }
        }
    }

    if (showLogWindow) {
        val logWindowState = rememberWindowState(placement = Floating, size = DpSize(1280.dp, 720.dp))

        val logFlowAppender = remember { LogbackFlowAppender() }
        DisposableEffect(Unit) {
            val loggerContext = LoggerFactory.getILoggerFactory() as LoggerContext
            logFlowAppender.context = loggerContext
            logFlowAppender.start()
            val logbackLogger = loggerContext.getLogger(ROOT_LOGGER_NAME)
            logbackLogger.addAppender(logFlowAppender)

            onDispose { logbackLogger.detachAppender(logFlowAppender) }
        }

        Window(
            title = logsWindowTitle(),
            onCloseRequest = { showLogWindow = false },
            state = logWindowState,
            icon = BitmapPainter(useResource("ic_launcher.png", ::loadImageBitmap)),
        ) {
            window.minimumSize = Dimension(540, 540)
            LogView(
                logsFlow = logFlowAppender.logEventsFlow
            )
        }
    }
}

private fun errorApp(
    initialWindowState: WindowState?,
    error: Throwable,
    onRestart: () -> Unit,
    onExit: () -> Unit,
) {
    application(exitProcessOnExit = false) {
        val windowState = initialWindowState ?: rememberWindowState(
            placement = Maximized,
            size = DpSize(1280.dp, 720.dp),
        )

        Window(
            title = errorWindowTitle(),
            onCloseRequest = {
                onExit()
                exitApplication()
            },
            state = windowState,
            icon = BitmapPainter(useResource("ic_launcher.png", ::loadImageBitmap)),
        ) {

            val restart = {
                onRestart()
                exitApplication()
            }
            val exit = {
                onExit()
                exitApplication()
            }
            val damaged = damagedDatabaseIn(error)
            if (damaged != null) {
                DamagedDataStart(
                    damaged = damaged,
                    folder = java.io.File(AppDirectories.databaseDirectory.toString()),
                    onStart = restart,
                    onExit = exit,
                )
            } else if (error is DataCopyException) {
                var current by remember { mutableStateOf<DataCopyException>(error) }
                DataCopyProblemView(
                    problem = DataCopyProblem.valueOf(current.reason.name),
                    oldFolder = DesktopFolders.komeliaData.toString(),
                    newFolder = DesktopFolders.data.toString(),
                    technicalDetails = current.stackTraceToString(),
                    onTryAgain = restart,
                    onStartWithout = {
                        try {
                            komeliaDataCopy().giveUp()
                            startWithoutOldData = true
                            restart()
                        } catch (e: DataCopyException) {
                            current = e
                        }
                    },
                    onExit = exit,
                )
            } else {
                ErrorView(exception = error, onRestart = restart, onExit = exit)
            }
        }

    }
}

/** The data of the time the app used the original Komelia's folder. */
private fun komeliaDataCopy() = KomeliaDataCopy(
    old = DesktopFolders.komeliaData,
    new = DesktopFolders.data,
    onServers = { urls ->
        // runCatching: without a working credential service it is an Error, not an Exception
        runCatching {
            val keyring = AppKeyring()
            copyKomeliaSignIns(urls, keyring::getPassword, keyring::setPassword)
            keyring.close()
        }.onFailure { logger.warn(it) { "the sign-ins couldn't be copied" } }
    },
)

private fun configureLogging() {
    val loggerContext = LoggerFactory.getILoggerFactory() as LoggerContext
    val rootLogger = loggerContext.getLogger(ROOT_LOGGER_NAME)
    rootLogger.level = Level.INFO
    // fork: not every request and server event: -Dkomalilly.log.requests=true for those
    if (!System.getProperty("komalilly.log.requests").toBoolean()) {
        loggerContext.getLogger("http.logging").level = Level.WARN
        loggerContext.getLogger("snd.komelia.ManagedKomgaEvents").level = Level.WARN
    }
    // and not to the console as well
    rootLogger.detachAppender("console")
//    loggerContext.getLogger("Exposed").level = Level.DEBUG

    val logEncoder = PatternLayoutEncoder()
    logEncoder.pattern = "%date %level [%thread] %logger{10} [%file:%line] %msg%n"
    logEncoder.context = loggerContext
    logEncoder.start()

    val fileAppender = FileAppender<ILoggingEvent>()
    val logFile = DesktopFolders.data.resolve("komalilly.log").toString()
    fileAppender.file = logFile
    fileAppender.isAppend = false
    fileAppender.encoder = logEncoder
    fileAppender.context = loggerContext
    fileAppender.start()

    rootLogger.addAppender(fileAppender)
}

/** fork (20 Dec): [args] are the books to open; ends here when the app runs already and took them. */
private fun openBooksOrHandOver(args: Array<String>) {
    // fork (20 Dec, review): full paths, made here: the running copy has a folder of its own to read a relative one
    // from
    val books = args.filter { it.isNotBlank() && !it.startsWith("-") }.map { arg ->
        try {
            java.nio.file.Path.of(arg).toAbsolutePath().normalize().toString()
        } catch (_: InvalidPathException) {
            arg    // left as it was: the book's window then says the file can't be found
        }
    }
    if (!leadOrHandOver(books)) exitProcess(0)
    openBooks(books)
    mainWindowShown.value = books.isEmpty()
}

/** fork (24 Dec): a book that is open already comes to the front: two windows of one book turned each other's pages. */
private fun openBooks(paths: List<String>) {
    val open = bookWindows.value.filter { it.path in paths }
    bookWindows.update { shown ->
        shown + paths.distinct().filter { path -> shown.none { it.path == path } }.map(::BookWindow)
    }
    open.forEach { it.toFront.tryEmit(Unit) }
}

/**
 * fork (20 Dec): true when this is the copy of the app that runs; false when one already did and took [books] (or was
 * asked to bring its window forward), so this one ends. A running copy that doesn't answer is said plainly.
 */
private fun leadOrHandOver(books: List<String>): Boolean {
    val ask = if (books.isEmpty()) SingleCopy.Ask.ShowMainWindow else SingleCopy.Ask.OpenBooks(books)
    val start = try {
        singleCopy.leadOrHandOver(ask)
    } catch (e: Exception) {
        // without the lock, this copy runs as it did before there was one
        logger.warn(e) { "Couldn't tell whether the app runs already" }
        return true
    }
    if (start == SingleCopy.Start.HANDED_OVER) return false
    if (start == SingleCopy.Start.LEADS) {
        try {
            singleCopy.listen { asked ->
                when (asked) {
                    SingleCopy.Ask.ShowMainWindow -> {
                        mainWindowShown.value = true
                        mainWindowToFront.tryEmit(Unit)
                    }

                    is SingleCopy.Ask.OpenBooks -> openBooks(asked.paths)
                }
            }
        } catch (e: Exception) {
            // later starts can't hand over then, and say so; this one runs as ever
            logger.warn(e) { "Later starts can't hand their books to this one" }
            faults.add(e, Fault.Outcome.WENT_ON)
        }
        return true
    }
    JOptionPane.showMessageDialog(
        null,
        runBlocking { runningButSilentText() },
        "Komalilly",
        JOptionPane.WARNING_MESSAGE,
    )
    exitProcess(1)
}

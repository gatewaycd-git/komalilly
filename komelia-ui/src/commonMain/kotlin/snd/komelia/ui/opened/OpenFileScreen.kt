// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.opened

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.navigator.CurrentScreen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_page_retry
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.open_file_cant_read
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.open_file_close
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.open_file_getting
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.open_file_gone
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.open_file_no_access
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.open_file_no_space
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.open_file_not_a_book
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.open_file_title
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import snd.komelia.offline.opened.FileToOpen
import snd.komelia.offline.opened.IncomingFileException
import snd.komelia.offline.opened.IncomingTrouble
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.common.components.FilledTonalButton
import snd.komelia.ui.common.components.MessagePage
import snd.komelia.ui.common.components.OutlinedButton
import snd.komelia.ui.common.components.StartupMark
import snd.komelia.ui.platform.BackPressHandler
import snd.komelia.ui.platform.EscapeHandler
import snd.komelia.ui.reader.readerScreen
import kotlin.time.Duration.Companion.milliseconds

private val logger = KotlinLogging.logger { }

private val LocalFileToOpen = staticCompositionLocalOf<FileToOpen> { error("There is no file to open") }

/** In place of the whole app: one file another app asked to have opened. No sign-in or server is needed for it. */
@Composable
fun OpenFileContent(file: FileToOpen) {
    CompositionLocalProvider(LocalFileToOpen provides file) {
        Navigator(screen = OpenFileScreen(), onBackPressed = null) {
            it.clearEvent()
            CurrentScreen()
        }
    }
}

/**
 * Lies under the reader: gets the file and opens the reader on it, and says so when that can't be done. When the reader
 * is left this is on top again, and goes back to the other app.
 */
internal class OpenFileScreen : Screen {
    override val key: ScreenKey = "open-file"

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModelFactory = LocalViewModelFactory.current
        val file = LocalFileToOpen.current
        var wasOpened by rememberSaveable { mutableStateOf(false) }
        var attempt by remember { mutableIntStateOf(0) }
        var trouble by remember { mutableStateOf<Exception?>(null) }

        BackPressHandler { file.close() }
        EscapeHandler { file.close() }
        LaunchedEffect(attempt) {
            if (wasOpened) return@LaunchedEffect file.close()
            trouble = null
            try {
                val book = viewModelFactory.openFile(file.read())
                wasOpened = true
                navigator.push(readerScreen(book, markReadProgress = true))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn(e) { "A file from another app can't be opened" }
                trouble = e
            }
        }
        when (val error = trouble) {
            null -> if (!wasOpened) GettingFile()
            else -> OpenFileTrouble(error, onTryAgain = { attempt++ }, onClose = file::close)
        }
    }
}

@Composable
private fun GettingFile() {
    // most are there at once; one that another app has to fetch first can take long
    var takesLong by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LONG)
        takesLong = true
    }
    val words = stringResource(Res.string.open_file_getting)
    Box(Modifier.fillMaxSize()) {
        StartupMark(contentDescription = words)
        if (takesLong) Text(
            text = words,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(bottom = 48.dp),
        )
    }
}

@Composable
private fun OpenFileTrouble(error: Exception, onTryAgain: () -> Unit, onClose: () -> Unit) {
    val trouble = (error as? IncomingFileException)?.trouble ?: IncomingTrouble.CANT_READ
    val reason = generateSequence<Throwable>(error) { it.cause }.take(MOST_CAUSES).last()
    val isABook = trouble != IncomingTrouble.NOT_A_BOOK
    MessagePage(
        icon = Icons.Default.ErrorOutline,
        title = stringResource(Res.string.open_file_title),
        message = stringResource(wordsFor(trouble)),
        details = if (isABook) "${reason::class.simpleName}: ${reason.message}" else null,
    ) {
        if (isABook) FilledTonalButton(onClick = onTryAgain) { Text(stringResource(Res.string.error_page_retry)) }
        OutlinedButton(onClick = onClose) { Text(stringResource(Res.string.open_file_close)) }
    }
}

private fun wordsFor(trouble: IncomingTrouble) = when (trouble) {
    IncomingTrouble.GONE -> Res.string.open_file_gone
    IncomingTrouble.NO_ACCESS -> Res.string.open_file_no_access
    IncomingTrouble.NO_SPACE -> Res.string.open_file_no_space
    IncomingTrouble.NOT_A_BOOK -> Res.string.open_file_not_a_book
    IncomingTrouble.CANT_READ -> Res.string.open_file_cant_read
}

private val LONG = 1500.milliseconds
private const val MOST_CAUSES = 10

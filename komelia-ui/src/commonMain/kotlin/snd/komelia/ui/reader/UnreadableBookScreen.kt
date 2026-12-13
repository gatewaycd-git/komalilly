// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_page_back
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_page_retry
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_damaged
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_is_a_part
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_komga_no_file
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_komga_not_yet
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_komga_other_kind
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_komga_password
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_komga_solid
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_needs_password
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_no_pages
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_title
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import snd.komelia.komga.api.model.UnreadableReason
import snd.komelia.komga.api.model.canBeRead
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.LoadState
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.MainScreen
import snd.komelia.ui.book.BookScreen
import snd.komelia.ui.common.components.ErrorContent
import snd.komelia.ui.common.components.FilledTonalButton
import snd.komelia.ui.common.components.LoadingMaxSizeIndicator
import snd.komelia.ui.common.components.MessagePage
import snd.komelia.ui.common.components.OutlinedButton
import snd.komelia.ui.platform.BackPressHandler
import snd.komelia.ui.platform.PlatformTitleBar
import snd.komelia.komga.api.model.unreadableDetails
import snd.komelia.komga.api.model.unreadableReason
import snd.komga.client.book.KomgaBookId
import kotlin.jvm.Transient

/** In place of a reader, for a book that can't be read: it says why, and opens the book once it can be. */
class UnreadableBookScreen(
    private val bookId: KomgaBookId,
    private val bookSiblingsContext: BookSiblingsContext,
    private val markReadProgress: Boolean,
    @Transient
    private val book: KomeliaBook? = null,
) : Screen {
    override val key: ScreenKey = "unreadable-${bookId.value}"

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModelFactory = LocalViewModelFactory.current
        val vm = rememberScreenModel(key) { viewModelFactory.getUnreadableBookViewModel(bookId, book) }
        val state = vm.state.collectAsState().value
        val onExit: () -> Unit = {
            if (navigator.canPop) navigator.pop()
            else navigator.replaceAll(MainScreen(BookScreen(bookId, bookSiblingsContext)))
        }
        val shown = (state as? LoadState.Success)?.value
        LaunchedEffect(shown) {
            if (shown?.canBeRead == true) {
                navigator.replace(readerScreen(shown, markReadProgress, bookSiblingsContext))
            }
        }

        BackPressHandler { onExit() }
        Column {
            PlatformTitleBar {}
            when {
                state is LoadState.Error -> ErrorContent(state.exception, onReload = vm::load, onExit = onExit)
                shown == null || shown.canBeRead -> LoadingMaxSizeIndicator()
                else -> UnreadableBookContent(shown, onTryAgain = vm::load, onExit = onExit)
            }
        }
    }
}

@Composable
private fun UnreadableBookContent(book: KomeliaBook, onTryAgain: () -> Unit, onExit: () -> Unit) {
    val reason = book.unreadableReason()
    val isProtected = reason == UnreadableReason.NEEDS_PASSWORD || reason == UnreadableReason.KOMGA_PASSWORD
    MessagePage(
        icon = if (isProtected) Icons.Default.Lock else Icons.Default.ErrorOutline,
        title = stringResource(Res.string.unreadable_book_title, book.metadata.title),
        message = stringResource(wordsFor(reason)),
        details = book.unreadableDetails(),
    ) {
        FilledTonalButton(onClick = onTryAgain) { Text(stringResource(Res.string.error_page_retry)) }
        OutlinedButton(onClick = onExit) { Text(stringResource(Res.string.error_page_back)) }
    }
}

private fun wordsFor(reason: UnreadableReason) = when (reason) {
    UnreadableReason.NEEDS_PASSWORD -> Res.string.unreadable_book_needs_password
    UnreadableReason.IS_A_PART -> Res.string.unreadable_book_is_a_part
    UnreadableReason.NO_PAGES -> Res.string.unreadable_book_no_pages
    UnreadableReason.KOMGA_NO_FILE -> Res.string.unreadable_book_komga_no_file
    UnreadableReason.KOMGA_OTHER_KIND -> Res.string.unreadable_book_komga_other_kind
    UnreadableReason.KOMGA_PASSWORD -> Res.string.unreadable_book_komga_password
    UnreadableReason.KOMGA_SOLID -> Res.string.unreadable_book_komga_solid
    UnreadableReason.KOMGA_NOT_YET -> Res.string.unreadable_book_komga_not_yet
    UnreadableReason.DAMAGED -> Res.string.unreadable_book_damaged
}

/** [known]: the book as the page that opened it had it. It may be old, so it is looked up again. */
class UnreadableBookViewModel(
    private val bookId: KomgaBookId,
    known: KomeliaBook?,
    private val bookApi: KomgaBookApi,
) : StateScreenModel<LoadState<KomeliaBook>>(
    if (known == null) LoadState.Uninitialized else LoadState.Success(known)
) {
    init {
        load()
    }

    fun load() {
        screenModelScope.launch {
            try {
                mutableState.value = LoadState.Success(bookApi.getOne(bookId))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // what is known of it still holds
                if (mutableState.value !is LoadState.Success) mutableState.value = LoadState.Error(e)
            }
        }
    }
}

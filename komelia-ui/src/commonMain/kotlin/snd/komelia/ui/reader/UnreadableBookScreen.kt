// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_copy_protected
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_damaged
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_no_leave
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_is_a_part
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_komga_no_file
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_komga_not_yet
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_komga_other_kind
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_komga_password
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_komga_solid
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_needs_memory
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_needs_password
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_no_pages
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_open
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_other_packing
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_password
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_password_kept
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_password_until_closed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_remember
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_pdf_password
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_wrong_password
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unreadable_book_title
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
import snd.komelia.ui.common.components.AgreeRow
import snd.komelia.ui.common.components.Button
import snd.komelia.ui.common.components.ErrorContent
import snd.komelia.ui.common.components.FilledTonalButton
import snd.komelia.ui.common.components.LoadingMaxSizeIndicator
import snd.komelia.ui.common.components.MessagePage
import snd.komelia.ui.common.components.OutlinedButton
import snd.komelia.ui.common.components.PasswordTextField
import snd.komelia.ui.common.components.readyToType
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
                vm.canUnlock(shown) -> ProtectedBookContent(shown, vm, onExit)
                else -> UnreadableBookContent(shown, onTryAgain = vm::load, onExit = onExit)
            }
        }
    }
}

private val PROTECTED = setOf(
    UnreadableReason.NEEDS_PASSWORD,
    UnreadableReason.PDF_PASSWORD,
    UnreadableReason.COPY_PROTECTED,
    UnreadableReason.KOMGA_PASSWORD,
)

@Composable
private fun UnreadableBookContent(book: KomeliaBook, onTryAgain: () -> Unit, onExit: () -> Unit) {
    val reason = book.unreadableReason()
    val isProtected = reason in PROTECTED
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

@Composable
private fun ProtectedBookContent(book: KomeliaBook, vm: UnreadableBookViewModel, onExit: () -> Unit) {
    var password by rememberSaveable { mutableStateOf("") }
    var keep by rememberSaveable { mutableStateOf(false) }
    val state = vm.unlocking.collectAsState().value
    val isBusy = state == Unlocking.Busy
    val onOpen = { if (password.isNotEmpty() && !isBusy) vm.unlock(password, keep) }
    MessagePage(
        icon = Icons.Default.Lock,
        title = stringResource(Res.string.unreadable_book_title, book.metadata.title),
        message = stringResource(Res.string.unreadable_book_needs_password),
        details = (state as? Unlocking.Failed)?.let { "${it.error::class.simpleName}: ${it.error.message}" },
        content = {
            Spacer(Modifier.height(16.dp))
            PasswordTextField(
                value = password,
                onValueChange = {
                    password = it
                    vm.forgetTrouble()
                },
                label = { Text(stringResource(Res.string.unreadable_book_password)) },
                supportingText = { Text(wordsFor(state, keep)) },
                isError = state == Unlocking.WrongPassword || state is Unlocking.Failed,
                enabled = !isBusy,
                onDone = onOpen,
                modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().readyToType(enabled = !isBusy),
            )
            if (vm.canRemember) AgreeRow(
                text = stringResource(Res.string.unreadable_book_remember),
                checked = keep,
                onCheckedChange = { keep = it },
                modifier = Modifier.widthIn(max = 360.dp),
                enabled = !isBusy,
            )
        },
    ) {
        Button(onClick = onOpen, enabled = password.isNotEmpty() && !isBusy) {
            if (isBusy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Text(stringResource(Res.string.unreadable_book_open))
        }
        OutlinedButton(onClick = onExit) { Text(stringResource(Res.string.error_page_back)) }
    }
}

@Composable
private fun wordsFor(state: Unlocking, keep: Boolean): String = when (state) {
    Unlocking.WrongPassword -> stringResource(Res.string.unreadable_book_wrong_password)
    is Unlocking.Failed -> stringResource(Res.string.unreadable_book_damaged)
    else -> stringResource(
        if (keep) Res.string.unreadable_book_password_kept else Res.string.unreadable_book_password_until_closed
    )
}

private fun wordsFor(reason: UnreadableReason) = when (reason) {
    UnreadableReason.NEEDS_PASSWORD -> Res.string.unreadable_book_needs_password
    UnreadableReason.IS_A_PART -> Res.string.unreadable_book_is_a_part
    UnreadableReason.NO_PAGES -> Res.string.unreadable_book_no_pages
    UnreadableReason.OTHER_PACKING -> Res.string.unreadable_book_other_packing
    UnreadableReason.NEEDS_MEMORY -> Res.string.unreadable_book_needs_memory
    UnreadableReason.PDF_PASSWORD -> Res.string.unreadable_book_pdf_password
    UnreadableReason.COPY_PROTECTED -> Res.string.unreadable_book_copy_protected
    UnreadableReason.KOMGA_NO_FILE -> Res.string.unreadable_book_komga_no_file
    UnreadableReason.KOMGA_OTHER_KIND -> Res.string.unreadable_book_komga_other_kind
    UnreadableReason.KOMGA_PASSWORD -> Res.string.unreadable_book_komga_password
    UnreadableReason.KOMGA_SOLID -> Res.string.unreadable_book_komga_solid
    UnreadableReason.KOMGA_NOT_YET -> Res.string.unreadable_book_komga_not_yet
    UnreadableReason.NO_LEAVE -> Res.string.unreadable_book_no_leave
    UnreadableReason.DAMAGED -> Res.string.unreadable_book_damaged
}

/** What came of the password that was typed in. */
sealed interface Unlocking {
    data object None : Unlocking
    data object Busy : Unlocking
    data object WrongPassword : Unlocking

    /** The file couldn't be read: that says nothing of the password. */
    data class Failed(val error: Exception) : Unlocking
}

/** [known]: the book as the page that opened it had it. It may be old, so it is looked up again. */
class UnreadableBookViewModel(
    private val bookId: KomgaBookId,
    known: KomeliaBook?,
    private val bookApi: KomgaBookApi,
    /** Whether the password opens it; null when the app has no way to try one. */
    private val unlock: (suspend (password: String, keep: Boolean) -> Boolean)?,
    /** False: there is nowhere to keep a password for the next start. */
    val canRemember: Boolean = true,
) : StateScreenModel<LoadState<KomeliaBook>>(
    if (known == null) LoadState.Uninitialized else LoadState.Success(known)
) {
    private val mutableUnlocking = MutableStateFlow<Unlocking>(Unlocking.None)
    val unlocking: StateFlow<Unlocking> = mutableUnlocking

    init {
        load()
    }

    /** Only the app itself opens protected books, so only those on this device that it found or was given. */
    fun canUnlock(book: KomeliaBook): Boolean =
        unlock != null && book.unreadableReason() == UnreadableReason.NEEDS_PASSWORD

    fun forgetTrouble() {
        if (mutableUnlocking.value != Unlocking.Busy) mutableUnlocking.value = Unlocking.None
    }

    /** [keep]: remembers it for the next start, too. */
    fun unlock(password: String, keep: Boolean) {
        val tryPassword = unlock ?: return
        mutableUnlocking.value = Unlocking.Busy
        screenModelScope.launch {
            try {
                val isOpen = tryPassword(password, keep)
                if (isOpen) mutableState.value = LoadState.Success(bookApi.getOne(bookId))
                mutableUnlocking.value = if (isOpen) Unlocking.None else Unlocking.WrongPassword
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableUnlocking.value = Unlocking.Failed(e)
            }
        }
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

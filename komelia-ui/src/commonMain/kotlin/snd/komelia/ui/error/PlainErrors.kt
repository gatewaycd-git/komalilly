// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.error

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_out_of_memory_on
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_out_of_memory
import androidx.compose.runtime.Composable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_bad_address
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_no_answer
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_not_allowed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_not_found
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_plain_unknown
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_refused
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_server_unreachable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_sign_in_refused
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_too_large
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_too_many_requests
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_unreadable_answer
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ErrorKind
import snd.komelia.errorKind
import snd.komelia.errorKindOfText

/** The words for an error; null: the app's own, its message as it is. */
private fun wordsFor(kind: ErrorKind): StringResource? = when (kind) {
    ErrorKind.NO_ANSWER -> Res.string.error_server_unreachable
    // the server isn't known here: said without its name ([plainError] on pages names it)
    ErrorKind.SERVER_OUT_OF_MEMORY -> Res.string.error_out_of_memory
    ErrorKind.SIGN_IN_REFUSED -> Res.string.error_sign_in_refused
    ErrorKind.NOT_ALLOWED -> Res.string.error_not_allowed
    ErrorKind.NOT_FOUND -> Res.string.error_not_found
    ErrorKind.TOO_LARGE -> Res.string.error_too_large
    ErrorKind.TOO_MANY_REQUESTS -> Res.string.error_too_many_requests
    ErrorKind.REFUSED -> Res.string.error_refused
    ErrorKind.UNREADABLE_ANSWER -> Res.string.error_unreadable_answer
    ErrorKind.BAD_ADDRESS -> Res.string.error_bad_address
    ErrorKind.UNKNOWN -> Res.string.error_plain_unknown
    ErrorKind.OWN_WORDS -> null
}

/** [wordsFor] where no page is meant: a download, a notice, a dialog. */
private fun wordsOffPage(kind: ErrorKind): StringResource? =
    if (kind == ErrorKind.NO_ANSWER) Res.string.error_no_answer else wordsFor(kind)

@Composable
fun plainError(e: Throwable): String {
    val kind = errorKind(e)
    if (kind == ErrorKind.SERVER_OUT_OF_MEMORY) {
        val address = serverAddressOf(e).orEmpty()
        return stringResource(Res.string.error_out_of_memory_on, rememberServerOf(e)?.name ?: address, address)
    }
    return wordsFor(kind)?.let { stringResource(it) } ?: e.message.orEmpty()
}

/**
 * fork: [plainError] for an error kept only as its text, "Class: message" (the download and sync log): the words for
 * its kind, or its message when it's the app's own.
 */
@Composable
fun plainErrorOfText(text: String): String =
    wordsOffPage(errorKindOfText(text))?.let { stringResource(it) } ?: text.substringAfter(':', text).trim()

suspend fun plainErrorText(e: Throwable): String =
    wordsOffPage(errorKind(e))?.let { getString(it) } ?: e.message.orEmpty()

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.error

import snd.komelia.offline.sync.model.LoggedEvent
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.download_notification_running
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.download_notification_cancelled
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.download_notification_retrying
import snd.komelia.offline.sync.DownloadTexts
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_download_not_saved
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_download_folder
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_download_not_deleted
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_download_not_deleted_away
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_keep_not_in_one_folder
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_keep_cant_rename
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_keep_not_added
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_collection_one_server
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_readlist_one_server
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_password_not_deleted
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.notice_devices_place
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.notice_old_server
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.pluralStringResource
import snd.komelia.AppNotifications
import snd.komelia.api.SeveralServersInOneListException
import snd.komelia.offline.server.KeepingDownloadsException
import snd.komelia.offline.server.KeepingProblem
import snd.komelia.offline.sync.DownloadFolderException
import snd.komelia.offline.sync.DownloadNotDeletedException
import snd.komelia.offline.sync.DownloadNotSavedException
import snd.komelia.secrets.PasswordNotDeletedException
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_out_of_memory_on
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_out_of_memory
import androidx.compose.runtime.Composable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.certificate_refused
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.certificate_untrusted_unnamed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.certificate_untrusted
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.certificate_self_signed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.certificate_wrong_name
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.certificate_not_yet_valid
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.certificate_expired
import snd.komelia.http.CertificateProblem
import snd.komelia.http.CertificateChecks
import androidx.compose.runtime.collectAsState
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_bad_address
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_damaged_data
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_device_full
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_no_answer
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_not_allowed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_not_found
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_plain_unknown
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_refused
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_server_unreachable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_sign_in_page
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
    ErrorKind.CERTIFICATE -> Res.string.certificate_refused
    // the server isn't known here: said without its name ([plainError] on pages names it)
    ErrorKind.SERVER_OUT_OF_MEMORY -> Res.string.error_out_of_memory
    ErrorKind.SIGN_IN_REFUSED -> Res.string.error_sign_in_refused
    ErrorKind.SIGN_IN_PAGE -> Res.string.error_sign_in_page
    ErrorKind.NOT_ALLOWED -> Res.string.error_not_allowed
    ErrorKind.NOT_FOUND -> Res.string.error_not_found
    ErrorKind.TOO_LARGE -> Res.string.error_too_large
    ErrorKind.TOO_MANY_REQUESTS -> Res.string.error_too_many_requests
    ErrorKind.REFUSED -> Res.string.error_refused
    ErrorKind.UNREADABLE_ANSWER -> Res.string.error_unreadable_answer
    ErrorKind.BAD_ADDRESS -> Res.string.error_bad_address
    ErrorKind.DEVICE_FULL -> Res.string.error_device_full
    ErrorKind.DAMAGED_DATA -> Res.string.error_damaged_data
    ErrorKind.UNKNOWN -> Res.string.error_plain_unknown
    ErrorKind.OWN_WORDS -> null
}

/** [wordsFor] where no page is meant: a download, a notice, a dialog. */
private fun wordsOffPage(kind: ErrorKind): StringResource? =
    if (kind == ErrorKind.NO_ANSWER) Res.string.error_no_answer else wordsFor(kind)

@Composable
fun plainError(e: Throwable): String {
    val kind = errorKind(e)
    // fork (19 Dec): the certificate's own problem, when one server's was read (the error doesn't say which server)
    if (kind == ErrorKind.CERTIFICATE) {
        val found = CertificateChecks.problems.collectAsState().value.values.distinct()
        return certificateWords(found.singleOrNull() ?: CertificateProblem.Unknown)
    }
    if (kind == ErrorKind.SERVER_OUT_OF_MEMORY) {
        val address = serverAddressOf(e).orEmpty()
        return stringResource(Res.string.error_out_of_memory_on, rememberServerOf(e)?.name ?: address, address)
    }
    return wordsFor(kind)?.let { stringResource(it) } ?: ownWords(e)?.text() ?: e.message.orEmpty()
}

/**
 * fork: [plainError] for an error kept only as its text, "Class: message" (the download and sync log): the words for
 * its kind, or its message when it's the app's own.
 */
@Composable
fun plainErrorOfText(text: String): String =
    wordsOffPage(errorKindOfText(text))?.let { stringResource(it) } ?: text.substringAfter(':', text).trim()

suspend fun plainErrorText(e: Throwable): String =
    wordsOffPage(errorKind(e))?.let { getString(it) } ?: ownWords(e)?.textNow() ?: e.message.orEmpty()

/** Texts of the strings file with what goes into them; [Counted]: which one depends on a number. */
private sealed interface OwnWords {
    class Plain(val text: StringResource, vararg val args: Any) : OwnWords
    class Counted(val text: PluralStringResource, val count: Int, vararg val args: Any) : OwnWords
}

@Composable
private fun OwnWords.text(): String = when (this) {
    is OwnWords.Plain -> stringResource(text, *args)
    is OwnWords.Counted -> pluralStringResource(text, count, *args)
}

private suspend fun OwnWords.textNow(): String = when (this) {
    is OwnWords.Plain -> getString(text, *args)
    is OwnWords.Counted -> getPluralString(text, count, *args)
}

/** fork (1.1): the words for the app's own errors ([ErrorKind.OWN_WORDS]); their messages are for the log. */
private fun ownWords(e: Throwable): OwnWords? = when (e) {
    is DownloadNotSavedException -> OwnWords.Plain(Res.string.error_download_not_saved)
    is DownloadFolderException -> OwnWords.Plain(Res.string.error_download_folder)
    is DownloadNotDeletedException -> notDeleted(e)
    is KeepingDownloadsException -> notKept(e.problem)
    is PasswordNotDeletedException -> OwnWords.Plain(Res.string.error_password_not_deleted)
    is SeveralServersInOneListException -> OwnWords.Plain(
        if (e.isCollection) Res.string.error_collection_one_server else Res.string.error_readlist_one_server
    )
    else -> null
}

private fun notKept(problem: KeepingProblem) = when (problem) {
    KeepingProblem.NotInOneFolder -> OwnWords.Plain(Res.string.error_keep_not_in_one_folder)
    KeepingProblem.CantRename -> OwnWords.Plain(Res.string.error_keep_cant_rename)
    is KeepingProblem.NotAdded ->
        OwnWords.Plain(Res.string.error_keep_not_added, problem.libraries.joinToString(), problem.where)
}

private const val NAMES_LISTED = 3

private fun notDeleted(e: DownloadNotDeletedException): OwnWords {
    val more = if (e.names.size > NAMES_LISTED) ", …" else ""
    val listed = e.names.take(NAMES_LISTED).joinToString(", ") { "“$it”" } + more
    val text =
        if (e.isOutOfReach) Res.plurals.error_download_not_deleted_away else Res.plurals.error_download_not_deleted
    return OwnWords.Counted(text, e.names.size, e.names.size, listed)
}

/**
 * The app's notices, with their words from the start: a server may answer, or not, before the first page is shown.
 */
fun notificationsWithWords() = AppNotifications().also {
    LoggedEvent.words = ::loggedText
    it.plainText = ::plainErrorText
    it.noticeText = ::noticeText
}

/** The words of a download's notification (Android). */
suspend fun downloadTexts() = DownloadTexts(
    downloading = getString(Res.string.download_notification_running),
    cancelled = getString(Res.string.download_notification_cancelled),
    retrying = { why -> getString(Res.string.download_notification_retrying, why) },
)

/** The words for what the parts of the app without texts have to say. */
suspend fun noticeText(notice: AppNotifications.Notice): String = when (notice) {
    AppNotifications.Notice.DevicesPlace -> getString(Res.string.notice_devices_place)
    is AppNotifications.Notice.OldServer -> getString(Res.string.notice_old_server, notice.name)
}

/** fork (19 Dec, the user): why a secure connection failed, in as few words as will do. */
@Composable
fun certificateWords(problem: CertificateProblem): String {
    val (words, args) = certificateText(problem)
    return stringResource(words, *args)
}

/** [certificateWords] outside of the screen's drawing (a view model's message). */
suspend fun certificateWordsText(problem: CertificateProblem): String {
    val (words, args) = certificateText(problem)
    return getString(words, *args)
}

private fun certificateText(problem: CertificateProblem): Pair<StringResource, Array<Any>> = when (problem) {
    is CertificateProblem.Expired -> Res.string.certificate_expired to arrayOf(problem.on.toString())
    is CertificateProblem.NotYetValid -> Res.string.certificate_not_yet_valid to arrayOf(problem.from.toString())
    is CertificateProblem.WrongName ->
        Res.string.certificate_wrong_name to arrayOf(namesShort(problem.names), problem.host)
    CertificateProblem.SelfSigned -> Res.string.certificate_self_signed to emptyArray()
    is CertificateProblem.Untrusted -> problem.issuer
        ?.let { Res.string.certificate_untrusted to arrayOf<Any>(it) }
        ?: (Res.string.certificate_untrusted_unnamed to emptyArray())
    CertificateProblem.Unknown -> Res.string.certificate_refused to emptyArray()
}

/** The first two names, and "…" for more: a certificate can list dozens. */
private fun namesShort(names: List<String>): String =
    names.take(2).joinToString(", ") + if (names.size > 2) ", …" else ""

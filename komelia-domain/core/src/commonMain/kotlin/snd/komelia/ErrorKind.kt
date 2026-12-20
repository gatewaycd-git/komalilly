// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import io.ktor.client.plugins.ServerResponseException
import io.ktor.client.plugins.ResponseException
import io.ktor.http.URLParserException
import snd.komelia.heartbeat.isServerUnreachable
import snd.komelia.http.isCertificateFailure
import snd.komelia.http.isCertificateFailureText
import snd.komelia.heartbeat.isSignInRefused
import snd.komelia.offline.isSignInPageInFront
import snd.komelia.offline.isSignInPageInFrontText
import snd.komelia.offline.isUnreadableAnswer

/**
 * What an error means for whoever is reading, so it can be said in plain words: the error's own text (a request, a
 * server's raw reply, a class name) is for "Details" only.
 */
enum class ErrorKind {
    NO_ANSWER,

    /** fork (19 Dec): the server's certificate was refused: expired, for another name, or not trusted here. */
    CERTIFICATE,

    /** Komga answers, but its Java ran out of memory doing what was asked (a page of a big PDF, say). */
    SERVER_OUT_OF_MEMORY,
    SIGN_IN_REFUSED,

    /** fork (19 Dec): a sign-in page in front of the server (Authelia, Authentik, a Wi-Fi's): the app can't pass it. */
    SIGN_IN_PAGE,
    NOT_ALLOWED,
    NOT_FOUND,
    TOO_LARGE,
    TOO_MANY_REQUESTS,

    /** The server refused it for some other reason. */
    REFUSED,

    /** Not what a Komga server answers: another program, or a Wi-Fi's sign-in page. */
    UNREADABLE_ANSWER,
    BAD_ADDRESS,

    /** fork (19 Dec): this device's storage is full (a download, the app's database, a file beside the books). */
    DEVICE_FULL,

    /** fork (19 Dec): the app's own saved data (a database) is damaged; the next start offers to repair it. */
    DAMAGED_DATA,

    /** One of the app's own errors, whose message is written to be read. */
    OWN_WORDS,
    UNKNOWN,
}

fun errorKind(e: Throwable): ErrorKind = when {
    // fork (19 Dec): before "no answer", which took a download's full disk (an IOException) for the network
    isDeviceFull(e) -> ErrorKind.DEVICE_FULL
    isDamagedData(e) -> ErrorKind.DAMAGED_DATA
    isOutOfMemory(e) -> ErrorKind.SERVER_OUT_OF_MEMORY
    // before "no answer": the platforms' certificate errors are network errors too
    isCertificateFailure(e) -> ErrorKind.CERTIFICATE
    isServerUnreachable(e) -> ErrorKind.NO_ANSWER
    isSignInPageInFront(e) -> ErrorKind.SIGN_IN_PAGE
    isSignInRefused(e) -> ErrorKind.SIGN_IN_REFUSED
    e is ResponseException -> kindOfStatus(e.response.status.value)
    isUnreadableAnswer(e) -> ErrorKind.UNREADABLE_ANSWER
    e is URLParserException -> ErrorKind.BAD_ADDRESS
    e.message.isNullOrBlank() || e::class.simpleName in TECHNICAL -> ErrorKind.UNKNOWN
    else -> ErrorKind.OWN_WORDS
}

/**
 * fork (19 Dec): this device's storage is full, in the words each system says it with: Linux and Android ("No space
 * left on device", ENOSPC), Windows ("There is not enough space on the disk") and SQLite ("database or disk is full").
 */
fun isDeviceFull(e: Throwable): Boolean =
    generateSequence(e) { it.cause }.take(MAX_CAUSES).any { cause ->
        val words = cause.message ?: return@any false
        DEVICE_FULL.any { it in words }
    }

private val DEVICE_FULL = listOf(
    "No space left on device", "ENOSPC", "not enough space on the disk", "database or disk is full", "SQLITE_FULL",
)
private const val MAX_CAUSES = 10

/**
 * fork (19 Dec): one of the app's databases is damaged, in SQLite's words: "database disk image is malformed"
 * (SQLITE_CORRUPT and its kinds) and "file is not a database" (SQLITE_NOTADB).
 */
fun isDamagedData(e: Throwable): Boolean =
    generateSequence(e) { it.cause }.take(MAX_CAUSES).any { cause ->
        val words = cause.message ?: return@any false
        DAMAGED_DATA.any { it in words }
    }

private val DAMAGED_DATA =
    listOf("SQLITE_CORRUPT", "SQLITE_NOTADB", "disk image is malformed", "file is not a database")

/** Komga passes Java's own words on in its answer. */
private fun isOutOfMemory(e: Throwable): Boolean {
    if (e !is ServerResponseException) return false
    val words = e.message
    return OUT_OF_MEMORY.any { it in words }
}

private val OUT_OF_MEMORY = listOf("Java heap space", "OutOfMemoryError", "GC overhead limit exceeded")

private fun kindOfStatus(status: Int): ErrorKind = when (status) {
    403 -> ErrorKind.NOT_ALLOWED
    404, 410 -> ErrorKind.NOT_FOUND
    413 -> ErrorKind.TOO_LARGE
    429 -> ErrorKind.TOO_MANY_REQUESTS
    else -> ErrorKind.REFUSED
}

/**
 * fork: the kind of an error kept only as its text, "Class: message" (the download and sync log keeps it so). The same
 * rules as [errorKind], read from the text: the class's simple name and an HTTP status in Ktor's message.
 */
fun errorKindOfText(text: String): ErrorKind {
    val className = text.substringBefore(':').trim().substringAfterLast('.')
    val message = text.substringAfter(':', "").trim()
    val status = STATUS_IN_TEXT.find(message)?.groupValues?.get(1)?.toIntOrNull()
    return when {
        className == "ServerResponseException" && OUT_OF_MEMORY.any { it in message } ->
            ErrorKind.SERVER_OUT_OF_MEMORY

        className == "ServerResponseException" -> ErrorKind.NO_ANSWER
        // fork (19 Dec): as in errorKind, before "no answer"
        DEVICE_FULL.any { it in text } -> ErrorKind.DEVICE_FULL
        DAMAGED_DATA.any { it in text } -> ErrorKind.DAMAGED_DATA
        isCertificateFailureText(text) -> ErrorKind.CERTIFICATE
        className in NO_ANSWER_CLASSES -> ErrorKind.NO_ANSWER
        isSignInPageInFrontText(text) -> ErrorKind.SIGN_IN_PAGE
        className == "NoTransformationFoundException" -> ErrorKind.UNREADABLE_ANSWER
        className in RESPONSE_CLASSES && status == 401 -> ErrorKind.SIGN_IN_REFUSED
        className in RESPONSE_CLASSES && status != null -> kindOfStatus(status)
        message.isBlank() || className in TECHNICAL -> ErrorKind.UNKNOWN
        else -> ErrorKind.OWN_WORDS
    }
}

/** Ktor's "Client request(GET …) invalid: 404 Not Found. Text: …"; a space before it, unlike a port. */
private val STATUS_IN_TEXT = Regex(""": ([1-5]\d\d)\b""")
private val RESPONSE_CLASSES = setOf("ClientRequestException", "RedirectResponseException", "ResponseException")

/** What [isServerUnreachable] counts as no answer: timeouts and the network's errors. */
private val NO_ANSWER_CLASSES = setOf(
    "HttpRequestTimeoutException", "ConnectTimeoutException", "SocketTimeoutException", "ConnectException",
    "UnknownHostException", "UnresolvedAddressException", "NoRouteToHostException", "SocketException",
    "EOFException", "IOException", "ClosedReceiveChannelException", "SSLException", "SSLHandshakeException",
)

/** The error as it is, for "Details". */
fun technicalText(e: Throwable): String = listOfNotNull(e::class.simpleName, e.message).joinToString(": ")

/** Errors of the language, the database and libraries: their messages are for whoever fixes them. */
private val TECHNICAL = setOf(
    "NullPointerException", "IllegalStateException", "IllegalArgumentException", "IndexOutOfBoundsException",
    "ArrayIndexOutOfBoundsException", "StringIndexOutOfBoundsException", "NoSuchElementException",
    "ClassCastException", "ConcurrentModificationException", "UninitializedPropertyAccessException",
    "NumberFormatException", "SQLException", "SQLiteException", "ExposedSQLException", "OutOfMemoryError",
    "NoClassDefFoundError", "UnsatisfiedLinkError", "ExceptionInInitializerError",
)

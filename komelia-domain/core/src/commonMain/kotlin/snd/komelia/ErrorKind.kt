// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.plugins.ResponseException
import io.ktor.http.URLParserException
import kotlinx.serialization.SerializationException
import snd.komelia.heartbeat.isServerUnreachable
import snd.komelia.heartbeat.isSignInRefused

/**
 * What an error means for whoever is reading, so it can be said in plain words: the error's own text (a request, a
 * server's raw reply, a class name) is for "Details" only.
 */
enum class ErrorKind {
    NO_ANSWER,
    SIGN_IN_REFUSED,
    NOT_ALLOWED,
    NOT_FOUND,
    TOO_LARGE,
    TOO_MANY_REQUESTS,

    /** The server refused it for some other reason. */
    REFUSED,

    /** Not what a Komga server answers: another program, or a Wi-Fi's sign-in page. */
    UNREADABLE_ANSWER,
    BAD_ADDRESS,

    /** One of the app's own errors, whose message is written to be read. */
    OWN_WORDS,
    UNKNOWN,
}

fun errorKind(e: Throwable): ErrorKind = when {
    isServerUnreachable(e) -> ErrorKind.NO_ANSWER
    isSignInRefused(e) -> ErrorKind.SIGN_IN_REFUSED
    e is ResponseException -> kindOfStatus(e.response.status.value)
    e is NoTransformationFoundException || e is SerializationException -> ErrorKind.UNREADABLE_ANSWER
    e is URLParserException -> ErrorKind.BAD_ADDRESS
    e.message.isNullOrBlank() || e::class.simpleName in TECHNICAL -> ErrorKind.UNKNOWN
    else -> ErrorKind.OWN_WORDS
}

private fun kindOfStatus(status: Int): ErrorKind = when (status) {
    403 -> ErrorKind.NOT_ALLOWED
    404, 410 -> ErrorKind.NOT_FOUND
    413 -> ErrorKind.TOO_LARGE
    429 -> ErrorKind.TOO_MANY_REQUESTS
    else -> ErrorKind.REFUSED
}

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

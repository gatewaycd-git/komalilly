// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline

import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.plugins.ResponseException
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.ContentConvertException
import kotlinx.serialization.SerializationException

/** Whether a server answered with something this app doesn't understand (and not an error, or nothing at all). */
fun isUnreadableAnswer(e: Throwable): Boolean =
    e is NoTransformationFoundException || e is SerializationException || e is ContentConvertException

/**
 * fork (19 Dec, integration-test review): a sign-in page stands in front of the server (Authelia, Authentik and the
 * like, or a Wi-Fi's own page), which the app can't get past. Komga itself answers its API in JSON, a refused sign-in
 * too; these answer a web page instead: a 401 or 403 page of their own, or a redirect away from the API to their page.
 * Not a refused sign-in: signing in again in the app can't help.
 */
fun isSignInPageInFront(e: Throwable): Boolean = when (e) {
    is ResponseException -> e.response.status.value in REFUSALS &&
        e.response.contentType()?.match(ContentType.Text.Html) == true
    is NoTransformationFoundException -> isRedirectedToAPage(e.message.orEmpty())
    else -> false
}

/** [isSignInPageInFront] from an error kept only as its text, "Class: message" (the download and sync log). */
fun isSignInPageInFrontText(text: String): Boolean {
    val className = text.substringBefore(':').trim().substringAfterLast('.')
    return when (className) {
        "NoTransformationFoundException" -> isRedirectedToAPage(text)
        // Ktor's "Client request(GET …) invalid: 401 Unauthorized. Text: "<!DOCTYPE html>…""
        "ClientRequestException" -> REFUSED_WITH_A_PAGE.containsMatchIn(text)
        else -> false
    }
}

/**
 * Ktor's "… In response from `https://host/sso/login?rd=…` Response status `200 OK` Response header `ContentType:
 * text/html…`": a web page, at an address that isn't the API any more (asked for at …/api/…, and sent elsewhere).
 */
internal fun isRedirectedToAPage(message: String): Boolean {
    val answeredFrom = ANSWERED_FROM.find(message)?.groupValues?.get(1) ?: return false
    val path = answeredFrom.substringAfter("://", "").substringAfter('/', "").substringBefore('?')
    return "text/html" in message && !path.contains("api/")
}

private val REFUSALS = setOf(401, 403)
private val ANSWERED_FROM = Regex("In response from `([^`]*)`")
private val REFUSED_WITH_A_PAGE = Regex(""": (401|403)\b[^"]*Text: "\s*<""", RegexOption.IGNORE_CASE)

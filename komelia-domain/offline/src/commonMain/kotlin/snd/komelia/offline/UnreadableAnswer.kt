// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline

import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.plugins.ResponseException
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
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
    // a write (progress, an edit) is never sent on by Ktor: it stops at the redirect itself (Authentik, Cloudflare)
    is ResponseException -> e.response.isSignInPagesAnswer()
    is NoTransformationFoundException -> isRedirectedToAPage(e.message.orEmpty())
    else -> false
}

/** Whether this answer to a request to the API is the page's: a redirect away from the API, or a refusal of its own. */
fun HttpResponse.isSignInPagesAnswer(): Boolean = when (status.value) {
    in REDIRECTS -> headers[HttpHeaders.Location]?.let { !isInApi(it) } ?: false
    // Cloudflare Access refuses a token in JSON, as Komga does, but with a header of its own
    in REFUSALS -> contentType()?.match(ContentType.Text.Html) == true || CLOUDFLARE_ACCESS in headers
    else -> false
}

/** [isSignInPageInFront] from an error kept only as its text, "Class: message" (the download and sync log). */
fun isSignInPageInFrontText(text: String): Boolean {
    val className = text.substringBefore(':').trim().substringAfterLast('.')
    return when (className) {
        "NoTransformationFoundException" -> isRedirectedToAPage(text)
        // Ktor's "Client request(GET …) invalid: 401 Unauthorized. Text: "<!DOCTYPE html>…""
        "ClientRequestException" -> REFUSED_WITH_A_PAGE.containsMatchIn(text) || REFUSED_BY_ACCESS.containsMatchIn(text)
        else -> false
    }
}

/**
 * Ktor's "… In response from `https://host/sso/login?rd=…` Response status `200 OK` Response header `ContentType:
 * text/html…`": a web page, at an address that isn't the API any more (asked for at …/api/…, and sent elsewhere).
 */
internal fun isRedirectedToAPage(message: String): Boolean {
    val answeredFrom = ANSWERED_FROM.find(message)?.groupValues?.get(1) ?: return false
    return "text/html" in message && !isInApi(answeredFrom)
}

/** Whether [address] (its parameters aside: they often name the page asked for) is still the server's API. */
private fun isInApi(address: String): Boolean =
    "api/" in address.substringAfter("://").substringAfter('/', "").substringBefore('?')

private const val CLOUDFLARE_ACCESS = "Cf-Access-Aud"
private val REFUSALS = setOf(401, 403)
private val REDIRECTS = 300..399
private val REFUSED_BY_ACCESS = Regex(""": (401|403)\b.*"aud":.*"ray_id":""")
private val ANSWERED_FROM = Regex("In response from `([^`]*)`")
private val REFUSED_WITH_A_PAGE = Regex(""": (401|403)\b[^"]*Text: "\s*<""", RegexOption.IGNORE_CASE)

// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.ktor.client.plugins.cookies.AcceptAllCookiesStorage
import io.ktor.client.plugins.cookies.CookiesStorage
import io.ktor.client.plugins.cookies.addCookie
import io.ktor.client.plugins.cookies.get
import io.ktor.http.Cookie
import io.ktor.http.Url
import io.ktor.http.encodedPath
import io.ktor.http.parseServerSetCookieHeader
import io.ktor.http.path
import io.ktor.http.renderSetCookieHeader
import io.ktor.http.setCookie
import kotlinx.coroutines.flow.StateFlow
import snd.komelia.settings.SecretsRepository

private const val REMEMBER_ME_COOKIE = "komga-remember-me"
private const val SESSION_COOKIE = "KOMGA-SESSION"

class RememberMePersistingCookieStore(
    private val komgaUrl: StateFlow<Url>,
    private val secretsRepository: SecretsRepository,
) : CookiesStorage {
    private var delegate = AcceptAllCookiesStorage()

    /**
     * fork (several servers): switching to the server at [url], forgets the cookies of the one before and loads the
     * sign-in kept for the new one. (The address is passed, as the saved setting reaches [komgaUrl] a moment later.)
     */
    suspend fun reloadFor(url: String) {
        val old = delegate
        delegate = AcceptAllCookiesStorage()
        old.close()
        val serverUrl = Url(url)
        secretsRepository.getCookie(url)
            ?.let { parseServerSetCookieHeader(it) }
            ?.let { delegate.addCookie(serverUrl, it) }
    }

    suspend fun loadRememberMeCookie() {
        val url = komgaUrl.value
        secretsRepository.getCookie(url.toString())
            ?.let { parseServerSetCookieHeader(it) }
            ?.let { delegate.addCookie(url, it) }
    }

    /**
     *
     * if cookie manually added as part of request then it'll be updated with request's path
     * SSE reconnection will reuse the request with cookie headers
     * which will in turn override cookie with new path, breaking all other requests
     * as a workaround, skip cookie if its path doesn't equal to '/'
     * see [io.ktor.client.plugins.cookies.HttpCookies.captureHeaderCookies]
     */
    override suspend fun addCookie(requestUrl: Url, cookie: Cookie) {
        val isLoginCookie = cookie.name == REMEMBER_ME_COOKIE || cookie.name == SESSION_COOKIE
        val komgaPath = komgaUrl.value.encodedPath.ifBlank { "/" }
        if (isLoginCookie && cookie.path != komgaPath) {
            return
        }

        delegate.addCookie(requestUrl, cookie)
        if (
            (cookie.name == REMEMBER_ME_COOKIE)
            && cookie.value.isNotBlank()
            && komgaUrl.value.host == requestUrl.host
        ) {
            secretsRepository.setCookie(komgaUrl.value.toString(), renderSetCookieHeader(cookie))
        }

    }

    override suspend fun get(requestUrl: Url): List<Cookie> {
        val cookies = delegate.get(requestUrl)
        return cookies
    }

    override fun close() {
        delegate.close()
    }
}

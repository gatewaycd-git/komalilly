// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview.compose

/**
 * Where a sign-in service's page goes, the same for every browser: which addresses it may open, when the server itself
 * has answered, and when to give up. From the browser's own thread only.
 */
internal class SignInPageWatch(
    private val address: String,
    /** Opens an address in the browser. */
    private val load: (String) -> Unit,
    private val onEvent: (SignInPageEvent) -> Unit,
) {
    private val server = originOf(address)
    private val seen = mutableSetOf<String>()
    private var startedOver = false

    /** The service's own addresses so far. */
    val portals: Set<String> get() = seen

    /** The page being opened, also before the browser says that it starts. */
    private var opening = server

    fun knows(portal: String) {
        seen += portal
    }

    /** Whether the page may go to [url]. */
    fun mayOpen(url: String): Boolean {
        // what is typed there would be sent in the clear, though the server itself is reached securely
        if (isHttp(url) && address.startsWith("https://")) {
            onEvent(SignInPageEvent.Failed)
            return false
        }
        // another app's: the sign-in would end up there, not here
        if (!isWeb(url)) return false
        opening = originOf(url)
        return true
    }

    fun opened(url: String) {
        if (isWeb(url)) onEvent(SignInPageEvent.At(url))
    }

    /** The page at [url] is there. True: it is the server's, so its cookies may be what is waited for. */
    fun shown(url: String): Boolean {
        if (!isWeb(url)) return false
        val origin = originOf(url)
        if (origin == server) return true
        seen += origin
        return false
    }

    /** An answer without a page: the browser shows nothing, or a technical page of its own. */
    fun empty() {
        if (startedOver) return onEvent(SignInPageEvent.Failed)
        // the way back to the server is only open for a while: signed in too late, a new start goes through
        startedOver = true
        load(address)
    }

    /** The certificate at [url] isn't trusted. Of a picture or a script it's left out, as in any browser. */
    fun certificateRefused(url: String) {
        if (originOf(url) == opening) onEvent(SignInPageEvent.CertificateRefused)
    }

    private fun isHttp(url: String) = url.startsWith("http://", ignoreCase = true)
    private fun isWeb(url: String) = isHttp(url) || url.startsWith("https://", ignoreCase = true)
}

/** "https://name:port", the port left out where it's the usual one. */
internal fun originOf(url: String): String {
    val scheme = url.substringBefore("://").lowercase()
    val site = url.substringAfter("://").takeWhile { it !in "/?#\\" }.substringAfterLast('@').lowercase()
    return "$scheme://" + site.removeSuffix(if (scheme == "https") ":443" else ":80")
}

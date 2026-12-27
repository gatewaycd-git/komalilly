// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview

/** Told by the native browser about the pages it opens, in the browser's own thread. */
interface PageListener {
    /** One of the numbers below. The answer counts for [MAY_OPEN] only: whether it may go there. */
    fun page(event: Int, address: String): Boolean

    /** The answer to [KomeliaWebview.readCookies]: "a=1; b=2". */
    fun cookies(request: Int, line: String)

    /** The same numbers are in native/src/sign_in_pages.h. */
    companion object {
        const val MAY_OPEN = 0
        const val OPENED = 1
        const val SHOWN = 2
        const val EMPTY = 3
        const val FAILED = 4
        const val CERTIFICATE_REFUSED = 5
    }
}

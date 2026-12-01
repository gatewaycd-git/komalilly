// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.epub

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.parser.Parser.Companion.xmlParser
import io.ktor.http.Url
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/*
 * A book is text and pictures, not a program: nothing in an EPUB may run, and it may load nothing from outside its
 * own server or device. The reader page's policy says so to the browser ([withBookPolicy]); what could run is also
 * taken out of the chapters ([cleanBookHtml], [cleanBookXhtml]); and on Android the browser isn't let out
 * (KomeliaWebview).
 */

private const val READER_SCRIPT = "<script type=\"module\""
private const val PAGE_HEAD = "<head>"

/**
 * The reader's own page with a content security policy: only the page's own script runs (it alone carries the number
 * made up here), and only the reader's internal host and [bookServer] (the address of the book's server) are asked for
 * anything. The frames a book's chapters are shown in inherit it.
 */
@OptIn(ExperimentalUuidApi::class)
internal fun withBookPolicy(page: ByteArray, bookServer: String): ByteArray {
    val html = page.decodeToString()
    val script = html.indexOf(READER_SCRIPT)
    val head = html.indexOf(PAGE_HEAD)
    check(head in 0..<script) { "The reader page isn't as it was expected to be" }

    val number = Uuid.random().toHexString()
    val policy = bookPolicy(number, originOf(bookServer))
    val afterHead = head + PAGE_HEAD.length
    return buildString(html.length + policy.length + 200) {
        append(html, 0, afterHead)
        append("<meta http-equiv=\"Content-Security-Policy\" content=\"").append(policy).append("\">")
        append(html, afterHead, script)
        append("<script nonce=\"").append(number).append("\" type=\"module\"")
        append(html, script + READER_SCRIPT.length, html.length)
    }.encodeToByteArray()
}

internal fun bookPolicy(scriptNumber: String, bookOrigin: String): String {
    val hosts = "'self' $bookOrigin"
    return listOf(
        "default-src 'none'",
        "script-src 'nonce-$scriptNumber'",
        "style-src 'unsafe-inline' data: blob: $hosts",
        "img-src data: blob: $hosts",
        "font-src data: blob: $hosts",
        "media-src data: blob: $hosts",
        "connect-src data: blob: $hosts",
        "frame-src 'none'",
        "object-src 'none'",
        "base-uri $hosts",
        "form-action 'none'",
    ).joinToString("; ")
}

/** `https://komga.example:25600` of an address, without its path. */
internal fun originOf(address: String): String {
    val url = Url(address)
    val port = if (url.port == url.protocol.defaultPort) "" else ":${url.port}"
    return "${url.protocol.name}://${url.host}$port"
}

private const val RUNNING_ELEMENTS = "script, iframe, frame, frameset, embed, applet, portal, base"
private val addressAttributes = setOf("href", "xlink:href", "src", "action", "formaction", "data")
private val runningAddress = "^(javascript|vbscript|data:text/html|data:application/xhtml).*".toRegex()

/** Takes out of [root] what could run or lead the page away: scripts, frames, "on…" handlers, script addresses. */
internal fun cleanBookHtml(root: Element) {
    root.select(RUNNING_ELEMENTS).forEach { it.remove() }
    root.select("meta[http-equiv~=(?i)^\\s*refresh]").forEach { it.remove() }
    root.select("link[rel~=(?i)(prefetch|preconnect|preload|prerender)]").forEach { it.remove() }
    // what an object shows when it can't be loaded is kept
    root.select("object").forEach { it.unwrap() }
    root.getAllElements().forEach { element ->
        element.attributes().toList()
            .filter { attribute ->
                val name = attribute.key.lowercase()
                val address = attribute.value.filterNot { it.isWhitespace() || it.isISOControl() }.lowercase()
                name.startsWith("on") || name == "srcdoc" ||
                    (name in addressAttributes && runningAddress.matches(address))
            }
            .forEach { element.removeAttr(it.key) }
    }
}

private val mayRun = (
    "<\\s*([a-z]+:)?(script|iframe|frame|frameset|embed|applet|portal|base|object)\\b|\\bon[a-z]+\\s*=|" +
        "javascript:|vbscript:|http-equiv|srcdoc|<\\s*link\\b[^>]*(prefetch|preconnect|preload|prerender)"
    ).toRegex(RegexOption.IGNORE_CASE)

/** A chapter as the Komga reader gets it; one with nothing to take out is left as it is, to the letter. */
internal fun cleanBookXhtml(text: String): String {
    if (!mayRun.containsMatchIn(text)) return text
    val document = Ksoup.parse(text, xmlParser())
    document.outputSettings().prettyPrint(false)
    cleanBookHtml(document)
    return document.outerHtml()
}

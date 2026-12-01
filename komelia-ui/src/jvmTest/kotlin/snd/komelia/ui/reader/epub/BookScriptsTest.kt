// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.epub

import com.fleeksoft.ksoup.Ksoup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class BookScriptsTest {

    private fun clean(body: String) = Ksoup.parse(body).body().also { cleanBookHtml(it) }.html()

    @Test
    fun whatCouldRunIsTakenOut() {
        val html = clean(
            """<p onclick="a()">Text</p><script>a()</script>
               <svg><script>b()</script><a xlink:href="javascript:c()">s</a></svg>
               <img src="x" ONERROR="d()"><iframe src="http://evil.example"></iframe>
               <embed src="e"><base href="http://evil.example/">
               <a href=" java${'\n'}script:f()">link</a><a href="data:text/html,x">data</a>
               <meta http-equiv="Refresh" content="0;url=http://evil.example">"""
        )
        listOf("script", "onclick", "onerror", "iframe", "embed", "base", "evil", "text/html").forEach {
            assertFalse(it in html.lowercase(), "$it is still in $html")
        }
        assertTrue("Text" in html && "<img" in html && "link" in html)
    }

    @Test
    fun theBookItselfIsKept() {
        val body = """<p class="one" id="a">Text <a href="chapter2.xhtml#b">on</a> """ +
            """<a href="https://example.com/">site</a></p>"""
        assertEquals(Ksoup.parse(body).body().html(), clean(body))
        val picture = clean("""<object data="a.svg"><img src="a.png"></object><video src="v.mp4"></video>""")
        assertTrue("a.png" in picture && "v.mp4" in picture && "<object" !in picture)
    }

    @Test
    fun aChapterWithNothingToTakeOutIsTheSameToTheLetter() {
        val chapter = "<?xml version=\"1.0\"?>\r\n<html xmlns=\"http://www.w3.org/1999/xhtml\"><body>\r\n" +
            " <p>Once  upon a time, one reason.</p></body></html>"
        assertEquals(chapter, cleanBookXhtml(chapter))
    }

    @Test
    fun aChapterWithAScriptIsCleanedAndStaysXhtml() {
        val cleaned = cleanBookXhtml(
            """<?xml version="1.0"?><html xmlns="http://www.w3.org/1999/xhtml"><head><script src="a.js"/>""" +
                """<link rel="stylesheet" href="s.css"/>""" +
                """<link rel="dns-prefetch preconnect" href="http://evil.example"/></head>""" +
                """<body onload="x()"><p>Text</p><br/></body></html>"""
        )
        assertFalse("script" in cleaned || "onload" in cleaned || "evil" in cleaned)
        assertTrue("xmlns=\"http://www.w3.org/1999/xhtml\"" in cleaned && "s.css" in cleaned && "<br" in cleaned)
    }

    @Test
    fun onlyThePagesOwnScriptHasTheNumberAndTheBooksServerIsTheOnlyOtherHost() {
        val page = "<!doctype html><html><head><meta charset=\"utf-8\"><script type=\"module\" crossorigin>" +
            "let s='<script type=\"module\"'</script></head></html>"
        val server = "http://192.0.2.1:25600/komga"
        val locked = withBookPolicy(page.encodeToByteArray(), server).decodeToString()
        val number = Regex("'nonce-([0-9a-f]{32})'").find(locked)!!.groupValues[1]
        assertEquals(1, Regex("nonce=\"$number\"").findAll(locked).count())
        assertTrue(locked.startsWith("<!doctype html><html><head><meta http-equiv=\"Content-Security-Policy\""))
        assertTrue("connect-src data: blob: 'self' http://192.0.2.1:25600;" in locked)
        assertFalse("unsafe-eval" in locked || "/komga" in locked || "script-src 'unsafe-inline'" in locked)
        assertNotEquals(locked, withBookPolicy(page.encodeToByteArray(), server).decodeToString())
    }

    @Test
    fun anUnexpectedPageIsNotShownWithoutThePolicy() {
        assertFailsWith<IllegalStateException> {
            withBookPolicy("<html><body></body></html>".encodeToByteArray(), "http://a.example")
        }
    }

    @Test
    fun origins() {
        assertEquals("https://komga.example", originOf("https://komga.example/books"))
        assertEquals("http://komga.example:25600", originOf("http://komga.example:25600"))
        assertEquals("http://komelia", originOf("http://komelia"))
    }
}

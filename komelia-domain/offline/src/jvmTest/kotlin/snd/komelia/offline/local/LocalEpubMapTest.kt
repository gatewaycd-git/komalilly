// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import snd.komelia.komga.api.model.LocalBookTrouble
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.WPReadingProgression
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIsNot
import kotlin.test.assertTrue

/** The reading map built from an EPUB's own files, as Komga would serve it. */
class LocalEpubMapTest {
    private val id = KomgaBookId("b1")
    private val base = "http://komelia/api/v1/books/b1/resource/"

    private fun map(files: Map<String, String>) =
        LocalEpubMap.build(id, files.map { (name, text) -> ArchiveEntry(name, text.length.toLong()) }) {
            files[it]?.encodeToByteArray()
        }

    private val container = """<?xml version="1.0"?>
        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
          <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
        </container>"""

    private val epub3 = mapOf(
        "META-INF/container.xml" to container,
        "OEBPS/content.opf" to """<?xml version="1.0"?>
            <package version="3.0" xmlns="http://www.idpf.org/2007/opf">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:title>A Wizard of Earthsea</dc:title><dc:creator>Ursula K. Le Guin</dc:creator>
                <dc:language>en</dc:language><dc:description>An island boy learns magic.</dc:description>
              </metadata>
              <manifest>
                <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                <item id="c1" href="text/chapter%201.xhtml" media-type="application/xhtml+xml"/>
                <item id="c2" href="text/chapter2.xhtml" media-type="application/xhtml+xml"/>
                <item id="css" href="../styles/book.css" media-type="text/css"/>
                <item id="cover" href="images/cover.jpg" media-type="image/jpeg" properties="cover-image"/>
              </manifest>
              <spine page-progression-direction="rtl"><itemref idref="c1"/><itemref idref="c2"/></spine>
            </package>""",
        "OEBPS/nav.xhtml" to """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><body>
              <nav epub:type="toc"><ol>
                <li><a href="text/chapter%201.xhtml">Warriors in the Mist</a>
                  <ol><li><a href="text/chapter%201.xhtml#fog">The fog</a></li></ol></li>
                <li><a href="text/chapter2.xhtml">The Shadow</a></li>
              </ol></nav>
              <nav epub:type="landmarks"><ol><li><a epub:type="bodymatter" href="text/chapter%201.xhtml">Start</a></li></ol></nav>
            </body></html>""",
        "OEBPS/text/chapter 1.xhtml" to "x".repeat(2500),
        "OEBPS/text/chapter2.xhtml" to "y".repeat(10),
        "styles/book.css" to "body{}",
        "OEBPS/images/cover.jpg" to "jpeg",
    )

    @Test
    fun epub3ReadingOrderResourcesAndMetadata() {
        val map = map(epub3)
        val manifest = map.manifest
        assertEquals(
            listOf("${base}OEBPS/text/chapter 1.xhtml", "${base}OEBPS/text/chapter2.xhtml"),
            manifest.readingOrder.map { it.href },
        )
        assertEquals(listOf("application/xhtml+xml", "application/xhtml+xml"), manifest.readingOrder.map { it.type })
        val resources = manifest.resources.associate { it.href to it.rel }
        assertEquals(
            setOf("${base}OEBPS/nav.xhtml", "${base}styles/book.css", "${base}OEBPS/images/cover.jpg"),
            resources.keys,
        )
        assertEquals("cover", resources["${base}OEBPS/images/cover.jpg"])
        assertEquals("A Wizard of Earthsea", manifest.metadata.title)
        assertEquals(listOf("Ursula K. Le Guin"), manifest.metadata.author)
        assertEquals("An island boy learns magic.", manifest.metadata.description)
        assertEquals(WPReadingProgression.RTL, manifest.metadata.readingProgression)
        assertTrue(LocalEpubMap.isLocal(manifest))
    }

    @Test
    fun epub3ContentsAndLandmarksComeFromTheNavDocument() {
        val map = map(epub3)
        val toc = map.manifest.toc
        assertEquals(listOf("Warriors in the Mist", "The Shadow"), toc.map { it.title })
        assertEquals("${base}OEBPS/text/chapter 1.xhtml#fog", toc[0].children.single().href)
        assertEquals(listOf("Warriors in the Mist", "The Shadow"), map.toc.map { it.title })
        assertEquals(listOf("Start"), map.manifest.landmarks.map { it.title })
    }

    @Test
    fun positionsSplitChaptersEvery1024Bytes() {
        val positions = map(epub3).positions
        // 2500 bytes -> 3 positions, 10 bytes -> 1
        assertEquals(listOf(1, 2, 3, 4), positions.map { it.locations?.position })
        val first = "OEBPS/text/chapter 1.xhtml"
        assertEquals(listOf(first, first, first, "OEBPS/text/chapter2.xhtml"), positions.map { it.href })
        assertEquals(listOf(0f, 1f / 3, 2f / 3, 0f), positions.map { it.locations?.progression })
        assertEquals(listOf(0f, 0.25f, 0.5f, 0.75f), positions.map { it.locations?.totalProgression })
    }

    @Test
    fun epub2ContentsComeFromTheNcx() {
        val epub2 = mapOf(
            "META-INF/container.xml" to container,
            "OEBPS/content.opf" to """<package version="2.0" xmlns="http://www.idpf.org/2007/opf">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Old Book</dc:title></metadata>
                  <manifest>
                    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                    <item id="c1" href="c1.html" media-type="application/xhtml+xml"/>
                  </manifest>
                  <spine toc="ncx"><itemref idref="c1"/></spine>
                </package>""",
            "OEBPS/toc.ncx" to """<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/"><navMap>
                  <navPoint id="p1"><navLabel><text>Part One</text></navLabel><content src="c1.html"/>
                    <navPoint id="p2"><navLabel><text>Chapter 1</text></navLabel><content src="c1.html#ch1"/></navPoint>
                  </navPoint></navMap></ncx>""",
            "OEBPS/c1.html" to "<p>hi</p>",
        )
        val toc = map(epub2).manifest.toc
        assertEquals("Part One", toc.single().title)
        assertEquals("${base}OEBPS/c1.html", toc.single().href)
        assertEquals("${base}OEBPS/c1.html#ch1", toc.single().children.single().href)
    }

    @Test
    fun fixedLayoutHasOnePositionPerPage() {
        val opf = epub3.getValue("OEBPS/content.opf")
            .replace("<dc:language>", "<meta property=\"rendition:layout\">pre-paginated</meta><dc:language>")
        val map = map(epub3 + ("OEBPS/content.opf" to opf))
        assertTrue(map.isFixedLayout)
        assertEquals(2, map.positions.size)
    }

    @Test
    fun oneWithCopyProtectionSaysSo() {
        fun encrypted(algorithm: String) = epub3 + (
            "META-INF/encryption.xml" to """<encryption><enc:EncryptedData>
                <enc:EncryptionMethod Algorithm="$algorithm"/></enc:EncryptedData></encryption>"""
            )
        val error = assertFailsWith<UnreadableArchiveException> {
            map(encrypted("http://www.w3.org/2001/04/xmlenc#aes128-cbc"))
        }
        assertEquals(LocalBookTrouble.COPY_PROTECTED, error.trouble)
        // only its fonts are kept from being copied
        assertEquals(2, map(encrypted("http://www.idpf.org/2008/embedding")).manifest.readingOrder.size)
    }

    /** A shop that doesn't say what it encrypted; the longest file, with the contents, is left open. */
    @Test
    fun aChapterThatIsNoiseIsNotShown() {
        val files = epub3.mapValues { it.value.encodeToByteArray() } +
            ("OEBPS/text/chapter 1.xhtml" to Random(1).nextBytes(3000)) +
            ("OEBPS/text/chapter2.xhtml" to "<li>Chapter</li>".repeat(500).encodeToByteArray())
        fun build(files: Map<String, ByteArray>) =
            LocalEpubMap.build(id, files.map { ArchiveEntry(it.key, it.value.size.toLong()) }) { files[it] }

        val error = assertFailsWith<IllegalStateException> { build(files) }
        assertIsNot<UnreadableArchiveException>(error)
        val bought = assertFailsWith<UnreadableArchiveException> { build(files + ("rights.xml" to ByteArray(1))) }
        assertEquals(LocalBookTrouble.COPY_PROTECTED, bought.trouble)
        // text in other encodings isn't noise
        for (charset in listOf(Charsets.UTF_16, Charsets.UTF_8, charset("windows-1251"), charset("Shift_JIS"))) {
            build(files + ("OEBPS/text/chapter 1.xhtml" to "<p>Ветер 風</p>\n".repeat(200).toByteArray(charset)))
        }
    }

    @Test
    fun notAnEpubIsAnError() {
        assertFailsWith<IllegalStateException> { map(mapOf("a.txt" to "x")) }
    }

    @Test
    fun pathsAreResolvedLikeLinks() {
        assertEquals("OEBPS/text/a.xhtml", LocalEpubMap.resolve("OEBPS", "text/a.xhtml"))
        assertEquals("styles/b.css", LocalEpubMap.resolve("OEBPS/text", "../../styles/b.css"))
        assertEquals("OEBPS/a b.xhtml#x", LocalEpubMap.resolve("OEBPS", "a%20b.xhtml#x"))
        assertEquals("c.xhtml", LocalEpubMap.resolve("", "./c.xhtml"))
        assertEquals("OEBPS/é.xhtml", LocalEpubMap.resolve("OEBPS", "%C3%A9.xhtml"))
    }
}

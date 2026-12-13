// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import snd.komelia.komga.api.model.LocalBookTrouble
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.parser.Parser
import snd.komelia.offline.media.model.EpubTocEntry
import snd.komelia.offline.media.model.MediaExtensionEpub
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.R2Location
import snd.komga.client.book.R2Locator
import snd.komga.client.book.WPLink
import snd.komga.client.book.WPMetadata
import snd.komga.client.book.WPPublication
import snd.komga.client.book.WPReadingProgression
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.ceil

/**
 * Builds the reading map an EPUB reader needs (the Readium web publication manifest and its positions) from the
 * EPUB's own files, the way Komga does it on the server for downloaded books.
 *
 * Links point at the app's internal host ([BASE]), the same origin the EPUB reader page is served from, so the
 * readers resolve them without any server: ".../api/v1/books/{id}/resource/{path in the EPUB}".
 */
object LocalEpubMap {
    const val BASE = "http://komelia"

    /** Readium splits reflowable text into positions of this many bytes; fixed layout has one per page. */
    private const val POSITION_BYTES = 1024.0

    fun isLocal(manifest: WPPublication): Boolean =
        manifest.readingOrder.firstOrNull()?.href?.startsWith("$BASE/") == true

    fun resourceUrl(bookId: KomgaBookId, path: String) = "$BASE/api/v1/books/${bookId.value}/resource/$path"

    /** [read] gives an entry's bytes (null when missing); [entries] lists the EPUB's files with their sizes. */
    fun build(bookId: KomgaBookId, entries: List<ArchiveEntry>, read: (String) -> ByteArray?): MediaExtensionEpub {
        if (isCopyProtected(read)) throw copyProtected()
        val pkg = readPackage(read)
        checkReadable(pkg.spineItems, entries, read)
        val readingOrder = pkg.spineItems.map { WPLink(href = resourceUrl(bookId, it.path), type = it.type) }
        val spinePaths = pkg.spineItems.map { it.path }.toSet()
        val resources = pkg.items.values.filter { it.path !in spinePaths }.map { item ->
            WPLink(
                href = resourceUrl(bookId, item.path),
                type = item.type,
                rel = if ("cover-image" in item.properties) "cover" else null,
            )
        }
        val contents = contents(bookId, pkg, read)
        val manifest = WPPublication(
            context = "https://readium.org/webpub-manifest/context.jsonld",
            metadata = metadata(pkg.opf, pkg.fixedLayout, pkg.spine),
            links = emptyList(),
            images = emptyList(),
            readingOrder = readingOrder,
            resources = resources,
            toc = contents.toc,
            landmarks = contents.landmarks,
            pageList = contents.pageList,
        )
        return MediaExtensionEpub(
            toc = contents.toc.map { it.toTocEntry() },
            landmarks = contents.landmarks.map { it.toTocEntry() },
            pageList = contents.pageList.map { it.toTocEntry() },
            isFixedLayout = pkg.fixedLayout,
            positions = positions(pkg.spineItems, entries.associate { it.name to it.size }, pkg.fixedLayout),
            manifest = manifest,
        )
    }

    /**
     * The EPUB says itself which of its files are encrypted, and how. Only the fonts, in one of the two ways that
     * just keep them from being copied out of the book, is no hindrance to reading it.
     */
    fun isCopyProtected(read: (String) -> ByteArray?): Boolean {
        val said = read("META-INF/encryption.xml")?.decodeToString() ?: return false
        return ENCRYPTION_METHOD.findAll(said).any { it.groupValues[1] !in FOR_FONTS }
    }

    private val ENCRYPTION_METHOD = Regex("""EncryptionMethod\b[^>]*\bAlgorithm\s*=\s*["']([^"']*)["']""")
    private val FOR_FONTS = setOf("http://www.idpf.org/2008/embedding", "http://ns.adobe.com/pdf/enc#RC")

    private fun copyProtected() =
        UnreadableArchiveException(LocalBookTrouble.COPY_PROTECTED, IllegalStateException("It has DRM"))

    /**
     * Not every shop says which files are encrypted, so the longest chapters are looked at too: the first ones can be
     * left open, as a sample, and so is the table of contents, which can be the longest of all. Encrypted text is
     * noise, whoever encrypted it.
     */
    private fun checkReadable(chapters: List<Item>, entries: List<ArchiveEntry>, read: (String) -> ByteArray?) {
        val sizes = entries.associate { it.name to it.size }
        val noise = chapters.filter { "html" in it.type && "nav" !in it.properties }
            .sortedByDescending { sizes[it.path] ?: 0 }
            .take(CHAPTERS_LOOKED_AT)
            .firstOrNull { read(it.path)?.let(::isNoise) == true } ?: return
        if (RIGHTS_FILES.any { read(it) != null }) throw copyProtected()
        error("The chapter ${noise.path} is not text")
    }

    /** Text has hardly any control characters; one byte in nine of what is encrypted looks like one. */
    private fun isNoise(bytes: ByteArray): Boolean {
        val start = bytes.take(NOISE_SAMPLE)
        val isUtf16 = start.take(2).toSet() == setOf(0xFE.toByte(), 0xFF.toByte())
        val controls = start.count { it in 0..0x1F && it.toInt().toChar() !in "\t\n\r\u000C" }
        return !isUtf16 && controls > start.size / 50
    }

    private const val NOISE_SAMPLE = 4096
    private const val CHAPTERS_LOOKED_AT = 3

    /** What Adobe, Kobo, Apple and Readium put beside the book: who may read it. */
    private val RIGHTS_FILES =
        listOf("META-INF/rights.xml", "rights.xml", "META-INF/sinf.xml", "META-INF/license.lcpl")

    private class Item(val path: String, val type: String, val properties: Set<String>)

    private class Package(
        val opf: Element,
        val items: Map<String, Item>,
        val spine: Element?,
        val spineItems: List<Item>,
        val fixedLayout: Boolean,
    )

    private class Contents(val toc: List<WPLink>, val landmarks: List<WPLink>, val pageList: List<WPLink>)

    /** container.xml points at the package file (OPF), which lists the files and their reading order. */
    private fun readPackage(read: (String) -> ByteArray?): Package {
        val container = xml(read("META-INF/container.xml") ?: error("Not an EPUB: no META-INF/container.xml"))
        val opfPath = container.getElementsByTag("rootfile").firstOrNull()?.attr("full-path")?.ifBlank { null }
            ?: error("Not an EPUB: no package file")
        val opf = xml(read(opfPath) ?: error("Not an EPUB: package file $opfPath is missing"))
        val opfDir = opfPath.substringBeforeLast('/', "")
        val items = opf.getElementsByTag("item").associate { item ->
            item.attr("id") to Item(
                path = resolve(opfDir, item.attr("href")),
                type = item.attr("media-type"),
                properties = item.attr("properties").split(' ').filter { it.isNotBlank() }.toSet(),
            )
        }
        val spineItems = opf.getElementsByTag("itemref").mapNotNull { items[it.attr("idref")] }
        check(spineItems.isNotEmpty()) { "This EPUB has nothing to read (empty spine)" }
        val fixedLayout = opf.getElementsByTag("meta")
            .any { it.attr("property") == "rendition:layout" && it.text().trim() == "pre-paginated" }
        return Package(opf, items, opf.getElementsByTag("spine").firstOrNull(), spineItems, fixedLayout)
    }

    /** Contents from the EPUB 3 navigation document, or from the EPUB 2 NCX when there is none. */
    private fun contents(bookId: KomgaBookId, pkg: Package, read: (String) -> ByteArray?): Contents {
        val nav = pkg.items.values.firstOrNull { "nav" in it.properties }
            ?.let { navItem -> read(navItem.path)?.let { navItem.path to xml(it) } }
        val ncxItem = pkg.spine?.attr("toc")?.let { pkg.items[it] }
            ?: pkg.items.values.firstOrNull { it.type == NCX_TYPE }
        val ncx = ncxItem?.let { item -> read(item.path)?.let { item.path to xml(it) } }

        val toc = nav?.let { (path, doc) -> navList(bookId, doc, "toc", path) }?.ifEmpty { null }
            ?: ncx?.let { (path, doc) -> ncxToc(bookId, doc, path) }
            ?: emptyList()
        val landmarks = nav?.let { (path, doc) -> navList(bookId, doc, "landmarks", path) }.orEmpty()
        val pageList = nav?.let { (path, doc) -> navList(bookId, doc, "page-list", path) }.orEmpty()
        return Contents(toc, landmarks, pageList)
    }

    private const val NCX_TYPE = "application/x-dtbncx+xml"

    private fun xml(bytes: ByteArray) = Ksoup.parse(bytes.decodeToString(), Parser.xmlParser(), "")

    private fun metadata(opf: Element, fixedLayout: Boolean, spine: Element?): WPMetadata {
        fun dc(name: String) = opf.getElementsByTag("dc:$name").map { it.text().trim() }.filter { it.isNotEmpty() }
        val progression = when (spine?.attr("page-progression-direction")) {
            "rtl" -> WPReadingProgression.RTL
            "ltr" -> WPReadingProgression.LTR
            else -> WPReadingProgression.AUTO
        }
        return WPMetadata(
            title = dc("title").firstOrNull() ?: "",
            identifier = dc("identifier").firstOrNull(),
            conformsTo = "https://readium.org/webpub-manifest/profiles/epub",
            language = dc("language").firstOrNull(),
            author = dc("creator"),
            publisher = dc("publisher"),
            subject = dc("subject"),
            description = dc("description").firstOrNull(),
            readingProgression = progression,
            rendition = if (fixedLayout) mapOf("layout" to JsonPrimitive("fixed")) else emptyMap(),
        )
    }

    /** One position per [POSITION_BYTES] of each reflowable chapter (one per page for fixed layout). */
    private fun positions(spine: List<Item>, sizes: Map<String, Long>, fixedLayout: Boolean): List<R2Locator> {
        val perItem = spine.map { item ->
            if (fixedLayout) 1 else maxOf(1, ceil((sizes[item.path] ?: 0L) / POSITION_BYTES).toInt())
        }
        val total = perItem.sum()
        var position = 0
        return spine.zip(perItem).flatMap { (item, count) ->
            (0 until count).map { n ->
                position++
                R2Locator(
                    href = item.path,
                    type = item.type,
                    locations = R2Location(
                        position = position,
                        progression = n.toFloat() / count,
                        totalProgression = (position - 1).toFloat() / total,
                    ),
                )
            }
        }
    }

    /** A list from the EPUB 3 navigation document: <nav epub:type="toc|landmarks|page-list"><ol><li><a>… */
    private fun navList(bookId: KomgaBookId, doc: Element, type: String, navPath: String): List<WPLink> {
        val nav = doc.getElementsByTag("nav").firstOrNull { it.attr("epub:type").split(' ').contains(type) }
        val list = nav?.children()?.firstOrNull { it.tagName() == "ol" } ?: return emptyList()
        return navItems(bookId, list, navPath.substringBeforeLast('/', ""))
    }

    private fun navItems(bookId: KomgaBookId, ol: Element, dir: String): List<WPLink> =
        ol.children().filter { it.tagName() == "li" }.mapNotNull { li ->
            val label = li.children().firstOrNull { it.tagName() == "a" || it.tagName() == "span" }
            val children = li.children().firstOrNull { it.tagName() == "ol" }
                ?.let { navItems(bookId, it, dir) }.orEmpty()
            val href = label?.attr("href")?.ifBlank { null }
            if (label == null || (href == null && children.isEmpty())) return@mapNotNull null
            WPLink(
                title = label.text().trim(),
                href = href?.let { resourceUrl(bookId, resolve(dir, it)) },
                children = children,
            )
        }

    /** The EPUB 2 table of contents: <navMap><navPoint><navLabel><text/></navLabel><content src=""/>… */
    private fun ncxToc(bookId: KomgaBookId, doc: Element, ncxPath: String): List<WPLink> {
        val navMap = doc.getElementsByTag("navMap").firstOrNull() ?: return emptyList()
        return navPoints(bookId, navMap, ncxPath.substringBeforeLast('/', ""))
    }

    private fun navPoints(bookId: KomgaBookId, parent: Element, dir: String): List<WPLink> =
        parent.children().filter { it.tagName() == "navPoint" }.map { point ->
            val title = point.getElementsByTag("navLabel").firstOrNull()?.text()?.trim().orEmpty()
            val src = point.children().firstOrNull { it.tagName() == "content" }?.attr("src").orEmpty()
            WPLink(
                title = title,
                href = src.ifBlank { null }?.let { resourceUrl(bookId, resolve(dir, it)) },
                children = navPoints(bookId, point, dir),
            )
        }

    /** A link inside the EPUB, relative to [dir], as a path from the EPUB's root; a #fragment is kept. */
    internal fun resolve(dir: String, href: String): String {
        val fragment = href.substringAfter('#', "").let { if (it.isEmpty()) "" else "#$it" }
        val path = percentDecode(href.substringBefore('#'))
        val parts = (if (path.startsWith("/")) emptyList() else dir.split('/').filter { it.isNotEmpty() }) +
            path.split('/')
        val resolved = ArrayDeque<String>()
        for (part in parts) {
            when (part) {
                "", "." -> Unit
                ".." -> resolved.removeLastOrNull()
                else -> resolved.addLast(part)
            }
        }
        return resolved.joinToString("/") + fragment
    }

    private fun percentDecode(s: String): String {
        if ('%' !in s) return s
        val bytes = mutableListOf<Byte>()
        var i = 0
        while (i < s.length) {
            val code = if (s[i] == '%' && i + 2 <= s.lastIndex) s.substring(i + 1, i + 3).toIntOrNull(16) else null
            if (code != null) {
                bytes += code.toByte()
                i += 3
            } else {
                s[i].toString().encodeToByteArray().forEach { bytes += it }
                i++
            }
        }
        return bytes.toByteArray().decodeToString()
    }

    private fun WPLink.toTocEntry(): EpubTocEntry = EpubTocEntry(
        title = title ?: "",
        href = href,
        children = children.map { it.toTocEntry() },
    )
}

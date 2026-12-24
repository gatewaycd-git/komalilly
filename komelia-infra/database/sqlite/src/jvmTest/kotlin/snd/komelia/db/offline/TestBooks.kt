// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO

/** Small real files for the tests (comics: [SearchQuestions.write]). */
internal object TestBooks {
    fun picture(colour: Int): ByteArray = ByteArrayOutputStream().also { out ->
        val image = BufferedImage(40, 60, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until 40) for (y in 0 until 60) image.setRGB(x, y, colour)
        ImageIO.write(image, "png", out)
    }.toByteArray()

    /** A book of two chapters. */
    fun epub(file: File) = ZipOutputStream(file.also { it.parentFile.mkdirs() }.outputStream()).use { zip ->
        fun add(name: String, text: String) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(text.trimIndent().trim().toByteArray())
            zip.closeEntry()
        }

        fun chapter(name: String, title: String) = add(
            name, """
                <?xml version="1.0" encoding="UTF-8"?>
                <html xmlns="http://www.w3.org/1999/xhtml"><head><title>$title</title></head>
                <body><h1>$title</h1><p>${"Curiouser and curiouser! ".repeat(200)}</p></body></html>
            """
        )
        add("mimetype", "application/epub+zip")
        add(
            "META-INF/container.xml", """
                <?xml version="1.0"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles>
                <rootfile full-path="OEBPS/book.opf" media-type="application/oebps-package+xml"/>
                </rootfiles></container>
            """
        )
        add(
            "OEBPS/book.opf", """
                <?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="id">alice</dc:identifier>
                <dc:title>Alice</dc:title><dc:language>en</dc:language></metadata>
                <manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                <item id="one" href="one.xhtml" media-type="application/xhtml+xml"/>
                <item id="two" href="two.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="one"/><itemref idref="two"/></spine></package>
            """
        )
        add(
            "OEBPS/nav.xhtml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                <head><title>Contents</title></head><body><nav epub:type="toc"><ol>
                <li><a href="one.xhtml">Down the Rabbit-Hole</a></li><li><a href="two.xhtml">The Pool of Tears</a></li>
                </ol></nav></body></html>
            """
        )
        chapter("OEBPS/one.xhtml", "Down the Rabbit-Hole")
        chapter("OEBPS/two.xhtml", "The Pool of Tears")
    }
}

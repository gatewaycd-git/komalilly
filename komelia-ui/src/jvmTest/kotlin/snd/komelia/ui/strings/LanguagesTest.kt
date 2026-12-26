// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.strings

import org.w3c.dom.Element
import snd.komelia.ui.APP_LANGUAGES
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A language is in the app once it is complete: every text of the strings file and of both EPUB readers, with the
 * same places for names and numbers as the English one. What is missing or different is listed here by its name. The
 * texts in later.xml, of pages that can't be opened now, may be left out.
 */
class LanguagesTest {

    @Test
    fun everyLanguageIsComplete() {
        val english = appTexts("en")
        APP_LANGUAGES.drop(1).forEach { language ->
            val tag = language.tag
            assertEquals(emptyList(), differences(english, appTexts(tag)), "values-…/strings.xml, $tag")
            READERS.forEach {
                assertEquals(emptyList(), differences(readerTexts(it, "en"), readerTexts(it, tag)), "$it/$tag.json")
            }
        }
    }

    @Test
    fun noLanguageIsThereThatCantBeChosen() {
        val others = APP_LANGUAGES.drop(1).map { it.tag }
        val folders = RESOURCES.listFiles().orEmpty().filter { File(it, "strings.xml").exists() }.map { it.name }
        assertEquals((listOf("values") + others.map { folderOf(it) }).sorted(), folders.sorted())
        READERS.forEach { reader ->
            val files = File(root, reader).listFiles().orEmpty().map { it.name }
            assertEquals((listOf("en") + others).map { "$it.json" }.sorted(), files.sorted(), reader)
        }
    }

    @Test
    fun whatIsMissingOrDifferentIsFound() {
        val english = mapOf("hello" to "Hello %1\$s", "books" to "one:%1\$d book|other:%1\$d books", "ok" to "OK")
        assertEquals(emptyList(), differences(english, english))
        assertEquals(
            listOf("books: missing", "hello: has [] instead of [%1\$s]", "old: not in English"),
            differences(english, mapOf("hello" to "Hallo", "ok" to "OK", "old" to "Alt")),
        )
        // more forms than English has, and one that says "a book" without the number
        assertEquals(
            emptyList(),
            differences(english, english + ("books" to "one:knjiga|few:%1\$d knjige|other:%1\$d knjiga")),
        )
        assertEquals("values-pt-rBR", folderOf("pt-BR"))
        assertEquals("values-de", folderOf("de"))
        assertTrue(appTexts("en").size > ENOUGH)
    }

    /** What is wrong with [translated], by the texts' names. */
    private fun differences(english: Map<String, String>, translated: Map<String, String>): List<String> =
        (english.keys + translated.keys).sorted().mapNotNull { name ->
            val ours = english[name]
            val theirs = translated[name]
            when {
                ours == null -> "$name: not in English"
                theirs.isNullOrBlank() -> "$name: missing"
                placesIn(ours) != placesIn(theirs) -> "$name: has ${placesIn(theirs)} instead of ${placesIn(ours)}"
                else -> null
            }
        }

    /** Where names and numbers go: %1$s in the app, {name} in the EPUB readers. */
    private fun placesIn(text: String) = PLACE.findAll(text).map { it.value }.toSortedSet()

    private fun appTexts(tag: String): Map<String, String> {
        val file = File(File(RESOURCES, folderOf(tag)), "strings.xml")
        val all = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement.childNodes
        return (0 until all.length).mapNotNull { all.item(it) as? Element }.associate { text ->
            val items = text.getElementsByTagName("item")
            text.getAttribute("name") to if (items.length == 0) text.textContent
            else (0 until items.length).map { items.item(it) as Element }
                .joinToString("|") { "${it.getAttribute("quantity")}:${it.textContent}" }
        }
    }

    /** The names here are the last part only, with their place in the file: enough to find them. */
    private fun readerTexts(reader: String, tag: String): Map<String, String> =
        File(File(root, reader), "$tag.json").readLines().mapNotNull { JSON_TEXT.find(it) }
            .mapIndexed { index, text -> "${text.groupValues[1]} ($index)" to text.groupValues[2] }.toMap()

    private fun folderOf(tag: String) =
        if (tag == "en") "values" else "values-" + tag.replace("-", "-r")

    private companion object {
        val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").exists() }
        val RESOURCES = File(root, "komelia-ui/src/commonMain/composeResources")
        val READERS = listOf(
            "komelia-epub-reader/ttu-ebook-reader/src/locales",
            "komelia-epub-reader/komga-webui/src/locales",
        )
        const val ENOUGH = 1500
        val PLACE = Regex("""%\d+\$[sd]|\{\w+}""")
        val JSON_TEXT = Regex("""^\s*"([^"]+)":\s*"((?:[^"\\]|\\.)*)"""")
    }
}

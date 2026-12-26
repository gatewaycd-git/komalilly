// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.strings

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The app's own texts are in US English (25 Dec): "color", "canceled", "anymore", and a box is checked, not ticked.
 * British spelling in the strings file or in the EPUB readers' texts fails here.
 */
class UsEnglishTest {

    @Test
    fun theTextsAreInUsEnglish() {
        val texts = FILES.flatMap { textsOf(File(root, it)) }
        assertTrue(texts.size > ENOUGH, "only ${texts.size} texts found")
        assertEquals(emptyList(), texts.filter { BRITISH.containsMatchIn(it) })
    }

    @Test
    fun britishSpellingIsFoundAndUsIsNot() {
        listOf(
            "Custom colours", "greyed out", "Cancelled", "It isn't there any more.", "Untick Cover", "the ticked books",
            "Organise", "Analysed", "The centre", "Licences", "favourite", "catalogues", "It has travelled",
        ).forEach { assertTrue(BRITISH.containsMatchIn(it), it) }
        listOf(
            "Custom colors", "grayed out", "Canceled", "It isn't there anymore.", "Uncheck Cover", "Analyze", "center",
            "Licenses", "Sticker", "Any more filters?", "Otherwise", "Exercise", "Raised", "four hours", "a dialog",
        ).forEach { assertTrue(!BRITISH.containsMatchIn(it), it) }
    }

    private fun textsOf(file: File): List<String> {
        val pattern = if (file.extension == "json") JSON_TEXT else XML_TEXT
        return pattern.findAll(file.readText()).map { it.groupValues[1] }.toList()
    }

    private companion object {
        /** The folder of the whole project: the tests run in one of its modules. */
        val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").exists() }

        val FILES = listOf(
            "komelia-ui/src/commonMain/composeResources/values/strings.xml",
            "komelia-ui/src/commonMain/composeResources/values/later.xml",
            "komelia-epub-reader/ttu-ebook-reader/src/locales/en.json",
            "komelia-epub-reader/komga-webui/src/locales/en.json",
        )
        const val ENOUGH = 2000

        val XML_TEXT = Regex("<(?:string|item)[^>]*>([^<]*)</")
        val JSON_TEXT = Regex(""":\s*"((?:[^"\\]|\\.)*)"""")

        val BRITISH = listOf(
            // -our, -re, -ogue, -ence and other spellings
            "(colou|favou|behaviou|neighbou|honou|labou|flavou|humou|harbou|rumou)r", "grey",
            "(cent|met|lit|fib|theat)re\\b", "(catal|dial|anal)ogue", "licence", "defence", "offence",
            "programme\\b", "cheque", "storey", "tyre\\b", "artefact", "sceptic", "aluminium", "mould", "plough",
            "pyjama", "jewellery", "judgement", "fulfil\\b",
            // -ise, -yse
            "(organ|recogn|real|custom|synchron|optim|minim|maxim|initial|summar|categor|author|normal|priorit" +
                "|capital|special|util|final|personal|visual|apolog|local|standard|memor)is(e|es|ed|er|ing|ation)\\b",
            "(anal|paral)ys(e|ed|er|ing)\\b",
            // doubled letters
            "(cancel|label|travel|model|signal|total|marvel|fuel|dial|tunnel|channel)l(ed|ing|er)\\b",
            // words
            "\\b(un)?tick(ed|s|ing)?\\b", "(n[’']t|\\bno|\\bnot)\\b.*\\bany more\\b",
            "whilst", "amongst", "learnt", "spelt", "\\btowards\\b", "\\bafterwards\\b", "full stop", "fortnight",
        ).joinToString("|").toRegex(RegexOption.IGNORE_CASE)
    }
}

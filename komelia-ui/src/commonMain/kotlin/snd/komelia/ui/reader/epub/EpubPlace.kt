// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.epub

import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.Node
import com.fleeksoft.ksoup.nodes.TextNode
import snd.komelia.codepointsCount
import snd.komga.client.book.R2LocatorText
import kotlin.math.abs

/*
 * Places in a chapter as the ッツ reader counts them: in characters, without spaces and furigana. (These were part of
 * TtsuReaderState.)
 */

/** So many characters after a place are saved with it. */
private const val WORDS_AFTER = 60

/** The words before the place after [charCount] characters of [elem], and those after it; see [placeOf]. */
internal fun wordsAround(elem: Element, charCount: Long): R2LocatorText? {
    val before = if (charCount <= 0) "" else getTextNodeForCharCount(elem, charCount)?.text() ?: return null
    return R2LocatorText(before = before, after = wordsAfter(countedText(elem), charCount))
}

private val whitespaceRegex = "\\R|\\s".toRegex()
private fun String.removeWhitespacesAndLineBreaks() = this.replace(whitespaceRegex, "")

/**
 * The place [text] was saved for, in characters from the start of [elem]; null when its words aren't there.
 * fork (25 Dec): the same words can be there more than once ("No.", "* * *"), and the first of them opened the
 * book too early in the chapter. So it is the one with the right words after it, and of those (or when a place
 * was saved without them) the nearest to [expected], which isn't exact: Komga knows some positions in a chapter.
 */
internal fun placeOf(elem: Element, text: R2LocatorText, expected: Long): Long? {
    val before = text.before ?: return null
    val after = text.after
    if (before.isEmpty()) return if (after == null) null else 0L

    val places = placesAfter(elem, before)
    val counted = countedText(elem)
    return places.filter { after != null && wordsAfter(counted, it) == after }
        .ifEmpty { places }
        .minByOrNull { abs(it - expected) }
}

/** Characters in [elem] up to and including [words], for every time they are there. */
private fun placesAfter(elem: Element, words: String): List<Long> {
    val places = mutableListOf<Long>()
    var acc = 0L
    for (node in getTextOrGaijiNodes(elem)) {
        if (node !is TextNode) {
            if (isNodeGaiji(node)) acc += 1
            continue
        }
        val nodeText = node.text()
        var at = nodeText.indexOf(words)
        while (at != -1) {
            val counted = nodeText.substring(0, at + words.length)
            places += acc + codepointsCount(counted.removeWhitespacesAndLineBreaks())
            at = nodeText.indexOf(words, at + 1)
        }
        acc += codepointsCount(nodeText.removeWhitespacesAndLineBreaks())
    }
    return places
}

/** The text of [elem] as places in it are counted: without spaces, and with one character for a picture of one. */
private fun countedText(elem: Element): String = getTextOrGaijiNodes(elem).joinToString("") { node ->
    when {
        node is TextNode -> node.text().removeWhitespacesAndLineBreaks()
        isNodeGaiji(node) -> "\uFFFC"
        else -> ""
    }
}

/** What comes after the first [count] characters of a [countedText]; nothing at its end. */
private fun wordsAfter(countedText: String, count: Long): String {
    var start = 0
    var counted = 0L
    while (counted < count && start < countedText.length) {
        // a rare character takes two places and counts as one
        start += if (countedText[start].isHighSurrogate()) 2 else 1
        counted++
    }
    return countedText.drop(start).take(WORDS_AFTER).trimEnd { it.isHighSurrogate() }
}

internal fun charCountForElement(elem: Element): Long {
    return getTextOrGaijiNodes(elem).fold(0L) { acc, node ->
        when {
            node is TextNode -> acc + codepointsCount(node.text().removeWhitespacesAndLineBreaks())
            isNodeGaiji(node) -> acc + 1
            else -> acc
        }
    }
}

private fun getTextNodeForCharCount(elem: Element, targetCharCount: Long): TextNode? {
    var charAcc = 0L
    getTextOrGaijiNodes(elem).forEach { node ->
        if (node is TextNode) {
            charAcc += codepointsCount(node.text().removeWhitespacesAndLineBreaks())
            if (charAcc >= targetCharCount) return node
        } else if (isNodeGaiji(node)) {
            charAcc += 1
        }
    }

    return null
}

private fun getTextOrGaijiNodes(node: Node): List<Node> {
    if (node.childNodeSize() == 0 || !isValidParagraph(node)) {
        return emptyList()
    }

    return node.childNodes().flatMap { childNode ->
        when {
            childNode is TextNode && !childNode.isBlank() -> listOf(childNode)
            isNodeGaiji(childNode) && isValidParagraph(childNode) -> listOf(childNode)
            else -> getTextOrGaijiNodes(childNode)
        }
    }
}

private fun isValidParagraph(node: Node) = when {
    node !is Element -> true
    node.normalName() == "rt" -> false
    node.hasAttr("aria-hidden") || node.hasAttr("hidden") -> false
    else -> true
}

private fun isNodeGaiji(node: Node): Boolean {
    return if (node !is Element || node.tag().normalName() != "img") false
    else isElementGaiji(node)
}

private fun isElementGaiji(el: Element): Boolean {
    return el.classNames().any { it.contains("gaiji") }
}

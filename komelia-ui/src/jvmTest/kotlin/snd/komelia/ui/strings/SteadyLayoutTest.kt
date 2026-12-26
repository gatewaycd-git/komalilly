// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.strings

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A longer word in another language must not move a button to a row of its own. A FlowRow does that, so buttons and
 * chips that are always shown are in a SteadyRow; a FlowRow is for what a person made or a server sent, and for the
 * places listed here, each with its reason.
 */
class SteadyLayoutTest {
    private val source = File("src/commonMain/kotlin/snd/komelia/ui")
    private val row = Regex("""^( *)FlowRow(?:\(| \{)""", RegexOption.MULTILINE)
    private val control = Regex("""\b\w*(?:Button|Chip|DropdownChoice|DropdownChoiceMenu)\b(?=\(| \{)""")

    /** File and how many such rows it may have. */
    private val allowed = mapOf(
        // a question or a warning: its words must be readable whole, so there the buttons may go below each other
        "ChooseFolderAgain.kt" to 1, "ConfirmationDialog.kt" to 1, "DamagedDataView.kt" to 2,
        "MissingDownloadsDialog.kt" to 1, "RemoveServerDialog.kt" to 1,
        // tags, links, roles, filters in use: as many as there are
        "DescriptionChips.kt" to 1, "DropdownChoiceMenu.kt" to 1, "BrowseSearch.kt" to 1, "AccountContent.kt" to 1,
        "UsersContent.kt" to 1, "MangaBakaLinks.kt" to 1, "MangaBakaMeta.kt" to 4, "MangaBakaTags.kt" to 1,
        // fields that are as wide as their row or have a set width, and icons
        "BookConditionsContent.kt" to 1, "SeriesConditionsContent.kt" to 1, "CommonConditionsContent.kt" to 1,
        "FilterEditContent.kt" to 1, "SeriesFilterContent.kt" to 1, "BookScreenContent.kt" to 1,
        // the color tools: fields and one button, on as many rows as the window has room for
        "CurvesContent.kt" to 1, "LevelsContent.kt" to 1,
        // names of methods, the same in every language
        "BottomSheetSettingsOverlay.kt" to 2,
    )

    @Test
    fun `buttons and chips keep their row in every language`() {
        val found = source.walk()
            .filter { it.extension == "kt" && !it.invariantSeparatorsPath.contains("/settings/komf/") }
            .associate { it.name to wrappingRows(it.readText()) }
            .filterValues { it > 0 }
        assertEquals(allowed.toSortedMap(), found.toSortedMap(), "use SteadyRow, or say here why it may wrap")
    }

    private fun wrappingRows(text: String) = row.findAll(text).count { match ->
        val end = text.indexOf("\n${match.groupValues[1]}}", match.range.first)
        control.containsMatchIn(text.substring(match.range.first, end))
    }
}

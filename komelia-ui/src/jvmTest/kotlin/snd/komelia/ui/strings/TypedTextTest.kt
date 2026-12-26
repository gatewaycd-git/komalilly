// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.strings

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * English typed straight into the code of the screens can't be translated: it belongs in values/strings.xml. What
 * isn't a text for people (names, data, technical messages) goes into [NOT_FOR_TRANSLATION].
 */
class TypedTextTest {
    @Test
    fun `no English is typed into the code of the screens`() {
        val found = sources().flatMap { file -> typedIn(file).map { "${file.name}: $it" } }.toList()
        assertEquals(emptyList(), found.filterNot { it in NOT_FOR_TRANSLATION })
    }

    @Test
    fun `the list of exceptions has nothing in it that is gone`() {
        val found = sources().flatMap { file -> typedIn(file).map { "${file.name}: $it" } }.toSet()
        assertEquals(emptySet(), NOT_FOR_TRANSLATION - found)
    }

    @Test
    fun `no list to pick from shows names from the code`() {
        val found = sources().filterNot { "komf" in it.path }.flatMap { file ->
            file.readLines().filter { NAMES_FROM_CODE.containsMatchIn(it) }.map { "${file.name}: ${it.trim()}" }
        }
        assertEquals(emptyList(), found.toList())
    }

    @Test
    fun `text for people is told from names in code`() {
        assertEquals(listOf("Can't open §"), typedInLine("""Text("Can't open ${'$'}{book.name}")"""))
        assertEquals(listOf("Cancel"), typedInLine("""Text("Cancel")"""))
        for (line in listOf(
            """logger.warn { "Can't open it" }""", """val key = "last_page"""", """Text("${'$'}a · ${'$'}b")""",
            """// says "Can't open it"""", """fetch("https://komga.org/docs and more")""",
        )) assertTrue(typedInLine(line).isEmpty(), line)
    }

    private fun sources(): Sequence<File> {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").exists() }
        val modules = listOf("komelia-ui", "komelia-app/shared", "komelia-app/androidApp", "komelia-app/desktopApp")
        return modules.asSequence()
            .flatMap { File(root, "$it/src").walkTopDown().onEnter { dir -> !dir.name.lowercase().endsWith("test") } }
            .filter { it.extension == "kt" && it.name !in LEFT_OUT }
            .filter { file -> LEFT_OUT_FOLDERS.none { it in file.path } }
    }

    private fun typedIn(file: File): List<String> {
        var inRaw = false
        return file.readLines().flatMap { line ->
            if (line.split("\"\"\"").size % 2 == 0) {
                inRaw = !inRaw
                emptyList()
            } else if (inRaw) emptyList() else typedInLine(line)
        }
    }

    private fun typedInLine(line: String): List<String> {
        if (NOT_SHOWN.containsMatchIn(line)) return emptyList()
        return QUOTED.findAll(line).map { it.groupValues[1].replace(VALUE, "§").trim() }.filter(::isForPeople).toList()
    }

    /** Several words, or one that is written as a label is. */
    private fun isForPeople(text: String): Boolean = when {
        // the second: a text within a value, which QUOTED cuts in two
        ADDRESS.containsMatchIn(text) || "\${" in text -> false
        ' ' in text -> WORD.findAll(text).count() >= 2 || LONE_WORD.containsMatchIn(text)
        else -> LABEL.matches(text)
    }

    private companion object {
        val QUOTED = Regex(""""((?:[^"\\]|\\.)*)"""")
        val VALUE = Regex("""\$\{[^}]*}|\$\w+""")
        val WORD = Regex("""[A-Za-z][a-z’']+""")
        val LONE_WORD = Regex("""(^|§ ?)[A-Za-z]{3,}""")
        /** `Kind.entries.map { LabeledEntry(it, it.name) }`: "IsInLast" instead of "Is in the last". */
        val NAMES_FROM_CODE = Regex("""\.(entries|offered)\b.*\.name\)""")
        val LABEL = Regex("""[A-Z][a-z]{2,}[:…!?.]?""")
        val ADDRESS = Regex("""https?:|^(snd|io|com|org|app|androidx)\.""")

        /** Lines for the log, checks, annotations, comments and names in code. */
        val NOT_SHOWN = Regex(
            """logger\.|\bLog\.|^\s*(//|\*|/\*)|@\w+\(|require\w*\(|check\w*\(|error\(|Illegal\w+Exception|""" +
                """Exception\("|const val|testTag|Regex\(|\.replace\(|\bname = "|getProperty"""
        )

        /** Not reachable in the app now (grayed out in Settings), the desktop's log window, and the web app. */
        val LEFT_OUT_FOLDERS =
            listOf("komf", "mangabaka", "onnxruntime", "log", "wasmJsMain")
                .map { "${File.separator}$it${File.separator}" }

        /** Names of flowers and palettes; policies and markup of the EPUB pages; example files; keys. */
        val LEFT_OUT = setOf(
            "Flowers.kt", "Palettes.kt", "BookScripts.kt", "LocalLibrariesHelpDialog.kt",
            // before there is a window, and without the library the strings file is read with
            "DrawingLibraryCheck.kt",
            // for the details of a problem
            "FileNameEncoding.kt",
        )

        val NOT_FOR_TRANSLATION = setOf(
            // the names a page's picture is kept under
            "ThumbnailImage.kt: Fit", "ThumbnailImage.kt: Crop", "ContinuousReaderContent.kt: before §",
            // what other programs say, looked for in their errors
            "ErrorMessage.kt: Fail to fetch", "ErrorMessage.kt: Error from javascript",
            "ReaderPageError.kt: Permission denied",
            // the device's name for the server, names of fonts and the app, a role in the sources' data
            "EpubReaderViewModel.kt: Komelia", "TtsuReaderState.kt: Komelia", "main.kt: Komalilly",
            "AppearanceSettingsContent.kt: Bricolage", "AppearanceSettingsContent.kt: Literata",
            "AppearanceSettingsContent.kt: Fraunces", "BookChoice.kt: cover artist",
            // a language's own name, and the name of the downloads' notifications until the real one is there
            "AppLanguage.kt: English", "App.kt: Downloads",
            // for the EPUB pages, the log, requests and the details of a problem
            "TtsuReaderState.kt: ttu-book-body-wrapper §", "TtsuReaderState.kt: ttu-book-html-wrapper §",
            "BookResourceRequest.kt: Requests to external hosts are not allowed §",
            "PreviewBook.kt: Preview content not loaded: §", "AppModule.kt: only-if-cached, max-stale=2147483647",
            "AndroidAppModule.kt: Accept", "DesktopAppModule.kt: Accept", "App.kt: Android §, § §",
            "GlobalExceptionHandler.kt: Unknown Error",
            "DesktopAppModule.kt: libvips shared libraries were not loaded. libvips is required for image decoding",
            "main.kt: %date %level [%thread] %logger{10} [%file:%line] %msg%n",
            // the names of the keys in code: keyName() has their texts
            "ReaderKeys.kt: Space", "ReaderKeys.kt: Alt", "ReaderKeys.kt: Enter",
            *listOf("Home", "End", "Shift", "Ctrl", "Alt", "Esc").map { "ReaderNavigationHelpDialog.kt: $it" }
                .toTypedArray(),
            *listOf("Home", "End", "Shift", "Ctrl", "Alt", "Esc", "Enter", "Space").map { "KeyName.kt: $it" }
                .toTypedArray(),
            // a place that is never named on screen
            "OfflineDownloadsState.android.kt: Internal",
            // Komf's menus, not reachable now
            "SettingsNavigationMenu.kt: MangaBaka (Beta)",
            *listOf(
                "Komf actions", "Identify", "Link MangaBaka series", "Reset metadata", "Unlink MangaBaka Series",
            ).map { "SeriesContent.kt: $it" }.toTypedArray(),
        )
    }
}

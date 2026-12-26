// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import snd.komelia.ui.LanguageChoice
import java.io.IOException
import java.nio.file.Path
import java.util.Locale
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

private val logger = KotlinLogging.logger("snd.komelia.language")

/**
 * The language chosen in the app, kept in a small [file] of its own: windows that open before the settings can be
 * read, or because they can't, are in it too.
 */
class DesktopLanguageChoice(private val file: Path) : LanguageChoice {
    private val computersOwn = Locale.getDefault()

    @Volatile
    private var tag: String? = null
    override val changes = MutableStateFlow(0)

    override fun chosen(): String? = tag

    /** At the start, before any window. */
    fun useTheOneKept() {
        tag = try {
            if (file.exists()) file.readText().trim().takeIf { isATag(it) } else null
        } catch (e: IOException) {
            logger.warn(e) { "the language chosen couldn't be read" }
            null
        }
        use(tag)
    }

    override fun choose(tag: String?): Boolean {
        this.tag = tag
        use(tag)
        changes.update { it + 1 }
        return try {
            if (tag == null) file.deleteIfExists()
            else {
                file.parent?.createDirectories()
                file.writeText(tag)
            }
            true
        } catch (e: IOException) {
            logger.warn(e) { "the language chosen couldn't be kept" }
            false
        }
    }

    private fun use(tag: String?) = Locale.setDefault(tag?.let(Locale::forLanguageTag) ?: computersOwn)

    private fun isATag(text: String) = Locale.forLanguageTag(text).language.isNotEmpty()
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import snd.komelia.settings.CommonSettingsRepository

private val logger = KotlinLogging.logger("snd.komelia.ui.reader.image.common.PageTurning")

/** fork (23 Dec): what is kept about turning pages on a computer: "Gamer Mode", and whether it was explained. */
class PageTurning(private val settings: CommonSettingsRepository) {
    val gamerMode: Flow<Boolean> = settings.getGamerMode()

    // also when it can't be saved, it doesn't come back with every book
    private var explained = false

    /** True once, ever: the first time a book is read. It is noted before it is shown, so it can't come back. */
    suspend fun isToBeExplained(): Boolean {
        if (explained || settings.getPageTurnHintShown().first()) return false
        explained = true
        try {
            settings.putPageTurnHintShown(true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Couldn't note that page turning was explained: it will be once more after a restart" }
        }
        return true
    }
}

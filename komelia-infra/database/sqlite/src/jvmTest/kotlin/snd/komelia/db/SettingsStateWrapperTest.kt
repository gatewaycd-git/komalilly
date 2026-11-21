// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

/** Settings changed at the same moment must all be kept (the card width slider saves two at once). */
class SettingsStateWrapperTest {
    private data class Settings(val width: Int = 0, val count: Int = 0)

    @Test
    fun changesStartedTogetherAreAllSaved() = runBlocking {
        var saved = Settings()
        // a save that takes a moment, like a database write
        val wrapper = SettingsStateWrapper(Settings()) { delay(20); saved = it }
        launch { wrapper.transform { it.copy(width = 403) } }
        launch { wrapper.transform { it.copy(count = 3) } }.join()
        delay(50)
        assertEquals(Settings(width = 403, count = 3), wrapper.state.value)
        assertEquals(Settings(width = 403, count = 3), saved)
    }
}

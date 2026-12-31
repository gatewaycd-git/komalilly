// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class VanishedPopupsTest {
    private val time = TestTimeSource()
    private val popups = VanishedPopups(time)
    private val disposed = IllegalArgumentException("RootNodeOwner is already disposed")

    /**
     * A list item with an open menu that goes as the list is laid out. If this no longer fails, Compose has been mended
     * and [VanishedPopups] can go.
     */
    @Test
    fun `a popup that goes away while its window is laid out loses that frame only`() {
        val shown = mutableStateOf(true)
        val scene = ImageComposeScene(200, 200) {
            SubcomposeLayout { constraints ->
                val item = if (shown.value) subcompose("item") {
                    Box(Modifier.size(50.dp)) { Popup { Box(Modifier.size(20.dp)) } }
                } else emptyList()
                val placed = item.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
                layout(100, 100) { placed.forEach { it.place(0, 0) } }
            }
        }
        try {
            scene.render(0)
            shown.value = false
            val fault = runCatching { scene.render(16_000_000) }.exceptionOrNull()
            assertNotNull(fault, "Compose lays out a popup that is gone")
            assertTrue(popups.isOnlyALostFrame(fault), "$fault")
            scene.render(32_000_000)
        } finally {
            scene.close()
        }
    }

    @Test
    fun `any other fault still counts`() {
        assertFalse(popups.isOnlyALostFrame(IllegalArgumentException("LayoutNode should be attached")))
        assertFalse(popups.isOnlyALostFrame(NoSuchElementException("RootNodeOwner is already disposed")))
        assertFalse(popups.isOnlyALostFrame(IllegalStateException()))
    }

    @Test
    fun `one that comes back at every frame counts, some now and then don't`() {
        assertEquals(listOf(true, true, true, true, true, false), List(6) { popups.isOnlyALostFrame(disposed) })
        time += 11.seconds
        repeat(20) {
            assertTrue(popups.isOnlyALostFrame(disposed))
            time += 3.seconds
        }
    }
}

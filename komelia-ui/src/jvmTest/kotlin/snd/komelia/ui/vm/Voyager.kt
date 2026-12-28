// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import cafe.adriel.voyager.core.annotation.InternalVoyagerApi
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.ScreenModelStore
import cafe.adriel.voyager.core.model.screenModelScope
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A view model made outside a screen, as tests make them, registered with Voyager under a key of its own: it gets
 * its own coroutine scope (unregistered ones share one), which [disposeTestModels] ends.
 */
@OptIn(InternalVoyagerApi::class)
inline fun <reified T : ScreenModel> fresh(noinline make: () -> T): T =
    ScreenModelStore.getOrPut(TEST_MODELS, UUID.randomUUID().toString(), make).also { testModels += it }

val testModels = ConcurrentLinkedQueue<ScreenModel>()

/**
 * Ends every view model [fresh] made, and their scopes, and waits until nothing of them runs: a text read in the
 * background could come back at the moment the test took the main thread away, which fails the test.
 */
@OptIn(InternalVoyagerApi::class)
fun disposeTestModels() {
    val running = generateSequence { testModels.poll() }.map { it.screenModelScope.coroutineContext.job }.toList()
    ScreenModelStore.onDisposeNavigator(TEST_MODELS)
    runBlocking { withTimeoutOrNull(5.seconds) { running.joinAll() } }
}

const val TEST_MODELS = "view-model-test"

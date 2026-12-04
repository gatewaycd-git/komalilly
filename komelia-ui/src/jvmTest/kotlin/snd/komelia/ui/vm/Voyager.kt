// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import cafe.adriel.voyager.core.annotation.InternalVoyagerApi
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.ScreenModelStore
import java.util.UUID

/**
 * A view model made outside a screen, as tests make them, registered with Voyager under a key of its own: it gets
 * its own coroutine scope (unregistered ones share one), which [disposeTestModels] ends.
 */
@OptIn(InternalVoyagerApi::class)
inline fun <reified T : ScreenModel> fresh(noinline make: () -> T): T =
    ScreenModelStore.getOrPut(TEST_MODELS, UUID.randomUUID().toString(), make)

/** Ends every view model [fresh] made, and their scopes. */
@OptIn(InternalVoyagerApi::class)
fun disposeTestModels() = ScreenModelStore.onDisposeNavigator(TEST_MODELS)

const val TEST_MODELS = "view-model-test"

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
@file:Suppress("UNUSED_PARAMETER", "UnusedParameter", "unused", "EmptyFunctionBlock")

package snd.komelia.ui.settings.finddetails

import androidx.compose.runtime.Composable
import cafe.adriel.voyager.core.screen.Screen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import snd.komelia.komga.api.KomgaApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.ui.DependencyContainer
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesMetadata

/*
 * The build without Find details (F-Droid's): what the rest of the app uses of it, doing and showing nothing. Its
 * menu entries and its Settings section aren't there either (LocalFindDetailsAvailable is false), so none of this is
 * reached. The real ones are in src/findDetails; CI compiles both, so the two can't drift apart.
 */

fun findDetailsSourceNames(names: Set<String>): List<String> = emptyList()

class FindDetailsModels(
    dependencies: DependencyContainer,
    komgaApi: () -> KomgaApi,
    settingsScope: CoroutineScope,
) {
    fun start() = Unit
}

object FindDetailsPreview {
    data class Preview(val metadata: KomgaSeriesMetadata, val coverUrl: String?)

    val state: StateFlow<Map<KomgaSeriesId, Preview>> = MutableStateFlow(emptyMap())
}

class FindDetailsSettingsScreen : Screen {
    @Composable
    override fun Content() = Unit
}

@Composable
fun FindDetailsSeriesButton(series: KomeliaSeries) = Unit

@Composable
fun FindDetailsBookButton(book: KomeliaBook) = Unit

@Composable
fun FindDetailsSheet(series: KomeliaSeries, onDismiss: () -> Unit) = Unit

@Composable
fun FindDetailsBookSheet(book: KomeliaBook, onDismiss: () -> Unit) = Unit

@Composable
fun FindDetailsRunDialog(libraryId: KomgaLibraryId, libraryName: String, onDismiss: () -> Unit) = Unit

@Composable
fun FindDetailsRunDialog(series: List<KomeliaSeries>, onDismiss: () -> Unit) = Unit

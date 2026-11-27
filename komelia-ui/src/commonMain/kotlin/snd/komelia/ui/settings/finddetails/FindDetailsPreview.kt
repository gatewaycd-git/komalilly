// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesMetadata

/**
 * What a series would look like with the fields ticked in the Find details sheet, shown live on the series page
 * (and its cover wherever it appears) behind the sheet. Only on screen: nothing is saved until Save, and the preview
 * goes away when the sheet closes or goes back to the results.
 */
object FindDetailsPreview {
    data class Preview(val metadata: KomgaSeriesMetadata, val coverUrl: String?)

    private val _state = MutableStateFlow<Map<KomgaSeriesId, Preview>>(emptyMap())
    val state: StateFlow<Map<KomgaSeriesId, Preview>> = _state.asStateFlow()

    fun show(seriesId: KomgaSeriesId, preview: Preview) = _state.update { it + (seriesId to preview) }
    fun clear(seriesId: KomgaSeriesId) = _state.update { it - seriesId }
}

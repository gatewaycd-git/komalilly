// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.appearance

import snd.komelia.settings.model.TextSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.settings.model.ThemeSettings
import snd.komelia.ui.LoadState
import snd.komelia.ui.common.cards.defaultCardWidth
import snd.komga.client.book.KomgaReadStatus
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
import snd.komga.client.search.BookConditionBuilder
import snd.komga.client.search.allOfBooks

/**
 * What the Appearance preview shows: the series of the book you're reading (or were last reading), a few of its
 * books around that one, and the page you're on. Null parts fall back to placeholders (no server, nothing read).
 */
data class ThemePreviewContent(
    val series: KomeliaSeries?,
    val books: List<KomeliaBook>,
    val current: KomeliaBook?,
)

class AppSettingsViewModel(
    private val settingsRepository: CommonSettingsRepository,
    private val bookApi: KomgaBookApi,
    private val seriesApi: KomgaSeriesApi,
) : StateScreenModel<LoadState<Unit>>(LoadState.Uninitialized) {
    var cardWidth by mutableStateOf(defaultCardWidth.dp)
    var theme by mutableStateOf(ThemeSettings())
        private set
    var preview by mutableStateOf<ThemePreviewContent?>(null)
        private set
    var showDeleted by mutableStateOf(false)
        private set
    var showFileDetails by mutableStateOf(false)
        private set
    var textSize by mutableStateOf(TextSize.AUTO)
        private set

    suspend fun initialize() {
        if (state.value !is LoadState.Uninitialized) return
        mutableState.value = LoadState.Loading
        cardWidth = settingsRepository.getCardWidth().map { it.dp }.first()
        theme = settingsRepository.getThemeSettings().first()
        showDeleted = settingsRepository.getShowDeleted().first()
        showFileDetails = settingsRepository.getShowFileDetails().first()
        textSize = settingsRepository.getTextSize().first()
        mutableState.value = LoadState.Success(Unit)
        screenModelScope.launch { preview = loadPreview() }
    }

    fun onCardWidthChange(cardWidth: Dp) {
        this.cardWidth = cardWidth
        screenModelScope.launch { settingsRepository.putCardWidth(cardWidth.value.toInt()) }
    }

    fun onThemeChange(theme: ThemeSettings) {
        this.theme = theme
        screenModelScope.launch { settingsRepository.putThemeSettings(theme) }
    }

    fun onThemeReset() = onThemeChange(ThemeSettings())

    fun onTextSizeChange(size: TextSize) {
        textSize = size
        screenModelScope.launch { settingsRepository.putTextSize(size) }
    }

    fun onShowFileDetailsChange(show: Boolean) {
        showFileDetails = show
        screenModelScope.launch { settingsRepository.putShowFileDetails(show) }
    }

    fun onShowDeletedChange(show: Boolean) {
        showDeleted = show
        screenModelScope.launch { settingsRepository.putShowDeleted(show) }
    }

    private suspend fun loadPreview(): ThemePreviewContent {
        // the book you're reading: the most recently read unfinished one, else the most recently read one,
        // else anything (so even a fresh account shows its own covers)
        val current = firstBook(allOfBooks { readStatus { isEqualTo(KomgaReadStatus.IN_PROGRESS) } }, true)
            ?: firstBook(allOfBooks { readStatus { isEqualTo(KomgaReadStatus.READ) } }, true)
            ?: firstBook(allOfBooks { }, false)
            ?: return ThemePreviewContent(null, emptyList(), null)

        val series = runCatching { seriesApi.getOneSeries(current.seriesId) }.getOrNull()
        val seriesBooks = runCatching {
            bookApi.getBookList(
                conditionBuilder = allOfBooks { seriesId { isEqualTo(current.seriesId) } },
                fullTextSearch = null,
                pageRequest = KomgaPageRequest(unpaged = true, sort = KomgaSort.KomgaBooksSort.byNumberAsc()),
            ).content
        }.getOrNull().orEmpty()

        // the current book with one before it and the next ones after, like the series page around it
        val index = seriesBooks.indexOfFirst { it.id == current.id }
        val books = if (index < 0) listOf(current)
        else seriesBooks.subList((index - 1).coerceAtLeast(0), (index + 4).coerceAtMost(seriesBooks.size))
        return ThemePreviewContent(series, books, current)
    }

    private suspend fun firstBook(
        condition: BookConditionBuilder,
        byReadDate: Boolean
    ): KomeliaBook? = runCatching {
        bookApi.getBookList(
            conditionBuilder = condition,
            fullTextSearch = null,
            pageRequest = KomgaPageRequest(
                size = 1,
                sort = if (byReadDate) KomgaSort.KomgaBooksSort.byReadDateDesc()
                else KomgaSort.KomgaBooksSort.byLastModifiedDateDesc()
            ),
        ).content.firstOrNull()
    }.getOrNull()
}

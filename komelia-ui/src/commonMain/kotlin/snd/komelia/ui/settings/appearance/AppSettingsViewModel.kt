// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.appearance

import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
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
import snd.komelia.ui.common.cards.DEFAULT_CARD_WIDTH
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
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

private val logger = KotlinLogging.logger("snd.komelia.ui.settings.appearance.AppSettingsViewModel")

class AppSettingsViewModel(
    private val settingsRepository: CommonSettingsRepository,
    private val bookApi: KomgaBookApi,
    private val seriesApi: KomgaSeriesApi,
) : StateScreenModel<LoadState<Unit>>(LoadState.Uninitialized) {
    var cardWidth by mutableStateOf(DEFAULT_CARD_WIDTH.dp)
    var theme by mutableStateOf(ThemeSettings())
        private set
    var preview by mutableStateOf<ThemePreviewContent?>(null)
        private set
    var textSize by mutableStateOf(TextSize.AUTO)
        private set

    /** fork: Card layout: on a screen change keep the covers per row instead of their size */
    var keepCoverCount by mutableStateOf(false)
        private set

    /** fork: Badge options: the series Count badge counts all books, not those left to read */
    var seriesCountTotal by mutableStateOf(false)
        private set

    /** fork: "Try again" after the choices couldn't be read. */
    fun reload() {
        mutableState.value = LoadState.Uninitialized
        screenModelScope.launch { initialize() }
    }

    suspend fun initialize() {
        if (state.value !is LoadState.Uninitialized) return
        mutableState.value = LoadState.Loading
        try {
            load()
            mutableState.value = LoadState.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Appearance couldn't be read" }
            mutableState.value = LoadState.Error(e)
        }
    }

    private suspend fun load() {
        cardWidth = settingsRepository.getCardWidth().map { it.dp }.first()
        theme = settingsRepository.getThemeSettings().first()
        textSize = settingsRepository.getTextSize().first()
        keepCoverCount = settingsRepository.getCardSizing().first().keepCount
        seriesCountTotal = settingsRepository.getSeriesCountTotal().first()
        // fork: a time limit: one request that never answered kept the spinner up for good. Then (or failing) the
        // sample preview
        screenModelScope.launch {
            preview = withTimeoutOrNull(PREVIEW_WITHIN) { loadPreview() }
                ?: ThemePreviewContent(null, emptyList(), null)
        }
    }

    fun onCardWidthChange(cardWidth: Dp) {
        this.cardWidth = cardWidth
        screenModelScope.launch { settingsRepository.putCardWidth(cardWidth.value.toInt()) }
    }

    /** fork: the card size's place in this screen's range (0 smallest covers, 1 largest) and its covers per row */
    fun onCardSizeChange(position: Float, count: Int) {
        screenModelScope.launch { settingsRepository.putCardSize(position, count) }
    }

    fun onThemeChange(theme: ThemeSettings) {
        this.theme = theme
        screenModelScope.launch { settingsRepository.putThemeSettings(theme) }
    }

    fun onTextSizeChange(size: TextSize) {
        textSize = size
        screenModelScope.launch { settingsRepository.putTextSize(size) }
    }

    fun onKeepCoverCountChange(keep: Boolean) {
        keepCoverCount = keep
        screenModelScope.launch { settingsRepository.putKeepCoverCount(keep) }
    }

    fun onSeriesCountTotalChange(total: Boolean) {
        seriesCountTotal = total
        screenModelScope.launch { settingsRepository.putSeriesCountTotal(total) }
    }

    private suspend fun loadPreview(): ThemePreviewContent {
        // the last book opened, else the last book read, else the first book alphabetically
        val current = loadPreviewBook(bookApi, seriesApi, settingsRepository.getLastOpenedBookId().first())
            ?: return ThemePreviewContent(null, emptyList(), null)

        val series = orNull { seriesApi.getOneSeries(current.seriesId) }
        val seriesBooks = orNull {
            bookApi.getBookList(
                conditionBuilder = allOfBooks { seriesId { isEqualTo(current.seriesId) } },
                fullTextSearch = null,
                pageRequest = KomgaPageRequest(unpaged = true, sort = KomgaSort.KomgaBooksSort.byNumberAsc()),
            ).content
        }.orEmpty()

        // the current book with one before it and the next ones after, like the series page around it
        val index = seriesBooks.indexOfFirst { it.id == current.id }
        val books = if (index < 0) listOf(current)
        else seriesBooks.subList((index - 1).coerceAtLeast(0), (index + 4).coerceAtMost(seriesBooks.size))
        return ThemePreviewContent(series, books, current)
    }
}

private val PREVIEW_WITHIN = 15.seconds

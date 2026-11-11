// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.appearance

import snd.komelia.settings.model.TextSize
import androidx.compose.foundation.layout.BoxWithConstraints
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.rememberUpdatedState
import snd.komelia.ui.settings.LocalSettingsScroll
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.image.coil.BookPageThumbnailRequest
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.settings.model.OnAccentText
import snd.komelia.settings.model.ThemeBackground
import snd.komelia.settings.model.ThemeMode
import snd.komelia.settings.model.ThemeSettings
import snd.komelia.ui.LocalTheme
import snd.komelia.ui.common.cards.BookImageCard
import snd.komelia.ui.common.images.SeriesThumbnail
import snd.komelia.ui.platform.BackPressHandler
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.theme.Oklch
import snd.komelia.ui.theme.Palette
import snd.komelia.ui.theme.Palettes
import snd.komelia.ui.theme.Palettes.asCustomFrom
import snd.komelia.ui.theme.ThemeBuilder
import snd.komelia.ui.theme.contrast
import snd.komelia.ui.theme.toArgbColor
import snd.komelia.ui.theme.toArgbLong
import kotlin.math.roundToInt

private enum class AppearancePage { MAIN, PALETTE, CUSTOM }
private enum class AppearanceSheet { MODE, CARD_WIDTH }

/**
 * Settings > Appearance: a live preview made from your own library (the series you're reading, its books as real
 * cards, the page you're on in the reader), then plain rows. Mode and Card width open a sheet; Palette and Custom
 * colours open their own page, with the preview kept at the top of Custom colours. Changes apply app-wide at once,
 * so the preview simply draws with the current theme.
 */
@Composable
fun AppearanceSettingsContent(
    theme: ThemeSettings,
    onThemeChange: (ThemeSettings) -> Unit,
    onThemeReset: () -> Unit,
    cardWidth: Dp,
    onCardWidthChange: (Dp) -> Unit,
    preview: ThemePreviewContent?,
    showDeleted: Boolean,
    onShowDeletedChange: (Boolean) -> Unit,
    showFileDetails: Boolean,
    onShowFileDetailsChange: (Boolean) -> Unit,
    textSize: TextSize = TextSize.AUTO,
    onTextSizeChange: (TextSize) -> Unit = {},
) {
    var page by rememberSaveable { mutableStateOf(AppearancePage.MAIN) }
    // Palette and Custom colours replace the main page in place: remember where the main page was scrolled to,
    // start sub-pages at the top, and come back to the same spot
    val scroll = LocalSettingsScroll.current
    var mainScroll by rememberSaveable { mutableIntStateOf(0) }
    fun go(to: AppearancePage) {
        if (page == AppearancePage.MAIN) mainScroll = scroll?.value ?: 0
        page = to
    }
    LaunchedEffect(page) {
        val state = scroll ?: return@LaunchedEffect
        if (page == AppearancePage.MAIN) {
            // wait until the main page is tall enough again (the preview may still be loading)
            withTimeoutOrNull(1500) { snapshotFlow { state.maxValue }.first { it >= mainScroll } }
            state.scrollTo(mainScroll)
        } else state.scrollTo(0)
    }
    if (page != AppearancePage.MAIN) BackPressHandler { go(AppearancePage.MAIN) }

    BoxWithConstraints {
    // wide panes (landscape tablets, desktop): the live preview on the left, the settings on the right
    val twoColumns = page == AppearancePage.MAIN && maxWidth >= 860.dp
    Column(
        modifier = Modifier.widthIn(max = if (twoColumns) 1400.dp else 720.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when (page) {
            AppearancePage.MAIN -> if (twoColumns) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel(stringResource(Res.string.appearance_preview))
                    ThemePreview(preview, cardWidth, theme.readerFollowsTheme)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MainPage(
                        theme, onThemeChange, onThemeReset, cardWidth, onCardWidthChange, preview,
                        showDeleted, onShowDeletedChange, showFileDetails, onShowFileDetailsChange,
                        onOpen = { go(it) }, showPreview = false, textSize = textSize, onTextSizeChange = onTextSizeChange,
                    )
                }
            } else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MainPage(
                    theme, onThemeChange, onThemeReset, cardWidth, onCardWidthChange, preview,
                    showDeleted, onShowDeletedChange, showFileDetails, onShowFileDetailsChange,
                    onOpen = { go(it) }, textSize = textSize, onTextSizeChange = onTextSizeChange,
                )
            }

            AppearancePage.PALETTE -> PalettePage(theme, onThemeChange, onBack = { go(AppearancePage.MAIN) },
                onCustom = { go(AppearancePage.CUSTOM) })

            AppearancePage.CUSTOM -> CustomPage(theme, onThemeChange, cardWidth, preview,
                onBack = { go(AppearancePage.MAIN) })
        }
    }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainPage(
    theme: ThemeSettings,
    onThemeChange: (ThemeSettings) -> Unit,
    onThemeReset: () -> Unit,
    cardWidth: Dp,
    onCardWidthChange: (Dp) -> Unit,
    preview: ThemePreviewContent?,
    showDeleted: Boolean,
    onShowDeletedChange: (Boolean) -> Unit,
    showFileDetails: Boolean,
    onShowFileDetailsChange: (Boolean) -> Unit,
    onOpen: (AppearancePage) -> Unit,
    showPreview: Boolean = true,
    textSize: TextSize = TextSize.AUTO,
    onTextSizeChange: (TextSize) -> Unit = {},
) {
    var sheet by remember { mutableStateOf<AppearanceSheet?>(null) }
    val palette = Palettes.of(theme)

    if (showPreview) {
        SectionLabel(stringResource(Res.string.appearance_preview))
        ThemePreview(preview, cardWidth, theme.readerFollowsTheme)
    }

    SectionLabel(stringResource(Res.string.appearance_theme))
    Group {
        NavRow(
            title = stringResource(Res.string.appearance_mode),
            value = stringResource(modeLabel(theme.mode)),
            onClick = { sheet = AppearanceSheet.MODE },
        )
        RowDivider()
        NavRow(
            title = stringResource(Res.string.appearance_palette),
            value = palette.name,
            swatch = palette,
            onClick = { onOpen(AppearancePage.PALETTE) },
        )
        RowDivider()
        NavRow(
            title = stringResource(Res.string.appearance_custom_colours),
            description = stringResource(Res.string.appearance_custom_colours_desc),
            value = if (theme.palette == ThemeSettings.CUSTOM_PALETTE) stringResource(Res.string.appearance_in_use) else null,
            onClick = { onOpen(AppearancePage.CUSTOM) },
        )
        RowDivider()
        SwitchRow(
            title = stringResource(Res.string.appearance_second_accent),
            description = stringResource(Res.string.appearance_second_accent_desc),
            checked = theme.secondAccent,
            onCheckedChange = { onThemeChange(theme.copy(secondAccent = it)) },
        )
        RowDivider()
        SwitchRow(
            title = stringResource(Res.string.appearance_reader_follows),
            description = stringResource(
                if (theme.readerFollowsTheme) Res.string.appearance_reader_follows_on
                else Res.string.appearance_reader_follows_off
            ),
            checked = theme.readerFollowsTheme,
            onCheckedChange = { onThemeChange(theme.copy(readerFollowsTheme = it)) },
        )
    }

    // card width and the Display switches moved to Settings > Library & browsing

    SectionLabel(stringResource(Res.string.appearance_text_size))
    Group {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            FlowRowCompat {
                listOf(
                    TextSize.AUTO to Res.string.appearance_text_size_auto,
                    TextSize.SMALL to Res.string.appearance_text_size_small,
                    TextSize.MEDIUM to Res.string.appearance_text_size_medium,
                    TextSize.LARGE to Res.string.appearance_text_size_large,
                ).forEach { (size, label) ->
                    FilterChip(
                        selected = textSize == size,
                        onClick = { onTextSizeChange(size) },
                        label = { Text(stringResource(label)) },
                        modifier = Modifier.cursorForHand(),
                    )
                }
            }
            Text(
                stringResource(Res.string.appearance_text_size_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }

    SectionLabel(stringResource(Res.string.appearance_status_colours))
    StatusColours()

    OutlinedButton(
        onClick = onThemeReset,
        modifier = Modifier.padding(top = 10.dp).cursorForHand(),
    ) { Text(stringResource(Res.string.appearance_reset)) }

    when (sheet) {
        AppearanceSheet.MODE -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
                Text(stringResource(Res.string.appearance_mode), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                listOf(
                    ThemeMode.LIGHT to null,
                    ThemeMode.DARK to null,
                    ThemeMode.BLACK to Res.string.appearance_mode_black_desc,
                    ThemeMode.SYSTEM to Res.string.appearance_mode_system_desc,
                ).forEach { (mode, description) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onThemeChange(theme.copy(mode = mode)); sheet = null }
                            .padding(vertical = 4.dp),
                    ) {
                        RadioButton(selected = theme.mode == mode, onClick = { onThemeChange(theme.copy(mode = mode)); sheet = null })
                        Column {
                            Text(stringResource(modeLabel(mode)))
                            if (description != null) Text(
                                stringResource(description),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        AppearanceSheet.CARD_WIDTH -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
                Text(
                    "${stringResource(Res.string.appearance_card_width)}  ${cardWidth.value.roundToInt()}",
                    style = MaterialTheme.typography.titleMedium
                )
                Slider(
                    value = cardWidth.value,
                    onValueChange = { onCardWidthChange(it.roundToInt().dp) },
                    steps = 19,
                    valueRange = 150f..350f,
                    modifier = Modifier.cursorForHand(),
                )
                val book = preview?.current
                if (book != null) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        BookImageCard(book = book, modifier = Modifier.width(cardWidth))
                    }
                }
                Button(
                    onClick = { sheet = null },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).cursorForHand(),
                ) { Text(stringResource(Res.string.appearance_done)) }
            }
        }

        null -> {}
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.PalettePage(
    theme: ThemeSettings,
    onThemeChange: (ThemeSettings) -> Unit,
    onBack: () -> Unit,
    onCustom: () -> Unit,
) {
    BackRow(stringResource(Res.string.appearance_palette), onBack)
    val mode = ThemeBuilder.resolveMode(theme.mode, isSystemInDarkTheme())
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        (Palettes.presets + Palettes.custom(theme)).forEach { palette ->
            PaletteCard(
                palette = palette,
                mode = mode,
                secondAccent = theme.secondAccent,
                selected = theme.palette == palette.id,
                onClick = { onThemeChange(theme.copy(palette = palette.id)) },
            )
        }
    }
    Spacer(Modifier.height(4.dp))
    Group {
        NavRow(title = stringResource(Res.string.appearance_custom_colours), onClick = onCustom)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.CustomPage(
    theme: ThemeSettings,
    onThemeChange: (ThemeSettings) -> Unit,
    cardWidth: Dp,
    preview: ThemePreviewContent?,
    onBack: () -> Unit,
) {
    BackRow(stringResource(Res.string.appearance_custom_colours), onBack)
    ThemePreview(preview, cardWidth, theme.readerFollowsTheme)

    val isCustom = theme.palette == ThemeSettings.CUSTOM_PALETTE
    val base = Palettes.of(theme)
    // any change here turns the current palette into the starting point of the custom one
    fun change(block: (ThemeSettings) -> ThemeSettings) = onThemeChange(block(theme.asCustomFrom(base)))

    Group {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(stringResource(Res.string.appearance_accent), style = MaterialTheme.typography.labelLarge)
            ColourPicker(
                selected = if (isCustom) theme.customAccent.toArgbColor() else null,
                onPick = { colour -> change { it.copy(customAccent = colour.toArgbLong()) } },
            )

            Spacer(Modifier.height(8.dp))
            Text(stringResource(Res.string.appearance_background), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeBackground.entries.forEach { background ->
                    FilterChip(
                        selected = isCustom && theme.customBackground == background,
                        onClick = { change { it.copy(customBackground = background) } },
                        label = { Text(stringResource(backgroundLabel(background))) },
                        modifier = Modifier.cursorForHand(),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(stringResource(Res.string.appearance_text_on_accent), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OnAccentText.entries.forEach { option ->
                    FilterChip(
                        selected = isCustom && theme.customTextOnAccent == option,
                        onClick = { change { it.copy(customTextOnAccent = option) } },
                        label = { Text(stringResource(onAccentLabel(option))) },
                        modifier = Modifier.cursorForHand(),
                    )
                }
            }
            // a fixed choice can be hard to read on some accents: say so (Automatic always reads)
            if (isCustom && theme.customTextOnAccent != OnAccentText.AUTO &&
                contrast(MaterialTheme.colorScheme.onPrimary, MaterialTheme.colorScheme.primary) < 3.0
            ) {
                Text(
                    stringResource(Res.string.appearance_text_on_accent_hard),
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalTheme.current.colors.warning,
                )
            }

            if (theme.secondAccent) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(Res.string.appearance_second_accent), style = MaterialTheme.typography.labelLarge)
                ColourPicker(
                    selected = if (isCustom) theme.customSecondAccent.toArgbColor() else null,
                    onPick = { colour -> change { it.copy(customSecondAccent = colour.toArgbLong()) } },
                )
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = if (isCustom) stringResource(Res.string.appearance_custom_hint_custom)
                else stringResource(Res.string.appearance_custom_hint_preset, base.name),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------- preview

@Composable
private fun ThemePreview(preview: ThemePreviewContent?, cardWidth: Dp, readerFollowsTheme: Boolean) {
    Group {
        Column(Modifier.padding(12.dp)) {
            val current = preview?.current
            when {
                preview == null -> Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                current == null -> PlaceholderPreview()

                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val series = preview.series
                        if (series != null) {
                            SeriesThumbnail(
                                seriesId = series.id,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.width(44.dp).aspectRatio(0.703f).clip(RoundedCornerShape(6.dp)),
                            )
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(
                                series?.metadata?.title ?: current.seriesTitle,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (series != null) Text(
                                pluralStringResource(Res.plurals.series_books_count, series.booksCount, series.booksCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(onClick = {}) { Text(readLabel(current), maxLines = 1) }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        preview.books.forEach { book ->
                            val reading = book.id == current.id
                            Column {
                                BookImageCard(
                                    book = book,
                                    modifier = Modifier
                                        .width(cardWidth)
                                        .then(
                                            if (reading) Modifier.border(
                                                3.dp, MaterialTheme.colorScheme.tertiary, RoundedCornerShape(8.dp)
                                            ) else Modifier
                                        ),
                                )
                                if (reading) Text(
                                    stringResource(Res.string.appearance_reading_label),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    ReaderPreview(current, readerFollowsTheme)
                }
            }
        }
    }
}

@Composable
private fun ReaderPreview(book: KomeliaBook, readerFollowsTheme: Boolean) {
    val pages = book.media.pagesCount.coerceAtLeast(1)
    val page = (book.readProgress?.page ?: 1).coerceIn(1, pages)
    val context = LocalPlatformContext.current
    val request = remember(book.id, page) {
        ImageRequest.Builder(context)
            .data(BookPageThumbnailRequest(book.id, page))
            .memoryCacheKey("${book.id.value}-$page-thumb")
            .diskCacheKey("${book.id.value}-$page-thumb")
            .crossfade(true)
            .build()
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(170.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(LocalTheme.current.colors.readerBackground)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
    ) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.align(Alignment.TopCenter).fillMaxHeight().padding(top = 10.dp, bottom = 30.dp),
        )
        // the reader's progress bar, in the theme's colours
        Box(
            Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 12.dp)
                .fillMaxWidth().height(6.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                Modifier.fillMaxHeight().fillMaxWidth(page / pages.toFloat())
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
        Text(
            "$page / $pages",
            style = MaterialTheme.typography.labelSmall,
            color = if (readerFollowsTheme) MaterialTheme.colorScheme.onSurface else Color.White,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 20.dp),
        )
    }
}

/** Before anything is in the library (or without a server): shapes in the theme's colours. */
@Composable
private fun PlaceholderPreview() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.width(44.dp).aspectRatio(0.703f).clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Box(Modifier.fillMaxWidth(0.6f).height(12.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant))
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth(0.3f).height(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant))
        }
        Button(onClick = {}) { Text("#1") }
    }
    Spacer(Modifier.height(8.dp))
    Text(
        stringResource(Res.string.appearance_preview_empty),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun readLabel(book: KomeliaBook): String {
    val number = book.metadata.number.trim()
    val progress = book.readProgress
    return when {
        progress == null -> stringResource(Res.string.series_read_start_number, number)
        !progress.completed -> stringResource(Res.string.series_read_continue_number, number)
        else -> stringResource(Res.string.series_read_again_number, number)
    }
}

// ---------------------------------------------------------------- palette and colour pickers

@Composable
private fun PaletteCard(
    palette: Palette,
    mode: ThemeMode,
    secondAccent: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val look = remember(palette, mode, secondAccent) { ThemeBuilder.build(palette, mode, secondAccent, false) }
    val scheme = look.colorScheme
    Column(
        modifier = Modifier
            .width(150.dp)
            .clip(RoundedCornerShape(10.dp))
            .border(
                if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .cursorForHand()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().height(78.dp).background(scheme.background).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(Modifier.fillMaxWidth(0.6f).height(6.dp).clip(CircleShape).background(scheme.surfaceVariant))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(3) { i ->
                    Box(
                        Modifier.weight(1f).height(28.dp).clip(RoundedCornerShape(3.dp))
                            .background(if (i == 1) scheme.onSurfaceVariant.copy(alpha = 0.35f) else scheme.surfaceVariant)
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(56.dp).height(10.dp).clip(CircleShape).background(scheme.primary))
                Box(Modifier.size(10.dp).clip(CircleShape).background(look.colors.accent2))
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Text(palette.name, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            if (selected) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        }
    }
}

/** Suggested accents as dots, plus a hue slider for any other colour (kept at a pleasant lightness and chroma). */
@OptIn(ExperimentalLayoutApi::class, kotlinx.coroutines.FlowPreview::class)
@Composable
private fun ColourPicker(selected: Color?, onPick: (Color) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.padding(vertical = 8.dp),
    ) {
        Palettes.suggestedAccents.forEach { colour ->
            val isSelected = selected != null && colour.toArgbLong() == selected.toArgbLong()
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .then(
                        if (isSelected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            .padding(4.dp) else Modifier
                    )
                    .clip(CircleShape)
                    .background(colour)
                    .clickable { onPick(colour) }
                    .cursorForHand()
            )
        }
    }
    Text(
        stringResource(Res.string.appearance_hue),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val startHue = remember(selected) { selected?.let { Oklch.from(it).h.toFloat() } ?: 200f }
    var hue by remember { mutableFloatStateOf(startHue) }
    var dragging by remember { mutableStateOf(false) }
    // follow outside changes (a swatch, a reset) but never fight the finger while dragging
    LaunchedEffect(startHue) { if (!dragging) hue = startHue }
    // apply live while dragging, at most ~8 times a second, so the whole app recolours as you slide
    val latestPick by rememberUpdatedState(onPick)
    LaunchedEffect(Unit) {
        snapshotFlow { hue }.drop(1).sample(120).collect { if (dragging) latestPick(hueColour(it)) }
    }
    val rainbow = remember { Brush.horizontalGradient((0..12).map { hueColour(it * 30f) }) }
    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().height(40.dp)) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(12.dp).clip(CircleShape).background(rainbow))
        Slider(
            value = hue,
            onValueChange = { dragging = true; hue = it },
            onValueChangeFinished = { dragging = false; onPick(hueColour(hue)) },
            valueRange = 0f..360f,
            colors = SliderDefaults.colors(
                thumbColor = hueColour(hue),
                activeTrackColor = Color.Transparent,
                inactiveTrackColor = Color.Transparent,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth().cursorForHand(),
        )
    }
}

private fun hueColour(hue: Float): Color = Oklch(0.68, 0.16, hue.toDouble()).toColor()

// ---------------------------------------------------------------- building blocks

@Composable
private fun StatusColours() {
    val colors = LocalTheme.current.colors
    Group {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            FlowRowCompat {
                StatusChip(stringResource(Res.string.appearance_status_warning), colors.warning, colors.onWarning)
                StatusChip(stringResource(Res.string.appearance_status_error), MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError)
                StatusChip(stringResource(Res.string.appearance_status_success), colors.success, colors.onSuccess)
            }
            Text(
                stringResource(Res.string.appearance_status_colours_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowCompat(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}

@Composable
private fun StatusChip(text: String, background: Color, foreground: Color) {
    Text(
        text,
        color = foreground,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(background).padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 2.dp),
    )
}

@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) { Column(content = content) }
}

@Composable
private fun RowDivider() = HorizontalDivider(
    color = MaterialTheme.colorScheme.outlineVariant,
    modifier = Modifier.padding(horizontal = 14.dp),
)

@Composable
private fun NavRow(
    title: String,
    onClick: () -> Unit,
    description: String? = null,
    value: String? = null,
    swatch: Palette? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).cursorForHand()
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (description != null) Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (swatch != null) {
            Box(
                Modifier.padding(end = 6.dp).size(14.dp).clip(CircleShape)
                    .background(if (swatch.mono) MaterialTheme.colorScheme.onSurface else swatch.accent)
            )
        }
        if (value != null) Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SwitchRow(title: String, description: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }.cursorForHand()
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun BackRow(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.cursorForHand()) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
        }
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

private fun modeLabel(mode: ThemeMode): StringResource = when (mode) {
    ThemeMode.LIGHT -> Res.string.appearance_mode_light
    ThemeMode.DARK -> Res.string.appearance_mode_dark
    ThemeMode.BLACK -> Res.string.appearance_mode_black
    ThemeMode.SYSTEM -> Res.string.appearance_mode_system
}

private fun onAccentLabel(option: OnAccentText): StringResource = when (option) {
    OnAccentText.AUTO -> Res.string.appearance_text_on_accent_auto
    OnAccentText.WHITE -> Res.string.appearance_text_on_accent_white
    OnAccentText.BLACK -> Res.string.appearance_text_on_accent_black
}

private fun backgroundLabel(background: ThemeBackground): StringResource = when (background) {
    ThemeBackground.NEUTRAL -> Res.string.appearance_background_neutral
    ThemeBackground.WARM -> Res.string.appearance_background_warm
    ThemeBackground.COOL -> Res.string.appearance_background_cool
    ThemeBackground.TINTED -> Res.string.appearance_background_tinted
}

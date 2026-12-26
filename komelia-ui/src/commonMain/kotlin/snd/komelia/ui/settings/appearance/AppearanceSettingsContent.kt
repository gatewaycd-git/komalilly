// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.appearance

import snd.komelia.ui.common.components.CARD_ROW
import snd.komelia.ui.common.components.SteadyRow
import snd.komelia.ui.common.components.SteadyItem
import snd.komelia.ui.common.components.ChipText
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_palette_custom
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_badge_reorder
import snd.komelia.ui.common.cards.coverCounts
import snd.komelia.ui.common.cards.coverWidth
import snd.komelia.ui.common.cards.coversPerRow
import snd.komelia.ui.common.cards.gridWidthOfThisScreen
import snd.komelia.ui.common.cards.sizePosition
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_card_per_row
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_details_layout
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_details_pills
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_details_rows
import snd.komelia.ui.common.cards.screenCardWidth
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_badge_hint_side
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_badge_hint_split
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_badge_place_4
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_badge_place_3
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_badge_place_2
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_badge_place_1
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_badge_right
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_badge_left
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_badge_where
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_badge_downloading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_badge_downloaded
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_badge_count
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_badge_read
import snd.komelia.ui.platform.cursorForMove
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.runtime.key
import snd.komelia.settings.model.BadgeKind
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import snd.komelia.ui.common.cards.CoverShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalDensity
import snd.komga.client.book.KomgaBookId
import snd.komelia.ui.theme.LocalPageLayout
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalWindowInfo
import snd.komelia.ui.theme.coverShape
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.offset
import snd.komelia.ui.theme.cornerShape
import snd.komelia.ui.theme.factor
import snd.komelia.ui.theme.headingFontFamily
import snd.komelia.ui.theme.pillShape
import snd.komelia.settings.model.TextSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.LocalContentColor
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import snd.komelia.ui.common.components.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.MutableIntState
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
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_back
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.image.coil.BookPageThumbnailRequest
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.settings.model.OnAccentText
import snd.komelia.settings.model.ThemeBackground
import snd.komelia.settings.model.CornerStyle
import snd.komelia.settings.model.HeadingFont
import snd.komelia.settings.model.DetailsLayout
import snd.komelia.settings.model.PaletteStrength
import snd.komelia.settings.model.ThemeMode
import snd.komelia.settings.model.ThemeSettings
import snd.komelia.ui.LocalTheme
import snd.komelia.ui.common.cards.BookImageCard
import snd.komelia.ui.common.images.SeriesThumbnail
import snd.komelia.ui.common.images.BookThumbnail
import snd.komelia.ui.common.cards.CoverBadges
import snd.komelia.ui.common.cards.DownloadedBadge
import snd.komelia.ui.common.cards.DownloadedCountBadge
import snd.komelia.ui.common.cards.DownloadingBadge
import snd.komelia.ui.common.cards.QuickReadBadgeSample
import snd.komelia.ui.common.cards.UnreadCountBadge
import snd.komelia.settings.model.BadgeLook
import snd.komelia.settings.model.BadgePosition
import androidx.compose.foundation.layout.offset
import snd.komelia.ui.platform.BackPressHandler
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.theme.Oklch
import snd.komelia.ui.theme.Palette
import snd.komelia.ui.theme.Palettes
import snd.komelia.ui.theme.Palettes.asCustomFrom
import snd.komelia.ui.theme.contrast
import snd.komelia.ui.theme.toArgbColor
import snd.komelia.ui.theme.toArgbLong
import kotlin.math.roundToInt

private enum class AppearancePage { MAIN, CUSTOM }
private enum class AppearanceSheet { SECOND_COLOUR }

/** The Appearance switches that are not part of [ThemeSettings]: under Card layout and under Badge options. */
class AppearanceSwitches(
    val keepCoverCount: Boolean,
    val onKeepCoverCountChange: (Boolean) -> Unit,
    val seriesCountTotal: Boolean,
    val onSeriesCountTotalChange: (Boolean) -> Unit,
)

/**
 * Settings > Appearance: a live preview made from your own library (the series you're reading, its books as real
 * cards, the page you're on in the reader), then the theme controls on the page itself: a four-way mode switch,
 * the palettes as a row of swatches, and, with Second accent on, a second row of swatches to pick it. The rainbow
 * swatch of the palette row opens Custom colours (its own page, preview kept at the top); the one of the second
 * row opens a colour sheet. Changes apply app-wide at once, so the preview simply draws with the current theme, and
 * it stays pinned at the top while the settings scroll ([PinnedPreview]).
 */
@Composable
fun AppearanceSettingsContent(
    theme: ThemeSettings,
    onThemeChange: (ThemeSettings) -> Unit,
    cardWidth: Dp,
    onCardWidthChange: (Dp) -> Unit,
    preview: ThemePreviewContent?,
    textSize: TextSize = TextSize.AUTO,
    onTextSizeChange: (TextSize) -> Unit = {},
    /** fork: the card size's place in this screen's range (0 smallest covers, 1 largest) and its covers per row */
    onCardSizeChange: (position: Float, count: Int) -> Unit = { _, _ -> },
    switches: AppearanceSwitches,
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

    val pin = remember { PreviewPin() }
    // the cover width on this screen: what the card setting gives here
    val shownWidth = screenCardWidth(cardWidth)
    BoxWithConstraints {
    // where the page's content starts: the preview stays pinned here once the page scrolls past it
    Spacer(Modifier.onGloballyPositioned { pin.anchorY = it.positionInRoot().y })
    // wide panes (landscape tablets, desktop): the live preview on the left, the settings on the right. 800 dp:
    // a 1200 dp wide tablet on its side leaves 827 dp beside the Settings list (860 put it in one column, like a phone)
    val twoColumns = page == AppearancePage.MAIN && maxWidth >= 800.dp
    Column(
        modifier = Modifier.widthIn(max = if (twoColumns) 1400.dp else 720.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when (page) {
            AppearancePage.MAIN -> if (twoColumns) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel(stringResource(Res.string.appearance_preview))
                    PinnedPreview(pin, floats = false) { ThemePreview(preview, shownWidth, theme.readerFollowsTheme) }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MainPage(
                        theme, onThemeChange, shownWidth, onCardWidthChange,
                        onCardSizeChange, preview,
                        onOpen =
                            { go(it) }, showPreview = false, textSize = textSize, onTextSizeChange = onTextSizeChange,
                        pin = pin, switches = switches,
                    )
                }
            } else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MainPage(
                    theme, onThemeChange, shownWidth, onCardWidthChange,
                    onCardSizeChange, preview,
                    onOpen = { go(it) }, textSize = textSize, onTextSizeChange = onTextSizeChange, pin = pin,
                    switches = switches,
                )
            }

            AppearancePage.CUSTOM -> CustomPage(theme, onThemeChange, shownWidth, preview, pin,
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
    cardWidth: Dp,
    onCardWidthChange: (Dp) -> Unit,
    onCardSizeChange: (position: Float, count: Int) -> Unit,
    preview: ThemePreviewContent?,
    onOpen: (AppearancePage) -> Unit,
    showPreview: Boolean = true,
    textSize: TextSize = TextSize.AUTO,
    onTextSizeChange: (TextSize) -> Unit = {},
    pin: PreviewPin,
    switches: AppearanceSwitches,
) {
    var sheet by remember { mutableStateOf<AppearanceSheet?>(null) }
    val palette = Palettes.of(theme)

    if (showPreview) {
        SectionLabel(stringResource(Res.string.appearance_preview))
        PinnedPreview(pin) { ThemePreview(preview, cardWidth, theme.readerFollowsTheme) }
    }

    SectionLabel(stringResource(Res.string.appearance_theme))
    val isCustom = theme.palette == ThemeSettings.CUSTOM_PALETTE
    val ownColour = stringResource(Res.string.appearance_your_own_colour)
    Group {
        SegmentedSwitch(
            // fork: System last (user), after the three looks it chooses between
            options = listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.BLACK, ThemeMode.SYSTEM),
            selected = theme.mode,
            label = { stringResource(modeLabel(it)) },
            onChange = { onThemeChange(theme.copy(mode = it)) },
        )
        RowDivider()

        // the palette: every preset as a swatch; the rainbow one is your own colours (opens Custom colours)
        PickHeader(
            stringResource(Res.string.appearance_palette),
            if (isCustom) stringResource(Res.string.appearance_palette_custom) else palette.name,
        )
        Swatches {
            Palettes.presets.forEach { preset ->
                Swatch(
                    colour = if (preset.mono) MaterialTheme.colorScheme.onSurface else preset.accent,
                    selected = theme.palette == preset.id,
                    label = preset.name,
                    onClick = { onThemeChange(theme.copy(palette = preset.id)) },
                )
            }
            Swatch(colour = null, selected = isCustom, label = ownColour) {
                onThemeChange(theme.copy(palette = ThemeSettings.CUSTOM_PALETTE))
                onOpen(AppearancePage.CUSTOM)
            }
        }
        RowDivider()

        // how far the palette colours backgrounds and cards, not only the accent
        PickHeader(stringResource(Res.string.appearance_palette_strength), null)
        SegmentedSwitch(
            options = PaletteStrength.entries,
            selected = theme.paletteStrength,
            label = { stringResource(strengthLabel(it)) },
            onChange = { onThemeChange(theme.copy(paletteStrength = it)) },
            topPadding = 0.dp,
        )
        RowDivider()

        // the second accent: switched on, a second row of swatches picks it. A custom palette's own second
        // colour is the one made with the rainbow swatch, so it has no separate "own" swatch
        val base = Palettes.base(theme)
        val choice = theme.secondAccentChoice
        val ownChoice = ThemeSettings.OWN_SECOND_ACCENT
        val customChoice = if (isCustom) ownChoice else ThemeSettings.CUSTOM_PALETTE
        PickHeader(
            title = stringResource(Res.string.appearance_second_accent),
            value = when {
                !theme.secondAccent -> null
                choice == customChoice || (isCustom && choice == ThemeSettings.CUSTOM_PALETTE) -> ownColour
                choice == ownChoice -> stringResource(Res.string.appearance_second_accent_own, base.name)
                else -> Palettes.presets.firstOrNull { it.id == choice }?.name
            },
            onClick = { onThemeChange(theme.copy(secondAccent = !theme.secondAccent)) },
        ) { Switch(checked = theme.secondAccent, onCheckedChange = { onThemeChange(theme.copy(secondAccent = it)) }) }
        if (theme.secondAccent) Swatches {
            if (!isCustom) Swatch(
                colour = base.secondAccent,
                selected = choice == ownChoice,
                label = stringResource(Res.string.appearance_second_accent_own, base.name),
                onClick = { onThemeChange(theme.copy(secondAccentChoice = ownChoice)) },
            )
            Palettes.presets.filter { it.id != theme.palette && !it.mono }.forEach { preset ->
                Swatch(
                    colour = preset.accent,
                    selected = choice == preset.id,
                    label = preset.name,
                    onClick = { onThemeChange(theme.copy(secondAccentChoice = preset.id)) },
                )
            }
            Swatch(
                colour = null,
                selected = choice == customChoice || (isCustom && choice == ThemeSettings.CUSTOM_PALETTE),
                label = ownColour,
            ) {
                onThemeChange(theme.copy(secondAccentChoice = customChoice))
                sheet = AppearanceSheet.SECOND_COLOUR
            }
        }
        RowDivider()
        SwitchRow(
            title = stringResource(Res.string.appearance_reader_follows),
            checked = theme.readerFollowsTheme,
            onCheckedChange = { onThemeChange(theme.copy(readerFollowsTheme = it)) },
        )
    }

    // the Display switches live in Settings > Library & browsing; card size is here, under Style

    SectionLabel(stringResource(Res.string.appearance_style))
    Group {
        LanguagePick()
        StylePick(
            stringResource(Res.string.appearance_text_size),
            listOf(
                TextSize.AUTO to Res.string.appearance_text_size_auto,
                TextSize.SMALL to Res.string.appearance_text_size_small,
                TextSize.MEDIUM to Res.string.appearance_text_size_medium,
                TextSize.LARGE to Res.string.appearance_text_size_large,
            ).map { (size, label) ->
                SteadyItem {
                    FilterChip(
                        selected = textSize == size,
                        onClick = { onTextSizeChange(size) },
                        label = { ChipText(stringResource(label)) },
                        modifier = Modifier.cursorForHand(),
                    )
                }
            },
            perNarrowRow = 4,
        )
        RowDivider()
        // one segment per covers-per-row count that fits this screen, the same pill as Theme: a few large covers
        // on the left, many small ones on the right. A tap saves the count and where it sits in the range (which of
        // the two a screen change keeps: see CardSize.kt)
        val gridWidth = gridWidthOfThisScreen()
        val counts = coverCounts(gridWidth)
        val count = coversPerRow(gridWidth, cardWidth).coerceIn(counts)
        PickHeader(
            stringResource(Res.string.appearance_card_layout),
            pluralStringResource(Res.plurals.appearance_card_per_row, count, count),
        )
        SegmentedSwitch(
            options = counts.toList(),
            selected = count,
            label = { it.toString() },
            onChange = { chosen ->
                onCardWidthChange(coverWidth(gridWidth, chosen))
                onCardSizeChange(sizePosition(gridWidth, chosen), chosen)
            },
            topPadding = 0.dp,
        )
        // on a screen change keep the covers per row instead of their size
        SwitchRow(
            title = stringResource(Res.string.appearance_keep_cover_count),
            description = stringResource(Res.string.appearance_keep_cover_count_desc),
            checked = switches.keepCoverCount,
            onCheckedChange = switches.onKeepCoverCountChange,
        )
        RowDivider()
        // each typeface's chip is drawn in that typeface; A to Z, with System (the device's own font) last
        val fonts = listOf(HeadingFont.BRICOLAGE, HeadingFont.FRAUNCES, HeadingFont.LITERATA, HeadingFont.SYSTEM)
        StylePick(
            stringResource(Res.string.appearance_heading_typeface),
            fonts.map { font ->
                SteadyItem {
                    FilterChip(
                        selected = theme.headingFont == font,
                        onClick = { onThemeChange(theme.copy(headingFont = font)) },
                        label = {
                            Text(
                                text = when (font) {
                                    HeadingFont.BRICOLAGE -> "Bricolage"
                                    HeadingFont.SYSTEM -> stringResource(Res.string.appearance_heading_typeface_system)
                                    HeadingFont.LITERATA -> "Literata"
                                    HeadingFont.FRAUNCES -> "Fraunces"
                                },
                                fontFamily = headingFontFamily(font),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        modifier = Modifier.cursorForHand(),
                    )
                }
            },
        )
        RowDivider()
        // one Corners row for everything; with "Interface corners" on, covers and the interface get one each
        val separate = theme.separateInterfaceCorners
        CornersPick(
            title = stringResource(
                if (separate) Res.string.appearance_cover_corners else Res.string.appearance_corners
            ),
            selected = theme.corners,
            onPick = { onThemeChange(theme.copy(corners = it)) },
        )
        SwitchRow(
            title = stringResource(Res.string.appearance_interface_corners),
            description = stringResource(Res.string.appearance_interface_corners_desc),
            checked = separate,
            onCheckedChange = { onThemeChange(theme.copy(separateInterfaceCorners = it)) },
        )
        if (separate) CornersPick(
            title = null,
            selected = theme.interfaceCorners,
            onPick = { onThemeChange(theme.copy(interfaceCorners = it)) },
        )
        RowDivider()
        // how the details on series and book pages look (two of the looks of the details mockup's round 4)
        StylePick(
            stringResource(Res.string.appearance_details_layout),
            listOf(
                DetailsLayout.PILLS to Res.string.appearance_details_pills,
                DetailsLayout.SWIPE_ROWS to Res.string.appearance_details_rows,
            ).map { (layout, label) ->
                SteadyItem {
                    FilterChip(
                        selected = theme.detailsLayout == layout,
                        onClick = { onThemeChange(theme.copy(detailsLayout = layout)) },
                        label = { ChipText(stringResource(label)) },
                        modifier = Modifier.cursorForHand(),
                    )
                }
            },
        )
        RowDivider()
        // where the cover badges sit (Split / left / right), their order (drag) and each one's look
        BadgeSettings(theme, onThemeChange, switches)
    }

    SectionLabel(stringResource(Res.string.appearance_status_colours))
    StatusColours()

    when (sheet) {
        // your own second accent, on any palette
        AppearanceSheet.SECOND_COLOUR -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
                Text(stringResource(Res.string.appearance_second_accent), style = MaterialTheme.typography.titleMedium)
                ColourPicker(
                    selected = theme.customSecondAccent.toArgbColor(),
                    onPick = { colour ->
                        onThemeChange(
                            theme.copy(
                                customSecondAccent = colour.toArgbLong(),
                                secondAccentChoice = if (theme.palette == ThemeSettings.CUSTOM_PALETTE)
                                    ThemeSettings.OWN_SECOND_ACCENT else ThemeSettings.CUSTOM_PALETTE,
                            )
                        )
                    },
                )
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
private fun ColumnScope.CustomPage(
    theme: ThemeSettings,
    onThemeChange: (ThemeSettings) -> Unit,
    cardWidth: Dp,
    preview: ThemePreviewContent?,
    pin: PreviewPin,
    onBack: () -> Unit,
) {
    BackRow(stringResource(Res.string.appearance_custom_colours), onBack)
    PinnedPreview(pin) { ThemePreview(preview, cardWidth, theme.readerFollowsTheme) }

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
            SteadyRow(
                items = ThemeBackground.entries.map { background ->
                    SteadyItem {
                        FilterChip(
                            selected = isCustom && theme.customBackground == background,
                            onClick = { change { it.copy(customBackground = background) } },
                            label = { ChipText(stringResource(backgroundLabel(background))) },
                            modifier = Modifier.cursorForHand(),
                        )
                    }
                },
                gap = 8.dp,
                rowGap = 0.dp,
                splitBelow = CARD_ROW,
                perNarrowRow = 4,
            )

            Spacer(Modifier.height(8.dp))
            Text(stringResource(Res.string.appearance_text_on_accent), style = MaterialTheme.typography.labelLarge)
            SteadyRow(
                items = OnAccentText.entries.map { option ->
                    SteadyItem {
                        FilterChip(
                            selected = isCustom && theme.customTextOnAccent == option,
                            onClick = { change { it.copy(customTextOnAccent = option) } },
                            label = { ChipText(stringResource(onAccentLabel(option))) },
                            modifier = Modifier.cursorForHand(),
                        )
                    }
                },
                gap = 8.dp,
                rowGap = 0.dp,
                splitBelow = CARD_ROW,
            )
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
                    // a custom palette's own second colour is this one: make sure it is the one in use
                    onPick = { colour ->
                        change {
                            it.copy(
                                customSecondAccent = colour.toArgbLong(),
                                secondAccentChoice = ThemeSettings.OWN_SECOND_ACCENT,
                            )
                        }
                    },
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

/** Where the Appearance page's content starts on screen, so the preview knows where to stay. */
private class PreviewPin {
    var anchorY = 0f
}

/**
 * Keeps the preview in view: once the page scrolls past it, it stays at the top and the settings scroll under it, so
 * a change shows in the preview as it is made. While pinned it floats: it lifts on a shadow and the settings stay
 * visible around its corners as they pass beneath. It takes at most 65% of the visible height (nearly all of it in
 * two columns); where it is taller even with its reader strip at its smallest (an upright phone or 7" tablet) it is
 * drawn smaller while pinned, to half the height. [floats] is false
 * where nothing passes under it (the two-column layout).
 */
/** The reader strip's smallest height: the one part of the preview that gives up height to fit the pinning limit. */
private val READER_STRIP_MIN_HEIGHT = 96.dp

/** fork: the reader strip's drawn height, reported to [PinnedPreview] so it knows the rest of the preview's height. */
private val LocalReaderStripHeight = staticCompositionLocalOf<MutableIntState?> { null }

/** fork: where the settings scroll under a preview too tall for 65% of the screen, it is drawn this share of it. */
private const val PINNED_SHARE_WHEN_SHRUNK = 0.5f

/** fork: the pinned preview's shadow, and the room its band (see [PinnedPreview]) leaves above and below it. */
private val PINNED_LIFT = 12.dp
private val BAND_ABOVE = 24.dp
private val BAND_BELOW = 10.dp

/** fork: drawn smaller than this, its text is too small to read; it then scrolls away instead of pinning. */
private const val PINNED_SCALE_MIN = 0.6f
private val PAGE_RETRY_FIRST = 5.seconds
private val PAGE_RETRY_LONGEST = 1.minutes

@Composable
private fun PinnedPreview(pin: PreviewPin, floats: Boolean = true, content: @Composable () -> Unit) {
    val scroll = LocalSettingsScroll.current
    val density = LocalDensity.current
    // settings scroll under a floating preview, so it may take 65% of the height; in two columns nothing passes
    // under it and it may take nearly all of it (landscape tablets would otherwise squeeze out the reader strip)
    val limit = if (floats) 0.65f else 0.97f
    // how far below the top of the page the preview sits, and how tall it is
    var gap by remember { mutableIntStateOf(0) }
    var height by remember { mutableIntStateOf(0) }
    // fork: the preview's height with the reader strip at its smallest, measured (the rest grows with the text size
    // and the notes under the covers; a fixed guess went stale and squeezed the strip to a sliver)
    val stripHeight = remember { mutableIntStateOf(0) }
    val smallestWhole = height - stripHeight.intValue + with(density) { READER_STRIP_MIN_HEIGHT.roundToPx() }
    val viewport = scroll?.viewportSize?.takeIf { it > 0 } ?: 0
    // fork: upright phones and 7" tablets: the preview doesn't fit 65% of the screen even with the strip at its
    // smallest. It keeps the strip at that size and, while pinned, is drawn smaller as a whole (same proportions,
    // nothing squeezed) to cover half the screen; the page below doesn't move. Where that would make it too small
    // to read it scrolls away instead
    val shrinks = floats && viewport > 0 && height > 0 && smallestWhole > viewport * limit
    val pinnedScale = if (shrinks) (viewport * PINNED_SHARE_WHEN_SHRUNK / smallestWhole).coerceAtMost(1f) else 1f
    val pinned by remember(scroll, shrinks, pinnedScale, viewport) {
        derivedStateOf {
            val fits = if (shrinks) pinnedScale >= PINNED_SCALE_MIN else height <= viewport * limit
            scroll != null && fits && scroll.value > gap
        }
    }
    val lift by animateDpAsState(if (pinned && floats) PINNED_LIFT else 0.dp)
    // fork (10 Dec): where it floats, a band of the page's colour across the whole width behind it, so the settings
    // passing under it disappear under one edge instead of showing cut-off pieces on both sides of it
    var leftInRoot by remember { mutableIntStateOf(0) }
    val windowWidth = LocalWindowInfo.current.containerSize.width
    val band = MaterialTheme.colorScheme.surface
    val bandEdge = MaterialTheme.colorScheme.outlineVariant
    val scale by animateFloatAsState(if (pinned) pinnedScale else 1f)
    // the most the preview may take: just under the pinning limit, so the reader strip gives up height to fit, but
    // never below the preview with the strip at its smallest; no cap while the page's height isn't known yet, or in
    // two columns when it can't fit anyway (it then scrolls away with the strip at full height)
    val maxHeight = when {
        viewport == 0 || height == 0 -> 2000.dp
        shrinks -> with(density) { smallestWhole.toDp() }
        viewport * (limit - 0.01f) >= smallestWhole -> with(density) { (viewport * (limit - 0.01f)).toDp() }
        else -> 2000.dp
    }
    Box(
        Modifier
            .heightIn(max = maxHeight)
            .onGloballyPositioned {
                gap = (it.positionInRoot().y - pin.anchorY).roundToInt()
                height = it.size.height
                leftInRoot = it.positionInRoot().x.roundToInt()
            }
            .zIndex(1f)
            .offset { IntOffset(0, if (pinned) scroll!!.value - gap else 0) }
            .drawBehind {
                val shown = (lift / PINNED_LIFT).coerceIn(0f, 1f)
                if (shown > 0f) {
                    val above = BAND_ABOVE.toPx()
                    val bottom = size.height * scale + BAND_BELOW.toPx()
                    val left = -leftInRoot.toFloat()
                    val wide = windowWidth.toFloat()
                    drawRect(band.copy(alpha = shown), Offset(left, -above), Size(wide, bottom + above))
                    drawRect(bandEdge.copy(alpha = shown), Offset(left, bottom), Size(wide, 1.dp.toPx()))
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0.5f, 0f)
            }
            .shadow(lift, cornerShape(12.dp), clip = false)
    ) { CompositionLocalProvider(LocalReaderStripHeight provides stripHeight) { content() } }
}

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
                                modifier = Modifier.width(44.dp).aspectRatio(0.703f).clip(coverShape(6.dp)),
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
                                pluralStringResource(
                                    Res.plurals.series_books_count,
                                    series.booksCount,
                                    series.booksCount
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(onClick = {}) { Text(readLabel(current), maxLines = 1) }
                    }
                    Spacer(Modifier.height(10.dp))
                    val books = preview.books.ifEmpty { listOf(current) }
                    MiniatureBrowseRow(books, current.id, cardWidth)
                    Spacer(Modifier.height(10.dp))
                    BadgeExamples(preview)
                    Spacer(Modifier.height(10.dp))
                    // the reader strip gives up height (170dp down to 96dp) when the screen is short, so the whole
                    // preview still fits the pinning limit (see PinnedPreview)
                    ReaderPreview(
                        current,
                        readerFollowsTheme,
                        Modifier.weight(1f, fill = false).heightIn(min = READER_STRIP_MIN_HEIGHT, max = 170.dp),
                    )
                }
            }
        }
    }
}

/**
 * The cover row of the preview: Browse's grid at your card width, as many covers per row as fit this screen, shrunk
 * to the preview's width. The box keeps one height whatever the card width, so changing it never moves the rest of
 * the preview: wider cards mean fewer, bigger covers (cut off at the bottom like a grid that goes on), narrower
 * ones more and smaller.
 */
@Composable
private fun MiniatureBrowseRow(books: List<KomeliaBook>, currentId: KomgaBookId, cardWidth: Dp) {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val margin = LocalPageLayout.current.margin
    val gap = 15.dp
    // the width Browse's grid gets (the window less its page margins), and how GridCells.Adaptive fills it
    val gridWidth = with(density) { window.width.toDp() } - margin * 2
    val columns = ((gridWidth + gap) / (cardWidth + gap)).toInt().coerceAtLeast(1)
    val cell = (gridWidth - gap * (columns - 1)) / columns
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = (maxWidth / gridWidth).coerceAtMost(1f)
        // fixed height: one row of 250dp-wide covers (the middle of the slider), shrunk the same way, but no more
        // than a fifth of the window's height so short (landscape) screens keep room for the rest of the preview
        val windowHeight = with(density) { window.height.toDp() }
        val boxHeight = (250.dp / 0.703f * scale * 1.1f).coerceAtMost(windowHeight / 5)
        Box(Modifier.fillMaxWidth().height(boxHeight).clipToBounds()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(gap),
                modifier = Modifier
                    .layout { measurable, constraints ->
                        // laid out at full size, drawn shrunk from the top left corner; it reports no more than the
                        // box's size (a larger one would be centred, cutting off the top) and the box clips the rest
                        val placeable = measurable.measure(Constraints.fixedWidth(gridWidth.roundToPx()))
                        layout(
                            (placeable.width * scale).roundToInt().coerceAtMost(constraints.maxWidth),
                            (placeable.height * scale).roundToInt().coerceAtMost(constraints.maxHeight),
                        ) {
                            placeable.placeWithLayer(0, 0) {
                                scaleX = scale
                                scaleY = scale
                                transformOrigin = TransformOrigin(0f, 0f)
                            }
                        }
                    },
            ) {
                // two rows, the books repeated as needed, so small cards still fill the box like a real grid
                repeat(2) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        repeat(columns) { col ->
                            val book = books[(row * columns + col) % books.size]
                            val reading = book.id == currentId && row == 0 && col < books.size
                            BookImageCard(
                                book = book,
                                modifier = Modifier
                                    .width(cell)
                                    .then(
                                        if (reading) Modifier.border(
                                            3.dp, MaterialTheme.colorScheme.tertiary, CoverShape
                                        ) else Modifier
                                    ),
                            )
                        }
                    }
                }
            }
            // a soft edge where the grid is cut off
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(24.dp).background(
                    Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.surfaceContainerLow))
                )
            )
        }
        Text(
            pluralStringResource(Res.plurals.appearance_covers_per_row, columns, columns),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = boxHeight + 4.dp),
        )
    }
}

/**
 * One small cover per badge the app can show, whatever the previewed books happen to have, placed and drawn the
 * way the Badge position and Badges settings say.
 */
@Composable
private fun BadgeExamples(preview: ThemePreviewContent) {
    val covers = preview.books.ifEmpty { listOfNotNull(preview.current) }
    if (covers.isEmpty()) return
    data class Example(val label: StringResource, val badges: Map<BadgeKind, @Composable () -> Unit>)
    val examples = listOf(
        Example(
            Res.string.appearance_badge_example_downloaded,
            mapOf(
                BadgeKind.DOWNLOADED to { DownloadedBadge(outdated = false) },
                BadgeKind.READ to { QuickReadBadgeSample() },
            ),
        ),
        Example(
            Res.string.appearance_badge_example_outdated,
            mapOf(BadgeKind.DOWNLOADED to { DownloadedBadge(outdated = true) }),
        ),
        Example(
            Res.string.appearance_badge_example_series,
            mapOf(BadgeKind.DOWNLOADED to { DownloadedCountBadge(4) }, BadgeKind.COUNT to { UnreadCountBadge(3) }),
        ),
        Example(
            Res.string.appearance_badge_example_downloading,
            mapOf(
                BadgeKind.DOWNLOADED to { DownloadedCountBadge(2) },
                BadgeKind.DOWNLOADING to { DownloadingBadge(0.6f) },
                BadgeKind.COUNT to { UnreadCountBadge(12) },
            ),
        ),
        Example(
            Res.string.appearance_badge_example_waiting,
            mapOf(BadgeKind.DOWNLOADING to { DownloadingBadge(null) }),
        ),
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        examples.forEachIndexed { i, example ->
            Column(Modifier.width(96.dp)) {
                // fork: a card of its own under the cover, so a book without one doesn't leave the badges floating
                Box(
                    Modifier.fillMaxWidth().aspectRatio(0.703f).clip(coverShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, coverShape(8.dp))
                ) {
                    BookThumbnail(
                        covers[i % covers.size].id,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                    CoverBadges(example.badges)
                }
                Text(
                    stringResource(example.label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun ReaderPreview(
    book: KomeliaBook,
    readerFollowsTheme: Boolean,
    modifier: Modifier = Modifier.height(170.dp),
) {
    val pages = book.media.pagesCount.coerceAtLeast(1)
    val page = (book.readProgress?.page ?: 1).coerceIn(1, pages)
    val context = LocalPlatformContext.current
    // fork: the page is fetched from the server each time (nothing keeps it), so one asked for while its server was
    // down stayed black. A failed fetch is tried again while the preview is shown: after 5 s, then twice as long each
    // time, up to a minute. The image is started afresh for each try (key below): an identical request is taken as
    // "nothing changed" and never loaded again.
    var failures by remember(book.id, page) { mutableIntStateOf(0) }
    var attempt by remember(book.id, page) { mutableIntStateOf(0) }
    LaunchedEffect(failures) {
        if (failures == 0) return@LaunchedEffect
        // 5, 10, 20, 40, then 60 s (the shift stops at 4 so the number can't overflow)
        delay(minOf(PAGE_RETRY_FIRST * (1 shl (failures - 1).coerceAtMost(4)), PAGE_RETRY_LONGEST))
        attempt++
    }
    val request = remember(book.id, page) {
        ImageRequest.Builder(context)
            .data(BookPageThumbnailRequest(book.id, page))
            .memoryCacheKey("${book.id.value}-$page-thumb")
            .diskCacheKey("${book.id.value}-$page-thumb")
            .crossfade(true)
            .build()
    }
    val reportedHeight = LocalReaderStripHeight.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { reportedHeight?.intValue = it.height }
            .clip(cornerShape(8.dp))
            .background(LocalTheme.current.colors.readerBackground)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, cornerShape(8.dp)),
    ) {
        key(attempt) {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onError = { failures++ },
                onSuccess = { failures = 0 },
                modifier = Modifier.align(Alignment.TopCenter).fillMaxHeight().padding(top = 10.dp, bottom = 30.dp),
            )
        }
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
            Modifier.width(44.dp).aspectRatio(0.703f).clip(coverShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Box(Modifier.fillMaxWidth(0.6f).height(12.dp).clip(CircleShape).background(
                MaterialTheme.colorScheme.surfaceVariant
            ))
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth(0.3f).height(10.dp).clip(CircleShape).background(
                MaterialTheme.colorScheme.surfaceVariant
            ))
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
            val scheme = MaterialTheme.colorScheme
            val chips = listOf(
                Triple(Res.string.appearance_status_warning, colors.warning, colors.onWarning),
                Triple(Res.string.appearance_status_error, scheme.error, scheme.onError),
                Triple(Res.string.appearance_status_success, colors.success, colors.onSuccess),
            )
            SteadyRow(
                chips.map { (label, background, foreground) ->
                    SteadyItem { StatusChip(stringResource(label), background, foreground) }
                },
                gap = 6.dp,
            )
            Text(
                stringResource(Res.string.appearance_status_colours_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun CornersPick(title: String?, selected: CornerStyle, onPick: (CornerStyle) -> Unit) {
    StylePick(
        title,
        CornerStyle.entries.map { style ->
            SteadyItem {
                FilterChip(
                    selected = selected == style,
                    onClick = { onPick(style) },
                    leadingIcon = {
                        // a corner drawn the way this style rounds it
                        Box(
                            Modifier.size(14.dp).border(
                                1.5.dp, LocalContentColor.current,
                                RoundedCornerShape(topStart = 5.dp * style.factor),
                            )
                        )
                    },
                    label = { ChipText(stringResource(cornersLabel(style))) },
                    modifier = Modifier.cursorForHand(),
                )
            }
        },
    )
}

/**
 * A style setting: its name, then the options as chips. No extra room between rows: each chip already has 8 dp of touch
 * room above and below.
 */
@Composable
internal fun StylePick(title: String?, options: List<SteadyItem>, perNarrowRow: Int = 3) {
    Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 6.dp)) {
        if (title != null) Text(title)
        SteadyRow(options, gap = 6.dp, rowGap = 0.dp, splitBelow = CARD_ROW, perNarrowRow = perNarrowRow)
    }
}

@Composable
private fun StatusChip(text: String, background: Color, foreground: Color) {
    Text(
        text,
        color = foreground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.clip(cornerShape(6.dp)).background(background).padding(horizontal = 8.dp, vertical = 4.dp),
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
        shape = cornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) { Column(content = content) }
}

@Composable
internal fun RowDivider() = HorizontalDivider(
    color = MaterialTheme.colorScheme.outlineVariant,
    modifier = Modifier.padding(horizontal = 14.dp),
)

@Composable
private fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    description: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }.cursorForHand()
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title)
            if (description != null) Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** System / Light / Dark / Black as one four-way switch. */
@Composable
private fun <T> SegmentedSwitch(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onChange: (T) -> Unit,
    topPadding: Dp = 12.dp,
) {
    val current = selected
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = topPadding, bottom = 12.dp)
            .clip(pillShape()).background(MaterialTheme.colorScheme.surfaceVariant).padding(3.dp),
    ) {
        options.forEach { option ->
            val selected = current == option
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.weight(1f).clip(pillShape())
                    .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .selectable(selected = selected, role = Role.RadioButton) { onChange(option) }
                    .cursorForHand()
                    .padding(vertical = 9.dp),
            ) {
                Text(
                    label(option),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

/** A setting's name with the current pick beside it in small type, and optionally a switch at the end. */
@Composable
private fun PickHeader(
    title: String,
    value: String?,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick).cursorForHand() else Modifier)
            .padding(start = 14.dp, end = 14.dp, top = if (trailing == null) 12.dp
                else 6.dp, bottom = if (trailing == null) 8.dp else 6.dp),
    ) {
        Text(title)
        if (value != null) Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp),
        )
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Swatches(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
    ) { content() }
}

/** A round colour to pick; [colour] null draws the rainbow that stands for a colour of your own. */
@Composable
private fun Swatch(colour: Color?, selected: Boolean, label: String, onClick: () -> Unit) {
    val fill = remember(colour) {
        if (colour != null) SolidColor(colour) else Brush.sweepGradient((0..12).map { hueColour(it * 30f) })
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(42.dp)
            .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .cursorForHand()
            .semantics { contentDescription = label },
    ) {
        Box(
            Modifier.size(if (selected) 30.dp else 34.dp).clip(CircleShape).background(fill)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
        )
    }
}

@Composable
private fun BackRow(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.cursorForHand()) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.button_back))
        }
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

private fun cornersLabel(style: CornerStyle): StringResource = when (style) {
    CornerStyle.SQUARE -> Res.string.appearance_corners_square
    CornerStyle.SOFT -> Res.string.appearance_corners_soft
    CornerStyle.ROUND -> Res.string.appearance_corners_round
    CornerStyle.EXTRA -> Res.string.appearance_corners_extra
}

private fun strengthLabel(strength: PaletteStrength): StringResource = when (strength) {
    PaletteStrength.SUBTLE -> Res.string.appearance_palette_strength_subtle
    PaletteStrength.STRONGER -> Res.string.appearance_palette_strength_stronger
    PaletteStrength.STRONGEST -> Res.string.appearance_palette_strength_strongest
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

/**
 * Appearance > Style > Badge options: Split / All on the left / All on the right, "Count shows total books", then the
 * badges as one list to
 * drag (handle on the left, as in Customize Home), each with its own Solid / See-through / Off. One corner: the list
 * is the stack, top first. Split: the list alternates left, right, left, right. Split and one corner each keep
 * their own order.
 */
@Composable
private fun BadgeSettings(
    theme: ThemeSettings,
    onThemeChange: (ThemeSettings) -> Unit,
    switches: AppearanceSwitches,
) {
    val split = theme.badgePosition == BadgePosition.SPLIT
    // the same three-way switch as Theme and Palette strength
    PickHeader(stringResource(Res.string.appearance_badge_options), null)
    SegmentedSwitch(
        options = listOf(BadgePosition.SPLIT, BadgePosition.LEFT, BadgePosition.RIGHT),
        selected = theme.badgePosition,
        label = { position ->
            stringResource(
                when (position) {
                    BadgePosition.SPLIT -> Res.string.appearance_badge_position_split
                    BadgePosition.LEFT -> Res.string.appearance_badge_position_left
                    BadgePosition.RIGHT -> Res.string.appearance_badge_position_right
                }
            )
        },
        onChange = { onThemeChange(theme.copy(badgePosition = it)) },
        topPadding = 0.dp,
    )
    SwitchRow(
        title = stringResource(Res.string.appearance_series_count_total),
        description = stringResource(Res.string.appearance_series_count_total_desc),
        checked = switches.seriesCountTotal,
        onCheckedChange = switches.onSeriesCountTotalChange,
    )
    RowDivider()
    Text(
        stringResource(if (split) Res.string.appearance_badge_hint_split else Res.string.appearance_badge_hint_side),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 14.dp).padding(top = 8.dp, bottom = 4.dp),
    )
    // a short list with its own fixed height inside the page, so the reorder library's lazy list can report each
    // move while the finger is still down: every move is saved at once, so "where it lands" and the preview follow
    // the drag instead of jumping on release
    val order = theme.badgeOrder
    val save: (List<BadgeKind>) -> Unit = { moved ->
        onThemeChange(if (split) theme.copy(badgeOrderSplit = moved) else theme.copy(badgeOrderSide = moved))
    }
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        save(order.toMutableList().apply { add(to.index, removeAt(from.index)) })
    }
    LazyColumn(
        state = listState,
        userScrollEnabled = false,
        // fork (10 Dec): the page's 14 dp edges (8 dp put the buttons past the edge every other control ends on);
        // the handle has 4 dp of padding of its own, so its icon starts on the line too
        modifier = Modifier.fillMaxWidth().height(BADGE_ROW_HEIGHT * order.size).padding(start = 10.dp, end = 14.dp),
    ) {
        itemsIndexed(order, key = { _, kind -> kind }) { index, kind ->
            ReorderableItem(reorderState, key = kind) { isDragging ->
                Surface(
                    color = if (isDragging) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
                    shape = cornerShape(12.dp),
                ) {
                    BadgeRow(
                        kind = kind,
                        where = badgeWhere(theme.badgePosition, index),
                        look = theme.badgeLook(kind),
                        onLook = { look -> onThemeChange(theme.copy(badgeLooks = theme.badgeLooks + (kind to look))) },
                        handle = Modifier.draggableHandle(),
                    )
                }
            }
        }
    }
}

/** Each badge row's height: fixed, so the badge list can have a fixed height inside the scrolling page. */
private val BADGE_ROW_HEIGHT = 64.dp

@Composable
private fun badgeWhere(position: BadgePosition, index: Int): String {
    val left = when (position) {
        BadgePosition.SPLIT -> index % 2 == 0
        BadgePosition.LEFT -> true
        BadgePosition.RIGHT -> false
    }
    val place = if (position == BadgePosition.SPLIT) index / 2 else index
    val places = listOf(
        Res.string.appearance_badge_place_1, Res.string.appearance_badge_place_2,
        Res.string.appearance_badge_place_3, Res.string.appearance_badge_place_4,
    )
    return stringResource(
        Res.string.appearance_badge_where,
        stringResource(if (left) Res.string.appearance_badge_left else Res.string.appearance_badge_right),
        stringResource(places[place.coerceIn(0, places.lastIndex)]),
    )
}

@Composable
private fun BadgeRow(
    kind: BadgeKind,
    where: String,
    look: BadgeLook,
    onLook: (BadgeLook) -> Unit,
    handle: Modifier,
) {
    val name = stringResource(
        when (kind) {
            BadgeKind.READ -> Res.string.appearance_badge_read
            BadgeKind.COUNT -> Res.string.appearance_badge_count
            BadgeKind.DOWNLOADED -> Res.string.appearance_badge_downloaded
            BadgeKind.DOWNLOADING -> Res.string.appearance_badge_downloading
        }
    )
    val looks = listOf(
        Triple(BadgeLook.SOLID, Res.string.appearance_badges_solid, Icons.Filled.Circle),
        Triple(BadgeLook.SEE_THROUGH, Res.string.appearance_badges_see_through, Icons.Filled.Contrast),
        Triple(BadgeLook.OFF, Res.string.appearance_badges_off, Icons.Filled.VisibilityOff),
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().height(BADGE_ROW_HEIGHT),
    ) {
        Icon(
            Icons.Filled.DragHandle,
            contentDescription = stringResource(Res.string.appearance_badge_reorder, name),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = handle.cursorForMove().padding(4.dp).size(24.dp),
        )
        Box(
            contentAlignment = Alignment.Center,
            // fork (10 Dec): 36 dp (the badges are about 28): with the page's edges, 44 wrapped "Right, 2nd from the
            // top" onto three lines on a phone
            modifier = Modifier.width(36.dp).alpha(
                when (look) {
                    BadgeLook.SOLID -> 1f
                    BadgeLook.SEE_THROUGH -> 0.7f
                    BadgeLook.OFF -> 0.3f
                }
            ),
        ) { BadgeSample(kind) }
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Text(
                where,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // one three-way button (Solid / See-through / Off) instead of three chips, so a row stays one line
        SingleChoiceSegmentedButtonRow {
            looks.forEachIndexed { index, (option, label, icon) ->
                SegmentedButton(
                    selected = look == option,
                    onClick = { onLook(option) },
                    shape = SegmentedButtonDefaults.itemShape(index, looks.size),
                    icon = {},
                    modifier = Modifier.width(48.dp).cursorForHand(),
                ) {
                    Icon(icon, contentDescription = stringResource(label), modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

/** The badge itself, as it looks on a cover. */
@Composable
private fun BadgeSample(kind: BadgeKind) = when (kind) {
    BadgeKind.READ -> QuickReadBadgeSample()
    BadgeKind.COUNT -> UnreadCountBadge(3)
    // fork: the numbered one series show: with the plain book one only, it was taken for a second Count badge
    BadgeKind.DOWNLOADED -> DownloadedCountBadge(2)
    BadgeKind.DOWNLOADING -> DownloadingBadge(0.6f)
}

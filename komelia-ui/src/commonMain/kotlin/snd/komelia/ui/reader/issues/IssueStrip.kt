// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.issues

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.issue_strip_described
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.issue_strip_failed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.issue_strip_number
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.issue_strip_number_in
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.issue_strip_open
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.issue_strip_slider
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_page_retry
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.common.cards.cardAccent
import snd.komelia.ui.common.components.AppSliderDefaults
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.common.images.BookThumbnail
import snd.komelia.ui.platform.cursorForHand
import snd.komga.client.book.KomgaBookId
import kotlin.math.roundToInt

private val SMALL_COVER = 38.dp
private const val COVER_SHAPE = 1.5f // as high as this many times its width
private const val MANY = 40 // more than this: a slider under the covers
private const val GROWS_IN_MS = 200
private const val SHRINKS_AFTER_MS = 5000L

/** What the strip shows: [issues] in order, [current] being read. */
class IssueStripContent(
    val issues: List<KomeliaBook>,
    val current: KomgaBookId,
    /** The page this reader was turned to in an issue; null: it wasn't opened here. */
    val turnedTo: (KomgaBookId) -> Int? = { null },
    /** From several series (a read list): the numbers alone don't tell them apart. */
    val isMixed: Boolean = issues.distinctBy { it.seriesId }.size > 1,
)

/**
 * fork (25 Dec, 1.1): the covers of the issues before and after the one that is read, to jump to. See
 * [IssueStripState] for how it is used. [grownCover]: the width of a cover once it has grown, when [roomFor] (the
 * height there is for the strip) allows it.
 */
@Composable
fun IssueStrip(
    content: IssueStripContent,
    state: IssueStripState,
    isRightToLeft: Boolean,
    onOpen: (KomeliaBook) -> Unit,
    grownCover: Dp,
    roomFor: Dp,
    modifier: Modifier = Modifier,
) {
    val issues = content.issues
    remember(issues, content.current) {
        state.issues = issues.map { it.id }
        state.current = content.current
        state.onOpen = { id -> issues.firstOrNull { it.id == id }?.let(onOpen) }
    }
    val measures = stripMeasures(grownCover, roomFor, hasSlider = issues.size > MANY)
    val growth by animateFloatAsState(if (state.isGrown) 1f else 0f, tween(GROWS_IN_MS))
    val cover = lerp(SMALL_COVER, measures.grownCover, growth)
    ShrinkWhenLeftAlone(state)

    val wasDirection = LocalLayoutDirection.current
    val direction = if (isRightToLeft) LayoutDirection.Rtl else LayoutDirection.Ltr
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shadowElevation = lerp(0.dp, 8.dp, growth),
        modifier = modifier.fillMaxWidth().height(lerp(measures.smallHeight, measures.grownHeight, growth)),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
            val padding = ((maxWidth - cover) / 2).coerceAtLeast(0.dp)
            HoldCovers(state, content, cover, padding, isGrowing = growth != if (state.isGrown) 1f else 0f)
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                Column(Modifier.wrapContentHeight(Alignment.Top, unbounded = true)) {
                    LazyRow(
                        state = state.list,
                        contentPadding = PaddingValues(horizontal = padding, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(lerp(7.dp, 12.dp, growth)),
                        modifier = Modifier.stripTouches(state, isRightToLeft),
                    ) {
                        itemsIndexed(issues, key = { _, book -> book.id.value }) { _, book ->
                            CompositionLocalProvider(LocalLayoutDirection provides wasDirection) {
                                Issue(book, content, state, cover, measures.grownCover, growth)
                            }
                        }
                    }
                    if (issues.size > MANY && growth > 0f) AlongTheIssues(issues, state)
                }
            }
            HorizontalDivider(Modifier.align(Alignment.BottomStart), color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

private class StripMeasures(val grownCover: Dp, val smallHeight: Dp, val grownHeight: Dp)

@Composable
private fun stripMeasures(grownCover: Dp, roomFor: Dp, hasSlider: Boolean): StripMeasures {
    // the texts under the covers grow with the device's text size
    val texts = with(LocalDensity.current) { (NUMBER_LINE + STATE_LINE).sp.toDp() } + 6.dp
    val around = 20.dp + if (hasSlider) SLIDER_HEIGHT else 0.dp
    val cover = grownCover.coerceAtMost((roomFor - texts - around) / COVER_SHAPE).coerceAtLeast(64.dp)
    return StripMeasures(cover, SMALL_COVER * COVER_SHAPE + 13.dp, cover * COVER_SHAPE + texts + around)
}

private const val NUMBER_LINE = 20
private const val STATE_LINE = 17
private val SLIDER_HEIGHT = 42.dp

/** Five seconds without a touch, and it is small again; longer for who needs more time (the device's own setting). */
@Composable
private fun ShrinkWhenLeftAlone(state: IssueStripState) {
    val accessibility = LocalAccessibilityManager.current
    val isScrolled = state.list.isScrollInProgress
    LaunchedEffect(state.isGrown, state.isTouched, isScrolled, state.picked, state.touches) {
        if (!state.isGrown || state.isTouched || isScrolled) return@LaunchedEffect
        delay(
            accessibility?.calculateRecommendedTimeoutMillis(
                originalTimeoutMillis = SHRINKS_AFTER_MS, containsIcons = true, containsText = true,
                containsControls = true,
            ) ?: SHRINKS_AFTER_MS
        )
        state.shrink()
    }
}

/** Keeps the cover that is held where it is while they grow or shrink, and the current one in the middle at first. */
@Composable
private fun HoldCovers(
    state: IssueStripState,
    content: IssueStripContent,
    cover: Dp,
    padding: Dp,
    isGrowing: Boolean,
) {
    val density = LocalDensity.current
    var placedFor by remember { mutableStateOf<List<KomeliaBook>?>(null) }
    SideEffect {
        // the whole list has come in place of the neighbours known at first
        if (placedFor !== content.issues && !state.isGrown) {
            placedFor = content.issues
            val current = content.issues.indexOfFirst { it.id == content.current }.coerceAtLeast(0)
            state.list.requestScrollToItem(current)
            return@SideEffect
        }
        val held = state.held ?: return@SideEffect
        val start = held.at - held.part * with(density) { cover.toPx() }
        state.list.requestScrollToItem(held.index, (with(density) { padding.toPx() } - start).roundToInt())
        if (!isGrowing) state.held = null
    }
}

@Composable
private fun Issue(
    book: KomeliaBook,
    content: IssueStripContent,
    state: IssueStripState,
    cover: Dp,
    grownCover: Dp,
    growth: Float,
) {
    val turnedTo = content.turnedTo(book.id)
    val place = placeIn(book, content.current, turnedTo)
    val number = if (content.isMixed) stringResource(
        Res.string.issue_strip_number_in, book.metadata.number, book.seriesTitle
    ) else stringResource(Res.string.issue_strip_number, book.metadata.number)
    val placeWords = textFor(place).let { stringResource(it.text, *it.args) }
    val description = stringResource(Res.string.issue_strip_described, number, placeWords)
    val isPicked = state.picked == book.id

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(cover)
            .clickable(interactionSource = null, indication = null) { state.onCoverClick(book.id) }
            .cursorForHand()
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                selected = book.id == content.current
                onClick { state.onCoverClick(book.id); true }
            }
    ) {
        Cover(book, place, partRead(book, turnedTo), isPicked, cover, grownCover, growth)
        if (growth > 0f) {
            Text(
                number,
                style = MaterialTheme.typography.titleSmall.copy(lineHeight = NUMBER_LINE.sp),
                autoSize = upTo(15.sp),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(top = 6.dp).graphicsLayer { alpha = growth },
            )
            Text(
                placeWords,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = STATE_LINE.sp),
                autoSize = upTo(13.sp),
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.graphicsLayer { alpha = growth },
            )
        }
    }
}

/**
 * Smaller where it wouldn't fit under, or on, the cover: a long number, large text. For texts that don't end in "…":
 * on a computer those never count as too long.
 */
private fun upTo(size: TextUnit) = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = size, stepSize = 0.5.sp)

@Composable
private fun Cover(
    book: KomeliaBook,
    place: IssuePlace,
    partRead: Float,
    isPicked: Boolean,
    cover: Dp,
    grownCover: Dp,
    growth: Float,
) {
    val frame = when {
        isPicked -> cardAccent() to 3.5.dp
        place == IssuePlace.Now -> MaterialTheme.colorScheme.primary to 2.5.dp
        else -> null
    }
    val veil = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1 / COVER_SHAPE)
            .drawWithContent {
                drawContent()
                frame?.let { (color, width) -> drawFrame(color, width) }
            }
            .clip(COVER_CORNERS)
            .background(MaterialTheme.colorScheme.outlineVariant),
        contentAlignment = Alignment.Center,
    ) {
        BookThumbnail(book.id, Modifier.fillMaxSize(), ContentScale.Crop)
        // the small picture stays under it until the large one is there
        if (growth > 0f) BookThumbnail(
            book.id,
            Modifier.requiredSize(grownCover, grownCover * COVER_SHAPE).graphicsLayer {
                scaleX = cover / grownCover
                scaleY = cover / grownCover
            },
            ContentScale.Crop,
        )
        if (place == IssuePlace.Read) Box(Modifier.fillMaxSize().background(veil))
        if (place != IssuePlace.Read && (partRead > 0f || place == IssuePlace.Now)) Box(
            Modifier.fillMaxSize(), contentAlignment = Alignment.BottomStart
        ) {
            Box(
                Modifier.fillMaxWidth(partRead.coerceIn(0.02f, 1f)).height(lerp(3.dp, 6.dp, growth))
                    .background(cardAccent())
            )
        }
        if (growth > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = growth }) {
            if (book.downloaded) Mark(Icons.Default.Download, Color.Black.copy(alpha = 0.75f), Alignment.TopStart)
            if (place == IssuePlace.Read) Mark(Icons.Default.Check, MaterialTheme.colorScheme.primary, Alignment.TopEnd)
            if (isPicked) OpenButton(book.metadata.number)
        }
    }
}

private val COVER_CORNERS = RoundedCornerShape(5.dp)

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFrame(color: Color, width: Dp) {
    val line = width.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(-line / 2, -line / 2),
        size = Size(size.width + line, size.height + line),
        cornerRadius = CornerRadius(5.dp.toPx() + line / 2),
        style = Stroke(line),
    )
}

@Composable
private fun BoxScope.Mark(icon: androidx.compose.ui.graphics.vector.ImageVector, background: Color, at: Alignment) {
    Icon(
        icon,
        contentDescription = null,
        tint = Color.White,
        modifier = Modifier.align(at).padding(5.dp).size(24.dp).background(background, CircleShape).padding(4.dp),
    )
}

/** Looks like a button; the whole cover is one. */
@Composable
private fun BoxScope.OpenButton(number: String) {
    Text(
        stringResource(Res.string.issue_strip_open, number),
        color = MaterialTheme.colorScheme.onPrimary,
        style = MaterialTheme.typography.labelLarge,
        autoSize = upTo(15.sp),
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(horizontal = 6.dp, vertical = 8.dp)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primary, CircleShape)
            .padding(horizontal = 6.dp, vertical = 9.dp),
    )
}

/** For a long series: from one end to the other without swiping. */
@Composable
private fun AlongTheIssues(issues: List<KomeliaBook>, state: IssueStripState) {
    val middle by remember(state) { derivedStateOf { state.middle } }
    val label = stringResource(Res.string.issue_strip_slider)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().height(SLIDER_HEIGHT).padding(horizontal = 18.dp),
    ) {
        Text(
            stringResource(Res.string.issue_strip_number, issues.getOrNull(middle)?.metadata?.number.orEmpty()),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 44.dp),
        )
        Slider(
            value = middle.toFloat(),
            onValueChange = { state.slideTo(it.roundToInt()) },
            valueRange = 0f..issues.lastIndex.toFloat(),
            colors = AppSliderDefaults.colors(),
            modifier = Modifier.weight(1f).semantics { contentDescription = label },
        )
    }
}

/** In place of the covers: they couldn't be asked for. */
@Composable
fun IssueStripFailed(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            Text(
                stringResource(Res.string.issue_strip_failed),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetry, modifier = Modifier.cursorForHand()) {
                Text(stringResource(Res.string.reader_page_retry))
            }
        }
    }
}

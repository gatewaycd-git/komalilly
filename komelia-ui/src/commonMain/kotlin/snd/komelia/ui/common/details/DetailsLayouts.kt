// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.details

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_back_to_series
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import snd.komelia.ui.LocalWindowWidth
import snd.komelia.ui.platform.WindowSizeClass.COMPACT
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_about
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_genres_tags
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_links_file
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_other_titles
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_people
import org.jetbrains.compose.resources.stringResource
import snd.komelia.settings.model.DetailsLayout
import snd.komelia.ui.common.looks.LibrarySource
import snd.komelia.ui.common.looks.LibrarySourcePills
import snd.komelia.ui.common.looks.SourceTaps
import snd.komelia.ui.common.looks.sourceGroups
import snd.komelia.ui.library.SeriesScreenFilter
import snd.komga.client.library.KomgaLibraryId
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_tag_device
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.theme.cornerShape

/** The details layout picked in Settings > Appearance; provided by MainView from the theme settings. */
val LocalDetailsLayout = staticCompositionLocalOf { DetailsLayout.SWIPE_ROWS }

/** Tile sizes: phones get them about a fifth smaller, so three and a half fit across. */
private class TileSizes(val fact: Dp, val factHeight: Dp, val icon: Dp, val person: Dp, val personHeight: Dp,
    val initials: Int, val chipHeight: Dp, val link: Dp)

private val tabletTiles = TileSizes(84.dp, 96.dp, 22.dp, 116.dp, 118.dp, 44, 72.dp, 104.dp)
private val phoneTiles = TileSizes(72.dp, 80.dp, 18.dp, 100.dp, 104.dp, 36, 60.dp, 88.dp)

@Composable
private fun tileSizes() = if (LocalWindowWidth.current == COMPACT) phoneTiles else tabletTiles

/** How far the fact tiles reach up over the coloured band ([DetailsLayout.BAND]). */
private val BandOverlap = 36.dp

/**
 * Where it comes from, under the name: its server or folder and library as coloured pills (a tap opens the library),
 * then [trailing] (a book's way back to its series). The pills are left out with [DetailsLayout.BAND], whose band
 * says it instead.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailsSourceTag(
    source: LibrarySource,
    libraryId: KomgaLibraryId,
    onLibraryClick: () -> Unit,
    onFilterClick: (SeriesScreenFilter) -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    val pills = LocalDetailsLayout.current != DetailsLayout.BAND
    if (!pills && trailing == null) return
    // the library pill opens the library; "This device" and the server or folder pill open Browse on all libraries,
    // filtered to theirs
    val groups = sourceGroups(libraryId)
    val deviceName = stringResource(Res.string.accounts_tag_device)
    val taps = SourceTaps(
        device = { onFilterClick(SeriesScreenFilter(libraries = groups.device, librariesName = deviceName)) },
        owner = { onFilterClick(SeriesScreenFilter(libraries = groups.owner, librariesName = source.ownerName)) },
        library = onLibraryClick,
    )
    // phones: smaller pills; beside the cover there's room for a second line, so they wrap (never cut off)
    val phone = LocalWindowWidth.current == COMPACT
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (pills) LibrarySourcePills(source, taps = taps, compact = phone)
        trailing?.invoke()
    }
}

/**
 * A book's way back to its series: a pill like the library pills before it (a ring in the colour of where it comes
 * from), with the series icon and the series' name.
 */
@Composable
fun SeriesBackButton(seriesTitle: String, source: LibrarySource, onClick: () -> Unit) {
    val phone = LocalWindowWidth.current == COMPACT
    val label = stringResource(Res.string.details_back_to_series, seriesTitle)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.5.dp, source.colour, CircleShape)
            .clickable(onClick = onClick).cursorForHand()
            .semantics { contentDescription = label }
            .then(
                if (phone) Modifier.padding(start = 6.dp, end = 10.dp, top = 3.dp, bottom = 3.dp)
                else Modifier.padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 4.dp)
            ),
    ) {
        Icon(
            Icons.AutoMirrored.Outlined.LibraryBooks, null,
            tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(if (phone) 12.dp else 14.dp),
        )
        Text(
            seriesTitle,
            style = if (phone) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * The top of the page ([header]: cover, title, buttons). With [DetailsLayout.BAND] it sits on a band in the colour of
 * where it comes from, its name at the top, and the fact tiles overlap the band's lower edge; otherwise as it is.
 */
@Composable
fun DetailsHeader(
    source: LibrarySource,
    onSourceClick: () -> Unit,
    details: Details,
    header: @Composable () -> Unit,
) {
    if (LocalDetailsLayout.current != DetailsLayout.BAND) {
        header()
        return
    }
    val band = lerp(MaterialTheme.colorScheme.surface, source.colour, 0.45f)
    val hasFacts = details.facts.isNotEmpty()
    Layout(
        content = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().background(band, cornerShape(16.dp)).padding(
                    start = 16.dp, end = 16.dp, top = 12.dp,
                    bottom = if (hasFacts) 16.dp + BandOverlap else 16.dp,
                ),
            ) {
                BandSourceName(source, onSourceClick)
                header()
            }
            if (hasFacts) FactTilesRow(details.facts, raised = true, Modifier.padding(horizontal = 8.dp))
        },
    ) { measurables, constraints ->
        val bandPlaceable = measurables[0].measure(constraints.copy(minHeight = 0))
        val factsPlaceable = measurables.getOrNull(1)?.measure(constraints.copy(minHeight = 0))
        val factsTop = bandPlaceable.height - BandOverlap.roundToPx()
        val height = if (factsPlaceable == null) bandPlaceable.height else factsTop + factsPlaceable.height
        layout(constraints.maxWidth, height) {
            bandPlaceable.place(0, 0)
            factsPlaceable?.place(0, factsTop)
        }
    }
}

/** The band's "SERVER › LIBRARY" line; a tap opens the library. */
@Composable
private fun BandSourceName(source: LibrarySource, onClick: () -> Unit) {
    val name = listOfNotNull(source.ownerName, source.libraryName).joinToString(" › ").uppercase()
    Text(
        name,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.clip(CircleShape).clickable(onClick = onClick).cursorForHand()
            .padding(vertical = 4.dp),
    )
}

/** The rest of the details, below the top of the page, in the layout picked in Settings > Appearance. */
@Composable
fun DetailsBody(details: Details, modifier: Modifier = Modifier) {
    val layout = LocalDetailsLayout.current
    Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = modifier.fillMaxWidth()) {
        when (layout) {
            DetailsLayout.PILLS -> PillsBody(details)
            DetailsLayout.SWIPE_ROWS -> SwipeRowsBody(details)
            DetailsLayout.BAND -> BandBody(details)
        }
        OtherTitles(details.otherTitles)
    }
}

// ------------------------------------------------------------------------------------------------ the three bodies

/** Slim: facts and people as one-line pills in rows you swipe, then progress, genres and tags, and a list. */
@Composable
private fun PillsBody(details: Details) {
    if (details.facts.isNotEmpty()) SwipeRow { details.facts.forEach { FactPill(it) } }
    if (details.people.isNotEmpty()) SwipeRow { details.people.forEach { PersonPill(it) } }
    details.progress?.let { ProgressLine(it) }
    ChipsFlow(details.chips)
    LinksList(details.links)
}

/** Every group a swipe row of tiles, each under a small heading. */
@Composable
private fun SwipeRowsBody(details: Details) {
    details.progress?.let { ProgressLine(it) }
    if (details.facts.isNotEmpty()) Headed(stringResource(Res.string.details_about)) {
        FactTilesRow(details.facts, raised = false)
    }
    if (details.people.isNotEmpty()) Headed(stringResource(Res.string.details_people)) {
        SwipeRow { details.people.forEach { PersonTile(it) } }
    }
    if (details.chips.isNotEmpty()) Headed(stringResource(Res.string.details_genres_tags)) {
        SwipeRow { details.chips.forEach { ChipTile(it) } }
    }
    if (details.links.isNotEmpty()) Headed(stringResource(Res.string.details_links_file)) {
        SwipeRow { details.links.forEach { LinkTile(it) } }
    }
}

/** The facts are on the band (see [DetailsHeader]); then progress, people, genres and tags, and a list. */
@Composable
private fun BandBody(details: Details) {
    details.progress?.let { ProgressLine(it) }
    if (details.people.isNotEmpty()) Headed(stringResource(Res.string.details_people)) {
        SwipeRow { details.people.forEach { PersonTile(it) } }
    }
    if (details.chips.isNotEmpty()) Headed(stringResource(Res.string.details_genres_tags)) {
        ChipsFlow(details.chips)
    }
    LinksList(details.links)
}

// ------------------------------------------------------------------------------------------------ the pieces

@Composable
private fun Headed(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        content()
    }
}

/** A row wider than the screen scrolls sideways. */
@Composable
private fun SwipeRow(content: @Composable () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        // as tall as its tallest tile (a two-line name), every tile that tall
        modifier = Modifier.height(IntrinsicSize.Max).horizontalScroll(rememberScrollState()),
    ) { content() }
}

@Composable
private fun FactTilesRow(facts: List<DetailFact>, raised: Boolean, modifier: Modifier = Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.height(IntrinsicSize.Max).horizontalScroll(rememberScrollState()),
    ) { facts.forEach { FactTile(it, raised) } }
}

/** A tile's background, border and tap; [raised] tiles (over the band) get a shadow so they stand off it. */
@Composable
private fun Tile(
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    colour: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    border: Color = MaterialTheme.colorScheme.outlineVariant,
    raised: Boolean = false,
    content: @Composable () -> Unit,
) {
    val shape = cornerShape(14.dp)
    val tap = if (onClick != null) Modifier.clickable(onClick = onClick).cursorForHand() else Modifier
    Surface(
        shape = shape,
        color = colour,
        border = BorderStroke(1.dp, border),
        shadowElevation = if (raised) 2.dp else 0.dp,
        modifier = modifier.clip(shape).then(tap),
    ) { content() }
}

@Composable
private fun FactTile(fact: DetailFact, raised: Boolean) {
    val sizes = tileSizes()
    val colours = MaterialTheme.colorScheme
    Tile(
        onClick = fact.onClick,
        colour = if (fact.warning) colours.errorContainer else colours.surfaceContainerLow,
        raised = raised,
        modifier = Modifier.widthIn(min = sizes.fact, max = 160.dp).heightIn(min = sizes.factHeight).fillMaxHeight(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            modifier = Modifier.fillMaxHeight().padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            val tint = if (fact.warning) colours.onErrorContainer else colours.primary
            Icon(fact.icon, null, tint = tint, modifier = Modifier.size(sizes.icon))
            Text(
                fact.value,
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (fact.label.isNotBlank()) Text(
                fact.label,
                style = MaterialTheme.typography.labelSmall,
                color = colours.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FactPill(fact: DetailFact) {
    val colours = MaterialTheme.colorScheme
    Tile(
        onClick = fact.onClick,
        colour = if (fact.warning) colours.errorContainer else colours.surfaceContainerLow,
        modifier = Modifier.heightIn(min = 40.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(start = 10.dp, end = 14.dp, top = 9.dp, bottom = 9.dp),
        ) {
            val tint = if (fact.warning) colours.onErrorContainer else colours.primary
            Icon(fact.icon, null, tint = tint, modifier = Modifier.size(18.dp))
            Text(fact.value, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            if (fact.label.isNotBlank()) Text(
                fact.label,
                style = MaterialTheme.typography.labelMedium,
                color = colours.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun Initials(name: String, size: Int) {
    val initials = name.split(' ', '.', '-').filter { it.isNotBlank() }.take(2)
        .joinToString("") { it.first().uppercase() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Text(
            initials,
            style = if (size >= 40) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

@Composable
private fun PersonTile(person: DetailPerson) {
    val sizes = tileSizes()
    Tile(
        onClick = person.onClick,
        modifier = Modifier.width(sizes.person).heightIn(min = sizes.personHeight).fillMaxHeight(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            modifier = Modifier.fillMaxHeight().padding(8.dp),
        ) {
            Initials(person.name, size = sizes.initials)
            Text(
                person.name,
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                person.roles.joinToString(", "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PersonPill(person: DetailPerson) {
    Tile(onClick = person.onClick, modifier = Modifier.heightIn(min = 44.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        ) {
            Initials(person.name, size = 32)
            Text(person.name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Text(
                person.roles.joinToString(", "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** A genre filled, a tag outlined. */
@Composable
private fun DetailChipLabel(chip: DetailChip) {
    val colours = MaterialTheme.colorScheme
    val shape = cornerShape(16.dp)
    val look = if (chip.genre) Modifier.background(colours.secondaryContainer, shape)
    else Modifier.border(1.dp, colours.outline, shape)
    Text(
        chip.name,
        style = MaterialTheme.typography.labelLarge,
        color = if (chip.genre) colours.onSecondaryContainer else colours.onSurface,
        modifier = Modifier.clip(shape).then(look).clickable(onClick = chip.onClick).cursorForHand()
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipsFlow(chips: List<DetailChip>) {
    if (chips.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        chips.forEach { DetailChipLabel(it) }
    }
}

@Composable
private fun ChipTile(chip: DetailChip) {
    val sizes = tileSizes()
    val colours = MaterialTheme.colorScheme
    Tile(
        onClick = chip.onClick,
        colour = if (chip.genre) colours.secondaryContainer else colours.surfaceContainerLow,
        border = if (chip.genre) colours.secondaryContainer else colours.outline,
        modifier = Modifier.widthIn(min = sizes.fact, max = 180.dp).heightIn(min = sizes.chipHeight).fillMaxHeight(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            modifier = Modifier.fillMaxHeight().padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(
                chip.name,
                style = MaterialTheme.typography.titleSmall,
                color = if (chip.genre) colours.onSecondaryContainer else colours.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LinkTile(link: DetailLink) {
    val sizes = tileSizes()
    val colours = MaterialTheme.colorScheme
    Tile(
        onClick = link.onClick,
        modifier = Modifier.widthIn(min = sizes.link, max = 220.dp).heightIn(min = sizes.factHeight).fillMaxHeight(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            modifier = Modifier.fillMaxHeight().padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Icon(link.icon, null, tint = colours.primary, modifier = Modifier.size(sizes.icon))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    link.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (link.external) colours.primary else colours.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (link.external) Icon(
                    Icons.AutoMirrored.Outlined.OpenInNew, null, tint = colours.primary, modifier = Modifier.size(14.dp)
                )
            }
            Text(
                link.kind,
                style = MaterialTheme.typography.labelSmall,
                color = colours.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Publisher, links, ISBN and file as rows of a card: the title on the left, which it is on the right. */
@Composable
private fun LinksList(links: List<DetailLink>) {
    if (links.isEmpty()) return
    val colours = MaterialTheme.colorScheme
    Surface(
        shape = cornerShape(14.dp),
        color = colours.surfaceContainerLow,
        border = BorderStroke(1.dp, colours.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            links.forEachIndexed { index, link ->
                if (index > 0) HorizontalDivider(color = colours.outlineVariant)
                val tap = link.onClick?.let { Modifier.clickable(onClick = it).cursorForHand() } ?: Modifier
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).then(tap)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(link.icon, null, tint = colours.primary, modifier = Modifier.size(20.dp))
                    SelectionContainer(Modifier.weight(1f)) {
                        Text(
                            if (link.external) "${link.title} ↗" else link.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (link.external) colours.primary else colours.onSurface,
                        )
                    }
                    Text(link.kind, style = MaterialTheme.typography.labelMedium, color = colours.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun ProgressLine(progress: DetailProgress) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        // a bar, not a rule across a wide screen
        modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
    ) {
        LinearProgressIndicator(
            progress = { progress.fraction },
            drawStopIndicator = {},
            gapSize = 0.dp,
            modifier = Modifier.weight(1f).height(6.dp).clip(CircleShape),
        )
        Text(progress.text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun OtherTitles(titles: List<DetailOtherTitle>) {
    if (titles.isEmpty()) return
    Headed(stringResource(Res.string.details_other_titles)) {
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                titles.forEach { other ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            other.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.widthIn(min = 96.dp, max = 160.dp),
                        )
                        Text(other.title, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

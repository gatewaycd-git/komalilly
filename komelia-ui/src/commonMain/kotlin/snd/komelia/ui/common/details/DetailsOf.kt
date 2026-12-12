// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.details

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.QrCode
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Timelapse
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalUriHandler
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_local_download_outdated
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_remote_unavailable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_unavailable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_age
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_book
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_books
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_file
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_folder
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_isbn
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_language
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_last_read
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_link
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_number
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_out_of
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_page_of
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_pages
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_publisher
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_read
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_read_of
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_reading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_released
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.details_status
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_unavailable
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import snd.komelia.DefaultDateTimeFormats.localDateTimeFormat
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.pageReached
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.ui.LocalShowFileDetails
import snd.komelia.ui.library.SeriesScreenFilter
import snd.komelia.ui.strings.AppStrings
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.common.KomgaReadingDirection
import snd.komga.client.common.KomgaWebLink
import snd.komga.client.common.coloristRole
import snd.komga.client.common.coverRole
import snd.komga.client.common.editorRole
import snd.komga.client.common.inkerRole
import snd.komga.client.common.lettererRole
import snd.komga.client.common.pencillerRole
import snd.komga.client.common.translatorRole
import snd.komga.client.common.writerRole
import snd.komga.client.series.KomgaSeriesMetadata
import kotlin.math.roundToInt

/** People are listed by their first role in this order; roles not in it come last. */
private val roleOrder = listOf(
    writerRole, pencillerRole, inkerRole, coloristRole, lettererRole, coverRole, editorRole, translatorRole
)

/** A series' details: what the series says about itself, plus its books' people and tags. */
@Composable
fun seriesDetails(
    series: KomeliaSeries,
    unavailable: Boolean,
    onFilterClick: (SeriesScreenFilter) -> Unit,
): Details {
    val metadata = series.metadata
    val facts = buildList {
        if (unavailable) add(warningFact(stringResource(Res.string.series_unavailable)))
        metadata.status.let { status ->
            val total = metadata.totalBookCount
            add(
                DetailFact(
                    icon = Icons.Outlined.Timelapse,
                    value = stringResource(AppStrings.forSeriesStatus(status)),
                    label = if (total != null) stringResource(Res.string.details_out_of, series.booksCount, total)
                    else stringResource(Res.string.details_status),
                    onClick = { onFilterClick(SeriesScreenFilter(publicationStatus = listOf(status))) },
                )
            )
        }
        series.booksMetadata.releaseDate?.let { date ->
            val released = stringResource(Res.string.details_released)
            add(DetailFact(Icons.Outlined.CalendarMonth, date.year.toString(), released))
        }
        if (series.booksCount > 0) add(
            DetailFact(
                Icons.AutoMirrored.Outlined.LibraryBooks, series.booksCount.toString(),
                stringResource(if (series.booksCount == 1) Res.string.details_book else Res.string.details_books),
            )
        )
        addAll(languageFacts(metadata, onFilterClick))
    }
    val progress = if (series.booksCount > 0) DetailProgress(
        fraction = series.booksReadCount.toFloat() / series.booksCount,
        text = stringResource(Res.string.details_read_of, series.booksReadCount, series.booksCount),
    ) else null

    val bookTags = series.booksMetadata.tags.filterNot { it in metadata.tags }
    val chips = genreChips(metadata.genres, onFilterClick) + tagChips(metadata.tags + bookTags, onFilterClick)

    val links = buildList {
        publisherLink(metadata.publisher, onFilterClick)?.let(::add)
        addAll(webLinks(metadata.links))
        if (LocalShowFileDetails.current && series.url.isNotBlank()) {
            add(DetailLink(Icons.Outlined.Folder, series.url, stringResource(Res.string.details_folder)))
        }
    }
    return Details(
        facts = facts,
        progress = progress,
        people = people(series.booksMetadata.authors, onFilterClick),
        chips = chips,
        links = links,
        otherTitles = metadata.alternateTitles.map { DetailOtherTitle(it.label, it.title) },
    )
}

/**
 * A book's details. [series] is given for a one-shot (a series that is one book), whose page shows the series'
 * publisher, genres, language, reading direction and age rating with the book's own details.
 */
@Composable
fun bookDetails(
    book: KomeliaBook,
    series: KomeliaSeries?,
    onFilterClick: (SeriesScreenFilter) -> Unit,
): Details {
    val facts = buildList {
        addAll(bookWarnings(book))
        if (series == null) add(
            DetailFact(Icons.Outlined.Tag, "#${book.metadata.number}", stringResource(Res.string.details_number))
        )
        add(
            DetailFact(
                Icons.Outlined.AutoStories, book.media.pagesCount.toString(), stringResource(Res.string.details_pages)
            )
        )
        book.metadata.releaseDate?.let { date ->
            add(DetailFact(Icons.Outlined.CalendarMonth, date.toString(), stringResource(Res.string.details_released)))
        }
        if (series != null) addAll(languageFacts(series.metadata, onFilterClick))
    }
    val seriesMetadata = series?.metadata
    val genres = genreChips(seriesMetadata?.genres.orEmpty(), onFilterClick)
    val chips = genres + tagChips(book.metadata.tags, onFilterClick)

    val showFile = LocalShowFileDetails.current
    val links = buildList {
        seriesMetadata?.let { publisherLink(it.publisher, onFilterClick) }?.let(::add)
        addAll(webLinks(book.metadata.links))
        if (book.metadata.isbn.isNotBlank()) {
            add(DetailLink(Icons.Outlined.QrCode, book.metadata.isbn, stringResource(Res.string.details_isbn)))
        }
        if (showFile) {
            val format = book.media.mediaType.orEmpty().substringAfterLast('/').substringAfterLast('.').uppercase()
            val sizeAndFormat = listOf(book.size, format).filter { it.isNotBlank() }.joinToString(" · ")
            add(DetailLink(Icons.Outlined.Description, sizeAndFormat, stringResource(Res.string.details_file)))
            add(DetailLink(Icons.Outlined.Folder, book.url, stringResource(Res.string.details_folder)))
        }
    }
    return Details(
        facts = facts,
        progress = bookProgress(book),
        people = people(book.metadata.authors, onFilterClick),
        chips = chips,
        links = links,
        otherTitles = seriesMetadata?.alternateTitles.orEmpty().map { DetailOtherTitle(it.label, it.title) },
    )
}

private fun genreChips(genres: List<String>, onFilterClick: (SeriesScreenFilter) -> Unit) =
    genres.map { name -> DetailChip(name, genre = true) { onFilterClick(SeriesScreenFilter(genres = listOf(name))) } }

private fun tagChips(tags: List<String>, onFilterClick: (SeriesScreenFilter) -> Unit) =
    tags.map { name -> DetailChip(name, genre = false) { onFilterClick(SeriesScreenFilter(tags = listOf(name))) } }

@Composable
private fun warningFact(text: String) = DetailFact(Icons.Outlined.ErrorOutline, text, "", warning = true)

@Composable
private fun bookWarnings(book: KomeliaBook): List<DetailFact> = buildList {
    if (book.deleted) add(warningFact(stringResource(Res.string.book_unavailable)))
    if (book.remoteFileUnavailable) add(warningFact(stringResource(Res.string.book_remote_unavailable)))
    if (book.isLocalFileOutdated) add(warningFact(stringResource(Res.string.book_local_download_outdated)))
}

/** Language, reading direction and age rating: the facts series and one-shots share. */
@Composable
private fun languageFacts(metadata: KomgaSeriesMetadata, onFilterClick: (SeriesScreenFilter) -> Unit) = buildList {
    val language = metadata.language
    if (language.isNotBlank()) add(
        DetailFact(
            Icons.Outlined.Language, language, stringResource(Res.string.details_language),
            onClick = { onFilterClick(SeriesScreenFilter(language = listOf(language))) },
        )
    )
    metadata.readingDirection?.let { direction ->
        val icon = when (direction) {
            KomgaReadingDirection.LEFT_TO_RIGHT -> Icons.AutoMirrored.Outlined.ArrowForward
            KomgaReadingDirection.RIGHT_TO_LEFT -> Icons.AutoMirrored.Outlined.ArrowBack
            else -> Icons.Outlined.SwapVert
        }
        add(
            DetailFact(
                icon, stringResource(AppStrings.forReadingDirection(direction)),
                stringResource(Res.string.details_reading),
            )
        )
    }
    metadata.ageRating?.let { age ->
        add(
            DetailFact(
                Icons.Outlined.Shield, "$age+", stringResource(Res.string.details_age),
                onClick = { onFilterClick(SeriesScreenFilter(ageRating = listOf(age))) },
            )
        )
    }
}

@Composable
private fun bookProgress(book: KomeliaBook): DetailProgress? {
    val progress = book.readProgress ?: return null
    val pages = book.media.pagesCount
    val lastRead = progress.readDate.toLocalDateTime(TimeZone.currentSystemDefault()).format(localDateTimeFormat)
    val lastReadText = stringResource(Res.string.details_last_read, lastRead)
    if (progress.completed) {
        return DetailProgress(1f, "${stringResource(Res.string.details_read)} · $lastReadText")
    }
    val page = book.pageReached ?: 0
    val fraction = if (pages > 0) page.toFloat() / pages else 0f
    val percent = (fraction * 100).roundToInt()
    return DetailProgress(
        fraction = fraction,
        text = "${stringResource(Res.string.details_page_of, page, pages)} · $percent% · $lastReadText",
    )
}

/** Each person once, with all their roles, in [roleOrder] of their first role; a tap filters by them. */
private fun people(authors: List<KomgaAuthor>, onFilterClick: (SeriesScreenFilter) -> Unit): List<DetailPerson> {
    return authors.groupBy { it.name }
        .map { (name, entries) ->
            val roles = entries.map { it.role }.distinct().sortedBy { rolePlace(it) }
            DetailPerson(name, roles) { onFilterClick(SeriesScreenFilter(authors = entries)) }
        }
        .sortedBy { rolePlace(it.roles.firstOrNull().orEmpty()) }
}

private fun rolePlace(role: String): Int {
    val place = roleOrder.indexOf(role.lowercase())
    return if (place < 0) roleOrder.size else place
}

@Composable
private fun publisherLink(publisher: String, onFilterClick: (SeriesScreenFilter) -> Unit): DetailLink? {
    if (publisher.isBlank()) return null
    return DetailLink(
        Icons.Outlined.Business, publisher, stringResource(Res.string.details_publisher),
        onClick = { onFilterClick(SeriesScreenFilter(publisher = listOf(publisher))) },
    )
}

@Composable
private fun webLinks(links: List<KomgaWebLink>): List<DetailLink> {
    val uriHandler = LocalUriHandler.current
    val kind = stringResource(Res.string.details_link)
    return links.map { link ->
        DetailLink(Icons.Outlined.Link, link.label, kind, external = true, onClick = { uriHandler.openUri(link.url) })
    }
}

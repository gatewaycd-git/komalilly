// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.strings

import androidx.compose.runtime.Composable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.color_channel_blue
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.color_channel_green
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.color_channel_red
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.color_channel_value
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_customize_books
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_customize_series
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_all
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_any
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_author
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_collection
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_default_on_deck
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_false
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_genre
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_language
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_number
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_publisher
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_readlist
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_series
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_sharing_label
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_tag
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_true
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.media_profile_epub
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.media_profile_pdf
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.media_profile_pictures
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.media_status_error
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.media_status_outdated
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.media_status_ready
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.media_status_unknown
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.media_status_unsupported
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.operator_after
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.operator_before
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.operator_contains
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.operator_contains_not
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.operator_ends
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.operator_ends_not
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.operator_greater
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.operator_in_last
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.operator_is
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.operator_is_empty
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.operator_is_not
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.operator_is_not_empty
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.operator_less
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.operator_not_in_last
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.operator_starts
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.operator_starts_not
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.poster_generated
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.poster_sidecar
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.poster_uploaded
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_filter_read_status
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_age_rating
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_all_of
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_any_of
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_ascending
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_book_count
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_complete
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_custom
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_date_added
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_date_read
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_deleted
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_descending
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_last_updated
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_library
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_media_profile
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_media_status
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_oneshot
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_page_count
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_poster
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_recently_added
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_recently_updated
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_release_date
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_series_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_sort_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_status
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.shelf_unsorted
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.color.ColorChannel
import snd.komelia.ui.common.components.LabeledEntry
import snd.komelia.ui.home.BooleanOpState
import snd.komelia.ui.home.DateOpState
import snd.komelia.ui.home.EqualityNullableOpState
import snd.komelia.ui.home.EqualityOpState
import snd.komelia.ui.home.NumericNullableOpState
import snd.komelia.ui.home.NumericOpState
import snd.komelia.ui.home.StringOpState
import snd.komelia.ui.home.edit.BookFilterEditState
import snd.komelia.ui.home.edit.BookMatchConditionState.BookConditionType
import snd.komelia.ui.home.edit.BookSort
import snd.komelia.ui.home.edit.FilterEditViewModel
import snd.komelia.ui.home.edit.MatchType
import snd.komelia.ui.home.edit.SeriesFilterEditState
import snd.komelia.ui.home.edit.SeriesMatchConditionState.SeriesConditionType
import snd.komelia.ui.home.edit.SeriesSort
import snd.komga.client.book.KomgaMediaStatus
import snd.komga.client.book.KomgaReadStatus
import snd.komga.client.book.MediaProfile
import snd.komga.client.common.KomgaSort
import snd.komga.client.search.KomgaSearchCondition.PosterMatch
import snd.komga.client.series.KomgaSeriesStatus

/** These, to pick from, each under what [text] calls it. */
@Composable
internal fun <T> Iterable<T>.namedEntries(text: (T) -> StringResource): List<LabeledEntry<T>> =
    map { it.namedEntry(text) }

/** This one, picked, under what [text] calls it. */
@Composable
internal fun <T> T.namedEntry(text: (T) -> StringResource): LabeledEntry<T> =
    LabeledEntry(this, stringResource(text(this)))

internal val MatchType.text: StringResource
    get() = when (this) {
        MatchType.Any -> Res.string.home_filter_any
        MatchType.All -> Res.string.home_filter_all
    }

internal val BookSort.text: StringResource
    get() = when (this) {
        BookSort.Title -> Res.string.shelf_title
        BookSort.CreatedDate -> Res.string.shelf_date_added
        BookSort.SeriesTitle -> Res.string.shelf_series_title
        BookSort.PagesCount -> Res.string.shelf_page_count
        BookSort.ReleaseDate -> Res.string.shelf_release_date
        BookSort.LastModified -> Res.string.shelf_last_updated
        BookSort.Number -> Res.string.home_filter_number
        BookSort.ReadDate -> Res.string.shelf_date_read
        BookSort.Unsorted -> Res.string.shelf_unsorted
    }

internal val SeriesSort.text: StringResource
    get() = when (this) {
        SeriesSort.Title -> Res.string.shelf_title
        SeriesSort.CreatedDate -> Res.string.shelf_date_added
        SeriesSort.LastModifiedDate -> Res.string.shelf_last_updated
        SeriesSort.ReleaseDate -> Res.string.shelf_release_date
        SeriesSort.BookCount -> Res.string.shelf_book_count
        SeriesSort.Unsorted -> Res.string.shelf_unsorted
    }

internal val KomgaSort.Direction.text: StringResource
    get() = when (this) {
        KomgaSort.Direction.ASC -> Res.string.shelf_ascending
        KomgaSort.Direction.DESC -> Res.string.shelf_descending
    }

internal val BookConditionType.text: StringResource
    get() = when (this) {
        BookConditionType.AnyOf -> Res.string.shelf_any_of
        BookConditionType.AllOf -> Res.string.shelf_all_of
        BookConditionType.Author -> Res.string.home_filter_author
        BookConditionType.Deleted -> Res.string.shelf_deleted
        BookConditionType.Library -> Res.string.shelf_library
        BookConditionType.MediaProfile -> Res.string.shelf_media_profile
        BookConditionType.MediaStatus -> Res.string.shelf_media_status
        BookConditionType.NumberSort -> Res.string.home_filter_number
        BookConditionType.Oneshot -> Res.string.shelf_oneshot
        BookConditionType.Poster -> Res.string.shelf_poster
        BookConditionType.ReadList -> Res.string.home_filter_readlist
        BookConditionType.ReadStatus -> Res.string.series_filter_read_status
        BookConditionType.ReleaseDate -> Res.string.shelf_release_date
        BookConditionType.Series -> Res.string.home_filter_series
        BookConditionType.Tag -> Res.string.home_filter_tag
        BookConditionType.Title -> Res.string.shelf_title
    }

internal val SeriesConditionType.text: StringResource
    get() = when (this) {
        SeriesConditionType.AnyOf -> Res.string.shelf_any_of
        SeriesConditionType.AllOf -> Res.string.shelf_all_of
        SeriesConditionType.AgeRating -> Res.string.shelf_age_rating
        SeriesConditionType.Author -> Res.string.home_filter_author
        SeriesConditionType.Collection -> Res.string.home_filter_collection
        SeriesConditionType.Complete -> Res.string.shelf_complete
        SeriesConditionType.Deleted -> Res.string.shelf_deleted
        SeriesConditionType.Genre -> Res.string.home_filter_genre
        SeriesConditionType.Language -> Res.string.home_filter_language
        SeriesConditionType.Library -> Res.string.shelf_library
        SeriesConditionType.Oneshot -> Res.string.shelf_oneshot
        SeriesConditionType.Publisher -> Res.string.home_filter_publisher
        SeriesConditionType.ReadStatus -> Res.string.series_filter_read_status
        SeriesConditionType.ReleaseDate -> Res.string.shelf_release_date
        SeriesConditionType.SharingLabel -> Res.string.home_filter_sharing_label
        SeriesConditionType.Status -> Res.string.shelf_status
        SeriesConditionType.Tag -> Res.string.home_filter_tag
        SeriesConditionType.Title -> Res.string.shelf_title
        SeriesConditionType.TitleSort -> Res.string.shelf_sort_title
    }

internal val EqualityOpState.Op.text: StringResource
    get() = when (this) {
        EqualityOpState.Op.Equals -> Res.string.operator_is
        EqualityOpState.Op.NotEquals -> Res.string.operator_is_not
    }

internal val EqualityNullableOpState.Op.text: StringResource
    get() = when (this) {
        EqualityNullableOpState.Op.Equals -> Res.string.operator_is
        EqualityNullableOpState.Op.NotEquals -> Res.string.operator_is_not
        EqualityNullableOpState.Op.IsNull -> Res.string.operator_is_empty
        EqualityNullableOpState.Op.IsNotNull -> Res.string.operator_is_not_empty
    }

internal val BooleanOpState.Op.text: StringResource
    get() = when (this) {
        BooleanOpState.Op.True -> Res.string.home_filter_true
        BooleanOpState.Op.False -> Res.string.home_filter_false
    }

internal val StringOpState.Op.text: StringResource
    get() = when (this) {
        StringOpState.Op.Equals -> Res.string.operator_is
        StringOpState.Op.NotEquals -> Res.string.operator_is_not
        StringOpState.Op.Contains -> Res.string.operator_contains
        StringOpState.Op.DoesNotContain -> Res.string.operator_contains_not
        StringOpState.Op.BeginsWith -> Res.string.operator_starts
        StringOpState.Op.DoesNotBeginWith -> Res.string.operator_starts_not
        StringOpState.Op.EndsWith -> Res.string.operator_ends
        StringOpState.Op.DoesNotEndWith -> Res.string.operator_ends_not
    }

internal val DateOpState.Op.text: StringResource
    get() = when (this) {
        DateOpState.Op.IsBefore -> Res.string.operator_before
        DateOpState.Op.IsAfter -> Res.string.operator_after
        DateOpState.Op.IsInLast -> Res.string.operator_in_last
        DateOpState.Op.IsNotInLast -> Res.string.operator_not_in_last
        DateOpState.Op.IsNull -> Res.string.operator_is_empty
        DateOpState.Op.IsNotNull -> Res.string.operator_is_not_empty
    }

internal val NumericOpState.Op.text: StringResource
    get() = when (this) {
        NumericOpState.Op.EqualTo -> Res.string.operator_is
        NumericOpState.Op.NotEqualTo -> Res.string.operator_is_not
        NumericOpState.Op.GreaterThan -> Res.string.operator_greater
        NumericOpState.Op.LessThan -> Res.string.operator_less
    }

internal val NumericNullableOpState.Op.text: StringResource
    get() = when (this) {
        NumericNullableOpState.Op.EqualTo -> Res.string.operator_is
        NumericNullableOpState.Op.NotEqualTo -> Res.string.operator_is_not
        NumericNullableOpState.Op.GreaterThan -> Res.string.operator_greater
        NumericNullableOpState.Op.LessThan -> Res.string.operator_less
        NumericNullableOpState.Op.IsNull -> Res.string.operator_is_empty
        NumericNullableOpState.Op.IsNotNull -> Res.string.operator_is_not_empty
    }

internal val MediaProfile.text: StringResource
    get() = when (this) {
        MediaProfile.DIVINA -> Res.string.media_profile_pictures
        MediaProfile.PDF -> Res.string.media_profile_pdf
        MediaProfile.EPUB -> Res.string.media_profile_epub
    }

internal val KomgaMediaStatus.text: StringResource
    get() = when (this) {
        KomgaMediaStatus.READY -> Res.string.media_status_ready
        KomgaMediaStatus.UNKNOWN -> Res.string.media_status_unknown
        KomgaMediaStatus.ERROR -> Res.string.media_status_error
        KomgaMediaStatus.UNSUPPORTED -> Res.string.media_status_unsupported
        KomgaMediaStatus.OUTDATED -> Res.string.media_status_outdated
    }

internal val PosterMatch.Type.text: StringResource
    get() = when (this) {
        PosterMatch.Type.GENERATED -> Res.string.poster_generated
        PosterMatch.Type.SIDECAR -> Res.string.poster_sidecar
        PosterMatch.Type.USER_UPLOADED -> Res.string.poster_uploaded
    }

internal val KomgaReadStatus.text get() = AppStrings.forReadStatus(this)

internal val KomgaSeriesStatus.text get() = AppStrings.forSeriesStatus(this)

internal val FilterEditViewModel.FilterType.text: StringResource
    get() = when (this) {
        FilterEditViewModel.FilterType.Series -> Res.string.home_customize_series
        FilterEditViewModel.FilterType.Book -> Res.string.home_customize_books
    }

internal val BookFilterEditState.FilterType.text: StringResource
    get() = when (this) {
        BookFilterEditState.FilterType.Custom -> Res.string.shelf_custom
        BookFilterEditState.FilterType.OnDeck -> Res.string.home_filter_default_on_deck
    }

internal val SeriesFilterEditState.FilterType.text: StringResource
    get() = when (this) {
        SeriesFilterEditState.FilterType.Custom -> Res.string.shelf_custom
        SeriesFilterEditState.FilterType.RecentlyAdded -> Res.string.shelf_recently_added
        SeriesFilterEditState.FilterType.RecentlyUpdated -> Res.string.shelf_recently_updated
    }

internal val ColorChannel.text: StringResource
    get() = when (this) {
        ColorChannel.VALUE -> Res.string.color_channel_value
        ColorChannel.RED -> Res.string.color_channel_red
        ColorChannel.GREEN -> Res.string.color_channel_green
        ColorChannel.BLUE -> Res.string.color_channel_blue
    }

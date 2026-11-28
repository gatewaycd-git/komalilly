// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.details

import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Everything the details part of a series, book or one-shot page shows, in the same groups for all of them and
 * whether it comes from a Komga server or a local library: short facts, reading progress, people, genres and tags,
 * then publisher, links, ISBN and file. An empty group is left out. How it is drawn is the details layout picked in
 * Settings > Appearance ([snd.komelia.settings.model.DetailsLayout]); see DetailsLayouts.kt.
 */
data class Details(
    val facts: List<DetailFact>,
    val progress: DetailProgress?,
    val people: List<DetailPerson>,
    val chips: List<DetailChip>,
    val links: List<DetailLink>,
    val otherTitles: List<DetailOtherTitle>,
)

/** A short fact: a value ("Ongoing", "2021", "13+") under its icon, with a few words saying what it is. */
data class DetailFact(
    val icon: ImageVector,
    val value: String,
    val label: String,
    /** Shown in the error colours: the series or book is unavailable. */
    val warning: Boolean = false,
    /** Null when tapping it does nothing (reading direction, page count). */
    val onClick: (() -> Unit)? = null,
)

/** How far it is read: [fraction] from 0 to 1 for the bar, and the words beside it. */
data class DetailProgress(val fraction: Float, val text: String)

/** A person with every role they have here ("artist, cover"); a tap shows their other series. */
data class DetailPerson(val name: String, val roles: List<String>, val onClick: () -> Unit)

/** A genre (drawn filled) or a tag (drawn outlined); a tap shows the series with it. */
data class DetailChip(val name: String, val genre: Boolean, val onClick: () -> Unit)

/** One of the last lines: the publisher, a web link, the ISBN or the file, with a word saying which it is. */
data class DetailLink(
    val icon: ImageVector,
    val title: String,
    val kind: String,
    /** Opens a web page (drawn in the accent colour with an arrow). */
    val external: Boolean = false,
    val onClick: (() -> Unit)? = null,
)

/** Another title the series is known by, with its label ("Japanese", "Romaji"). */
data class DetailOtherTitle(val label: String, val title: String)

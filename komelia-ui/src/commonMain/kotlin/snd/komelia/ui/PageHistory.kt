// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import cafe.adriel.voyager.core.screen.Screen
import snd.komelia.ui.book.BookScreen
import snd.komelia.ui.home.edit.FilterEditScreen
import snd.komelia.ui.oneshot.OneshotScreen
import snd.komelia.ui.series.SeriesScreen

/**
 * fork (the user, 29 Dec): where the main window has been, for the mouse's Back and Forward buttons. The navigator only
 * knows the pages on top of each other; a click in the sidebar starts it afresh, and nothing led back from there.
 *
 * A place is all the pages on top of each other, so the back arrow still works after going back to one.
 */
class PageHistory {
    private val places = mutableListOf<List<Screen>>()
    private var at = -1

    /** Told of every change of the pages, whoever made it; one made by [back] or [forward] is known already. */
    fun seen(pages: List<Screen>) {
        if (pages.isEmpty()) return
        val now = places.getOrNull(at)
        when {
            now == null -> add(pages)
            now.isSamePlaceAs(pages) -> places[at] = pages
            pageBefore(now, pages) != null -> at = checkNotNull(pageBefore(now, pages))
            isInPlaceOf(now, pages) -> {
                places.removeAt(at--)
                // Home's editor done, it is Home again: once is enough
                if (places.getOrNull(at)?.isSamePlaceAs(pages) == true) at--
                add(pages)
            }

            else -> add(pages)
        }
    }

    /** The place before this one, now the current one; null: there is none. */
    fun back(): List<Screen>? = goTo(at - 1)

    /** The place [back] was last used on; null: there is none. */
    fun forward(): List<Screen>? = goTo(at + 1)

    /** Leaves out the places with such a page: what it showed has been deleted. */
    fun forget(isGone: (Screen) -> Boolean) {
        val keptUpToHere = places.take(at + 1).count { it.none(isGone) }
        places.removeAll { it.any(isGone) }
        at = keptUpToHere - 1
    }

    private fun goTo(index: Int): List<Screen>? = places.getOrNull(index)?.also { at = index }

    private fun add(pages: List<Screen>) {
        while (places.lastIndex > at) places.removeAt(places.lastIndex)
        places.add(pages)
        if (places.size > MOST_KEPT) places.removeAt(0)
        at = places.lastIndex
    }

    /** The back arrow was used: the place it led to is an earlier one, and Forward leads from there again. */
    private fun pageBefore(now: List<Screen>, pages: List<Screen>): Int? {
        val isOneOfItsPages = pages.size < now.size && now.take(pages.size).isSamePlaceAs(pages)
        if (!isOneOfItsPages) return null
        return (at - 1 downTo 0).firstOrNull { places[it].isSamePlaceAs(pages) }
    }

    /**
     * The page put another one in its place by itself, so going back to it would only lead here again: a series or book
     * that turned out to be a one-shot. Home's editor isn't a place to come back to either.
     */
    private fun isInPlaceOf(now: List<Screen>, pages: List<Screen>): Boolean {
        val before = now.last()
        val after = pages.last()
        if (before is FilterEditScreen) return true
        if (after !is OneshotScreen || now.size != pages.size) return false
        return when (before) {
            is SeriesScreen -> before.seriesId == after.seriesId
            is BookScreen -> before.book == null || before.book.seriesId == after.seriesId
            else -> false
        }
    }

    private fun List<Screen>.isSamePlaceAs(other: List<Screen>) = map { it.key } == other.map { it.key }

    private companion object {
        const val MOST_KEPT = 50
    }
}

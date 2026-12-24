// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common

/**
 * A whole collection or read list after some of it was dragged into another order: those [shown] take each other's
 * places, in the order they are shown in. All others keep theirs: those of a page not loaded yet, and those left out of
 * the list (unavailable books, when they are hidden). One that is shown but no longer in the list isn't put back.
 */
internal fun <T> List<T>.inNewOrder(shown: List<T>): List<T> {
    val places = toSet()
    val moved = shown.filter { it in places }.distinct()
    val next = moved.iterator()
    val taken = moved.toSet()
    return map { if (it in taken) next.next() else it }
}

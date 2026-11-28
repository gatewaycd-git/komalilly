// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import snd.komga.client.library.KomgaLibraryId

/**
 * Which libraries Home or Browse shows (several servers, step 4): none named means all of them. Stored as the ids
 * joined with commas; what was stored before (one id, or "" for all) reads the same.
 */
object LibraryChoice {
    private const val SEPARATOR = ","

    fun stored(ids: List<KomgaLibraryId>): String = ids.joinToString(SEPARATOR) { it.value }

    /** The libraries of a stored choice that still exist; all of them while the [existing] ones aren't known yet. */
    fun read(stored: String?, existing: List<KomgaLibraryId>): List<KomgaLibraryId> {
        val ids = stored.orEmpty().split(SEPARATOR).filter { it.isNotEmpty() }.map { KomgaLibraryId(it) }.distinct()
        return if (existing.isEmpty()) ids else ids.filter { it in existing }
    }

    /**
     * [chosen] with the boxes of [ids] ticked or, when all of them were, cleared. Every one of [existing] ticked, or
     * none, is all libraries.
     */
    fun toggle(
        chosen: List<KomgaLibraryId>,
        ids: List<KomgaLibraryId>,
        existing: List<KomgaLibraryId>,
    ): List<KomgaLibraryId> {
        val ticked = if (chosen.containsAll(ids)) chosen - ids.toSet() else (chosen + ids).distinct()
        return if (ticked.containsAll(existing)) emptyList() else existing.filter { it in ticked }
    }

    /** What stays chosen when choosing several is turned off: one library or one whole [groups] entry, else all. */
    fun withoutSeveral(chosen: List<KomgaLibraryId>, groups: List<List<KomgaLibraryId>>): List<KomgaLibraryId> =
        if (chosen.size == 1 || groups.any { it.toSet() == chosen.toSet() }) chosen else emptyList()
}

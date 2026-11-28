// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import snd.komga.client.library.KomgaLibraryId
import kotlin.test.Test
import kotlin.test.assertEquals

class LibraryChoiceTest {
    private val a = KomgaLibraryId("a")
    private val b = KomgaLibraryId("b")
    private val c = KomgaLibraryId("c")
    private val all = listOf(a, b, c)

    @Test
    fun whatIsStoredReadsBack() {
        listOf(emptyList(), listOf(b), listOf(a, c)).forEach {
            assertEquals(it, LibraryChoice.read(LibraryChoice.stored(it), all))
        }
    }

    @Test
    fun whatWasStoredBeforeSeveralCouldBeChosenReadsTheSame() {
        assertEquals(emptyList(), LibraryChoice.read("", all))
        assertEquals(emptyList(), LibraryChoice.read(null, all))
        assertEquals(listOf(b), LibraryChoice.read("b", all))
    }

    @Test
    fun aLibraryThatsGoneDropsOutAndNoneLeftIsAll() {
        assertEquals(listOf(a), LibraryChoice.read("a,gone", all))
        assertEquals(emptyList(), LibraryChoice.read("gone,gone2", all))
    }

    @Test
    fun beforeTheLibrariesAreKnownTheChoiceIsKept() {
        assertEquals(listOf(a, c), LibraryChoice.read("a,c", emptyList()))
    }

    @Test
    fun tickingAddsAndTickingAgainRemoves() {
        assertEquals(listOf(a, b), LibraryChoice.toggle(listOf(b), listOf(a), all))
        assertEquals(listOf(b), LibraryChoice.toggle(listOf(a, b), listOf(a), all))
    }

    @Test
    fun theFirstTickFromAllLibrariesIsJustThatLibrary() {
        assertEquals(listOf(b), LibraryChoice.toggle(emptyList(), listOf(b), all))
    }

    @Test
    fun everythingTickedOrNothingIsAllLibraries() {
        assertEquals(emptyList(), LibraryChoice.toggle(listOf(a, b), listOf(c), all))
        assertEquals(emptyList(), LibraryChoice.toggle(listOf(a), listOf(a), all))
    }

    @Test
    fun aGroupsBoxTicksWhatIsMissingThenClearsIt() {
        assertEquals(listOf(a, b), LibraryChoice.toggle(listOf(a), listOf(a, b), all))
        assertEquals(listOf(c), LibraryChoice.toggle(listOf(a, b, c), listOf(a, b), all + KomgaLibraryId("d")))
    }

    @Test
    fun turningSeveralOffKeepsOneLibraryOrOneWholeServerOnly() {
        val groups = listOf(listOf(a, b), listOf(c))
        assertEquals(listOf(b), LibraryChoice.withoutSeveral(listOf(b), groups))
        assertEquals(listOf(b, a), LibraryChoice.withoutSeveral(listOf(b, a), groups))
        assertEquals(emptyList(), LibraryChoice.withoutSeveral(listOf(a, c), groups))
    }
}

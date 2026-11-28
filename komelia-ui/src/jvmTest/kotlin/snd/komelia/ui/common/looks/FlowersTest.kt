// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.looks

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class FlowersTest {

    @Test
    fun flowerNamesAndSwatchesAreUnique() {
        assertEquals(Flowers.all.size, Flowers.all.map { it.name.lowercase() }.toSet().size)
        assertEquals(Flowers.swatches.size, Flowers.swatches.toSet().size)
    }

    @Test
    fun everyFlowersColourIsOneOfTheSwatches() {
        Flowers.all.forEach { assertTrue(it.colour in Flowers.swatches, it.name) }
    }

    @Test
    fun aNameAlreadyUsedIsNotOfferedWhileOthersAreLeft() {
        val taken = Flowers.all.drop(1).map { it.name.uppercase() } // case doesn't matter
        repeat(20) { seed -> assertEquals(Flowers.all.first(), Flowers.pick(taken, Random(seed))) }
    }

    @Test
    fun withEveryNameUsedOneIsStillOffered() {
        val flower = Flowers.pick(Flowers.all.map { it.name }, Random(1))
        assertTrue(flower in Flowers.all)
    }

    @Test
    fun spinningNeverOffersTheSameFlowerTwiceInARow() {
        var current = Flowers.all.first()
        repeat(200) { seed ->
            val next = Flowers.spin(current, random = Random(seed))
            assertNotEquals(current, next)
            current = next
        }
    }

    @Test
    fun theColourOfSomethingUnnamedIsAlwaysTheSameAndAlwaysOneOfTheSwatches() {
        val keys = listOf("", "a", "local-device", "0QKX6R3J8Y2F1", "x".repeat(1000), "\u0000", "Ünïcødé")
        keys.forEach { key ->
            assertEquals(Flowers.fallbackColour(key), Flowers.fallbackColour(key))
            assertTrue(Flowers.fallbackColour(key) in Flowers.swatches)
        }
        // a key whose hash code is the smallest Int ("polygenelubricants") must not give a negative index
        assertEquals(Int.MIN_VALUE, "polygenelubricants".hashCode())
        assertTrue(Flowers.fallbackColour("polygenelubricants") in Flowers.swatches)
    }
}

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.looks

import androidx.compose.ui.graphics.Color
import kotlin.random.Random

/**
 * Names and colours offered for a Komga server, a folder of libraries or a local library (several servers, step 1):
 * a flower and a colour like it. Every colour is light enough for dark text on it in light and dark themes.
 */
data class Flower(val name: String, val colour: Long)

object Flowers {
    val all = listOf(
        Flower("Peony", 0xFFE29AAB),
        Flower("Cornflower", 0xFF8FA8DE),
        Flower("Marigold", 0xFFE8A94A),
        Flower("Foxglove", 0xFFC39AD6),
        Flower("Poppy", 0xFFE8907A),
        Flower("Primrose", 0xFFE3D06E),
        Flower("Bluebell", 0xFF93B4E3),
        Flower("Heather", 0xFFCF9CBE),
        Flower("Clover", 0xFF9CC79A),
        Flower("Iris", 0xFF9C95DC),
        Flower("Lavender", 0xFFB3A6E0),
        Flower("Camellia", 0xFFE39A92),
        Flower("Sunflower", 0xFFE6C04F),
        Flower("Hyacinth", 0xFFA3A9E6),
        Flower("Zinnia", 0xFFEC9A6A),
        Flower("Lupin", 0xFFB08FD6),
        Flower("Magnolia", 0xFFE6B3C2),
        Flower("Daffodil", 0xFFE8D36A),
        Flower("Dahlia", 0xFFD98AA0),
        Flower("Begonia", 0xFFEE9C8C),
        Flower("Sweet pea", 0xFFD7A6D9),
        Flower("Forget-me-not", 0xFF8FBCE0),
        Flower("Mint", 0xFF8FCBB2),
        Flower("Freesia", 0xFFE0C36A),
    )

    /** The colours to choose from: one of each kind, told apart by lightness as well as hue. */
    val swatches: List<Long> = listOf(
        0xFFE29AAB, 0xFFE8907A, 0xFFE8A94A, 0xFFE3D06E, 0xFF9CC79A,
        0xFF8FCBB2, 0xFF93B4E3, 0xFF9C95DC, 0xFFC39AD6, 0xFFCF9CBE,
    )

    /** A flower to offer, not one of [taken] (the names already used here) while others are left. */
    fun pick(taken: Collection<String> = emptyList(), random: Random = Random.Default): Flower {
        val used = taken.map { it.lowercase() }.toSet()
        val free = all.filterNot { it.name.lowercase() in used }
        return (free.ifEmpty { all }).random(random)
    }

    /** The next flower after [current] for "Spin again": never the same one twice in a row. */
    fun spin(current: Flower?, taken: Collection<String> = emptyList(), random: Random = Random.Default): Flower {
        val others = taken + listOfNotNull(current?.name)
        return pick(others, random).takeIf { it != current } ?: all.first { it != current }
    }

    /** The colour something with no colour chosen gets: always the same one for the same [key] (its id). */
    fun fallbackColour(key: String): Long = swatches[(key.hashCode() % swatches.size + swatches.size) % swatches.size]
}

/** The colour to show: the one chosen, else the one [Flowers.fallbackColour] gives [key]. */
fun lookColour(chosen: Long?, key: String): Color = Color(chosen ?: Flowers.fallbackColour(key))

/** Dark text and icons on a look colour (all of them are light). */
val OnLookColour = Color(0xFF1A211C)

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.looks

import androidx.compose.ui.graphics.Color
import kotlin.random.Random

/**
 * Names and colours offered for a Komga server, a folder of libraries or a local library (several servers, step 1):
 * a flower and a colour like it, always one of the [Flowers.swatches] (so the picker shows it chosen). Every colour is
 * light enough for dark text on it in light and dark themes.
 */
data class Flower(val name: String, val colour: Long)

object Flowers {
    val all = listOf(
        Flower("Peony", 0xFFE29AAB),
        Flower("Cornflower", 0xFF93B4E3),
        Flower("Marigold", 0xFFE8A94A),
        Flower("Foxglove", 0xFFC39AD6),
        Flower("Poppy", 0xFFE8907A),
        Flower("Primrose", 0xFFE3D06E),
        Flower("Bluebell", 0xFF93B4E3),
        Flower("Heather", 0xFFCF9CBE),
        Flower("Clover", 0xFF9CC79A),
        Flower("Iris", 0xFF9C95DC),
        Flower("Lavender", 0xFF9C95DC),
        Flower("Camellia", 0xFFE8907A),
        Flower("Sunflower", 0xFFE3D06E),
        Flower("Hyacinth", 0xFF9C95DC),
        Flower("Zinnia", 0xFFE8A94A),
        Flower("Lupin", 0xFFC39AD6),
        Flower("Magnolia", 0xFFCF9CBE),
        Flower("Daffodil", 0xFFE3D06E),
        Flower("Dahlia", 0xFFE29AAB),
        Flower("Begonia", 0xFFE8907A),
        Flower("Sweet pea", 0xFFC39AD6),
        Flower("Forget-me-not", 0xFF93B4E3),
        Flower("Mint", 0xFF8FCBB2),
        Flower("Freesia", 0xFFE8A94A),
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

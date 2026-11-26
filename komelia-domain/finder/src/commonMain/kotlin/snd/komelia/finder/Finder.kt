// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

private val logger = KotlinLogging.logger { }

/**
 * "Find details": asks every source that's switched on at the same time; one that is down, slow or refusing never
 * holds up or spoils the others' results. With the feature off nothing is sent anywhere (an empty list comes back).
 * Answers are kept for a day ([ShortCache]), so searching the same name again costs no requests.
 */
class Finder(
    private val sources: List<SeriesSource>,
    private val isEnabled: suspend () -> Boolean,
    private val enabledSources: suspend () -> Set<FinderSource>,
    private val cache: ShortCache<List<SourceSeries>> = ShortCache(),
) {
    suspend fun search(query: String): List<SourceResult> {
        val q = query.trim()
        if (q.isEmpty() || !isEnabled()) return emptyList()
        val wanted = enabledSources()
        val asked = sources.filter { it.source in wanted }
        // cancelling the caller (closing the sheet, a new search) cancels every request still running
        return coroutineScope {
            asked.map { s -> async { searchOne(s, q) } }.awaitAll()
        }
    }

    /** Drops the kept answers (the key changed, or the user asked to search again). */
    suspend fun forget() = cache.clear()

    private suspend fun searchOne(s: SeriesSource, query: String): SourceResult {
        val key = s.source.name + "\u0000" + query.lowercase()
        cache.get(key)?.let { return SourceResult.Found(s.source, it) }
        return try {
            val found = s.search(query)
            cache.put(key, found)
            SourceResult.Found(s.source, found)
        } catch (e: SourceProblem) {
            SourceResult.Failed(s.source, e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // a bug in reading the answer must not take the other sources down with it
            logger.warn { "${s.source.displayName}: unexpected ${e::class.simpleName}" }
            SourceResult.Failed(s.source, SourceProblem.BadAnswer("unexpected ${e::class.simpleName}"))
        }
    }
}

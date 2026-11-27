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
    /** "Show sensitive results": off leaves out what the sources mark as adult. */
    private val showSensitive: suspend () -> Boolean = { true },
    private val cache: ShortCache<List<SourceSeries>> = ShortCache(),
) {
    suspend fun search(query: String): List<SourceResult> {
        val q = query.trim()
        if (q.isEmpty() || !isEnabled()) return emptyList()
        val wanted = enabledSources()
        val asked = sources.filter { it.source in wanted }
        // cancelling the caller (closing the sheet, a new search) cancels every request still running
        val results = coroutineScope {
            asked.map { s -> async { searchOne(s, q) } }.awaitAll()
        }
        if (showSensitive()) return results
        return results.map { r ->
            if (r is SourceResult.Found) r.copy(series = r.series.filterNot { it.sensitive }) else r
        }
    }

    /** Drops the kept answers (the key changed, or the user asked to search again). */
    suspend fun forget() {
        cache.clear()
        detailsCache.clear()
    }

    /**
     * The entry [ref] names (a link), from its source: null when the feature is off or that source is switched
     * off; an empty [SourceResult.Found] when the source has no such entry.
     */
    suspend fun lookUp(ref: SourceRef): SourceResult? {
        if (!isEnabled() || ref.source !in enabledSources()) return null
        val s = sources.firstOrNull { it.source == ref.source } ?: return null
        return ask(s, "ref\u0000${ref.kind}\u0000${ref.id}") { listOfNotNull(s.byRef(ref)) }
    }

    /**
     * Everything [series]' source says about it, for the comparison. Throws [SourceProblem]; with the feature or
     * that source switched off, [SourceProblem.Offline] (nothing is sent).
     */
    suspend fun details(series: SourceSeries): SeriesDetails {
        val s = sources.firstOrNull { it.source == series.source }
        if (s == null || !isEnabled() || series.source !in enabledSources()) throw SourceProblem.Offline()
        val key = "${series.source.name}\u0000details\u0000${series.id}"
        detailsCache.get(key)?.let { return it }
        return s.details(series).also { detailsCache.put(key, it) }
    }

    private val detailsCache = ShortCache<SeriesDetails>(capacity = 30)

    private suspend fun searchOne(s: SeriesSource, query: String): SourceResult =
        ask(s, "q\u0000" + query.lowercase()) { s.search(query) }

    private suspend fun ask(s: SeriesSource, what: String, request: suspend () -> List<SourceSeries>): SourceResult {
        val key = s.source.name + "\u0000" + what
        cache.get(key)?.let { return SourceResult.Found(s.source, it) }
        return try {
            val found = request()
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

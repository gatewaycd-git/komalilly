// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import io.ktor.client.HttpClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import snd.komelia.http.APP_USER_AGENT
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.settings.SecretsRepository
import kotlin.time.Instant

/** What checking a ComicVine key found. */
enum class KeyCheck { WORKS, REFUSED, NO_CONNECTION, COULD_NOT_CHECK }

/**
 * "Find details" as the app sees it: whether it's on, which sources are used, the ComicVine key, and the [finder]
 * that searches them. Off by default, and while off nothing is sent anywhere. Not on the web app.
 */
class FindDetails(
    private val settings: CommonSettingsRepository,
    private val secrets: SecretsRepository,
    httpClient: HttpClient,
    /** Keeps ComicVine's request times so its hourly count survives a restart; null on the web app. */
    copies: FindDetailsCopiesRepository? = null,
) {
    private val http = SourceHttp(httpClient, APP_USER_AGENT)
    private val comicVineGate: RequestGate =
        RequestGate.comicVine(history = copies?.let { StoredGateHistory(it, "comicvine") })
    private val comicVine: ComicVineSource =
        ComicVineSource(http, apiKey = { secrets.getSecret(COMICVINE_KEY) }, gate = comicVineGate)

    val finder = Finder(
        sources = listOf(AniListSource(http), MangaUpdatesSource(http), comicVine),
        isEnabled = { settings.getFindDetailsEnabled().first() },
        enabledSources = { sources.first() },
        showSensitive = { settings.getFindDetailsSensitive().first() },
    )

    /** Finding the right series for a series' clues (step 2): links first, then the cleaned-up names, scored. */
    val search = DetailsSearch(finder)

    /** Finding details for a series' books (only ComicVine knows them). */
    val books = BookFinder(finder)

    /** How much of ComicVine's hourly allowance is used, and when the next lookup is free if none is left. */
    suspend fun comicVineUsage(): GateUsage = comicVineGate.usage()

    val enabled: Flow<Boolean> = settings.getFindDetailsEnabled()
    val sources: Flow<Set<FinderSource>> = settings.getFindDetailsSources()
        .map { names -> FinderSource.entries.filter { it.name in names }.toSet() }

    /** On, with at least one source switched on (they all start off and are turned on one by one). */
    val ready: Flow<Boolean> = combine(enabled, sources) { on, chosen -> on && chosen.isNotEmpty() }

    private val _hasComicVineKey = MutableStateFlow(false)

    /** A ComicVine key is saved (its value never leaves this class except to ComicVine). */
    val hasComicVineKey: StateFlow<Boolean> = _hasComicVineKey.asStateFlow()

    suspend fun initialize() {
        _hasComicVineKey.value = !secrets.getSecret(COMICVINE_KEY).isNullOrBlank()
    }

    /**
     * The cover [details] point to, from its source's image server. Throws [SourceProblem]; nothing is sent while
     * Find details is off.
     */
    suspend fun cover(details: SeriesDetails): ByteArray {
        val url = details.coverUrl ?: throw SourceProblem.BadAnswer("no cover")
        if (!settings.getFindDetailsEnabled().first()) throw SourceProblem.Offline()
        return http.image(details.series.source, url)
    }

    /** A book cover ([url], one of [IssueDetails.covers]) from [source]'s image server. Throws as [cover] does. */
    suspend fun bookCover(source: FinderSource, url: String): ByteArray {
        if (!settings.getFindDetailsEnabled().first()) throw SourceProblem.Offline()
        return http.image(source, url)
    }

    suspend fun setEnabled(enabled: Boolean) = settings.putFindDetailsEnabled(enabled)

    /** "Show sensitive results" (off by default): whether results the sources mark as adult are listed. */
    val showSensitive: Flow<Boolean> = settings.getFindDetailsSensitive()

    suspend fun setShowSensitive(show: Boolean) = settings.putFindDetailsSensitive(show)

    suspend fun setSourceEnabled(source: FinderSource, enabled: Boolean) {
        val now = sources.first()
        val next = if (enabled) now + source else now - source
        settings.putFindDetailsSources(next.map { it.name }.toSet())
    }

    /** Saves [key] (trimmed) and checks it with ComicVine straight away. A blank key removes the saved one. */
    suspend fun saveComicVineKey(key: String): KeyCheck? {
        val k = key.trim()
        // saving checks the key with ComicVine at once: nothing is sent anywhere while Find details is off
        if (k.isNotEmpty() && !settings.getFindDetailsEnabled().first()) return null
        if (k.isEmpty()) {
            removeComicVineKey()
            return null
        }
        secrets.setSecret(COMICVINE_KEY, k)
        _hasComicVineKey.value = true
        finder.forget()
        return check(k)
    }

    suspend fun removeComicVineKey() {
        secrets.deleteSecret(COMICVINE_KEY)
        _hasComicVineKey.value = false
        finder.forget()
    }

    /** Checks the saved key again (null when none is saved). */
    suspend fun checkComicVineKey(): KeyCheck? {
        if (!settings.getFindDetailsEnabled().first()) return null
        return secrets.getSecret(COMICVINE_KEY)?.let { check(it) }
    }

    private suspend fun check(key: String): KeyCheck = try {
        comicVine.checkKey(key)
        KeyCheck.WORKS
    } catch (e: SourceProblem) {
        when (e) {
            is SourceProblem.BadKey -> KeyCheck.REFUSED
            is SourceProblem.Offline, is SourceProblem.TimedOut -> KeyCheck.NO_CONNECTION
            else -> KeyCheck.COULD_NOT_CHECK
        }
    }

    private companion object {
        const val COMICVINE_KEY = "find-details.comicvine-key"
    }
}

/**
 * A gate's request times kept in Find details' own table (under the reserved name "gate", so no other row can clash),
 * as ISO instants one per line. Losing them only costs the count after a restart.
 */
private class StoredGateHistory(
    private val copies: FindDetailsCopiesRepository,
    private val name: String,
) : GateHistory {
    override suspend fun load(): List<Instant> {
        val text = copies.get(GATE_ROW, name, GATE_ROW) ?: return emptyList()
        return text.lines().mapNotNull { runCatching { Instant.parse(it) }.getOrNull() }
    }

    override suspend fun save(sent: List<Instant>) {
        copies.put(GATE_ROW, name, GATE_ROW, sent.joinToString("\n"))
    }
}

private const val GATE_ROW = "gate"

/** Find details as this build has it (see src/noFindDetails for the build without). */
suspend fun createFindDetails(
    settings: CommonSettingsRepository,
    secrets: SecretsRepository,
    httpClient: HttpClient,
    copies: FindDetailsCopiesRepository?,
): FindDetails? = FindDetails(settings, secrets, httpClient, copies).also { it.initialize() }

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import io.ktor.client.HttpClient
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.settings.SecretsRepository

/** Find details isn't in this build (F-Droid's): nothing of it is compiled in, and nothing of it is shown. */
class FindDetails private constructor()

@Suppress("UNUSED_PARAMETER", "UnusedParameter", "FunctionOnlyReturningConstant")
suspend fun createFindDetails(
    settings: CommonSettingsRepository,
    secrets: SecretsRepository,
    httpClient: HttpClient,
    copies: FindDetailsCopiesRepository?,
): FindDetails? = null

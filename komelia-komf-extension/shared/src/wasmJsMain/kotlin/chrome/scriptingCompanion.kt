// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
// The parameters are used inside the js("...") code, which the linter can't see.
@file:Suppress("UnusedParameter")

package chrome.scripting

fun RegisteredContentScript(
    id: String,
    js: JsArray<JsString>? = null,
    css: JsArray<JsString>? = null,
    matches: JsArray<JsString>? = null,
    excludeMatches: JsArray<JsString>? = null,
    matchOriginAsFallback: Boolean? = null,
    persistAcrossSessions: Boolean? = null,
    allFrames: Boolean? = null,
    runAt: String? = null,
    world: String? = null,
): RegisteredContentScript {
    js(
        """
            return {
                id: id,
                js: js,
                css: css,
                matches: matches,
                excludeMatches: excludeMatches,
                matchOriginAsFallback: matchOriginAsFallback,
                persistAcrossSessions: persistAcrossSessions,
                allFrames: allFrames,
                runAt: runAt,
                world: world
           }; 
        """
    )
}

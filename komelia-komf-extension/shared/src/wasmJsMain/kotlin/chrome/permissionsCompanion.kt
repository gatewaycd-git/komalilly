// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
// The parameters are used inside the js("...") code, which the linter can't see.
@file:Suppress("UnusedParameter")

package chrome.permissions

fun Permissions(permissions: List<String>, origins: List<String>): Permissions {
    return Permissions(
        permissions.map { it.toJsString() }.toJsArray(),
        origins.map { it.toJsString() }.toJsArray(),
    )
}

fun Permissions(permissions: JsArray<JsString>, origins: JsArray<JsString>): Permissions {
    js("return { permissions: permissions, origins: origins};")
}

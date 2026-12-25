// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview

/** Why there is no web view to show a page in. */
enum class WebviewFailure {
    /** The browser it is made with is missing, or didn't start. */
    NOT_STARTED,

    /** On a computer there can be one at a time, and another book has it. */
    OTHER_IS_OPEN,
}

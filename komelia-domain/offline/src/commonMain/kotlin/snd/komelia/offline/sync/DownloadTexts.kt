// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

/** The words of a download's notification on Android; the app has the texts. */
class DownloadTexts(val downloading: String, val cancelled: String, val retrying: suspend (why: String) -> String)

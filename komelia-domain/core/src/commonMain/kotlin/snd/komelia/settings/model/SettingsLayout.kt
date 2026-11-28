// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.settings.model

/**
 * How the Settings screen is laid out: [LIST] grouped sections with their current state (default), or [SEARCH],
 * the same list with a search box on top ("Enable search in Settings", Settings > Advanced > Experimental).
 * A stored value that no longer exists (the removed rail layout) reads as [LIST].
 */
enum class SettingsLayout { LIST, SEARCH }

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.settings.model

/**
 * How the Settings screen is laid out: [LIST] grouped sections with their current state (default), or [SEARCH],
 * the same with a search box and quick toggles on top ("Search in Settings", Settings > Advanced > Experimental).
 * A stored value that no longer exists (the removed rail layout) reads as [LIST].
 */
enum class SettingsLayout { LIST, SEARCH }

// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.settings.model

/**
 * How the Settings screen is laid out: [LIST] grouped sections with their current state (default),
 * [SEARCH] a search box and quick toggles on top, [RAIL] a navigation rail (tablets) or chips (phones).
 * SEARCH and RAIL are experimental (Settings > Advanced).
 */
enum class SettingsLayout { LIST, SEARCH, RAIL }

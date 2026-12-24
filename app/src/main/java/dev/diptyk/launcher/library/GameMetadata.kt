package dev.diptyk.launcher.library

/**
 * User-editable metadata overrides for a game. All fields are optional — a game may have
 * partial metadata. Stored locally per-game; no external API calls.
 */
data class GameMetadata(
    val title: String? = null,
    val description: String? = null,
    val year: Int? = null,
    val genre: String? = null,
    val developer: String? = null,
    val publisher: String? = null,
    val players: String? = null,
    val region: String? = null,
    val localScreenshotPath: String? = null,
    val coverOverridePath: String? = null,
)

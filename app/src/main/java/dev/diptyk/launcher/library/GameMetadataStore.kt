package dev.diptyk.launcher.library

import android.content.Context
import android.content.SharedPreferences

/**
 * Offline SharedPreferences store for per-game metadata overrides.
 * Each game's metadata is stored as a set of individual preference keys prefixed by gameId.
 */
class GameMetadataStore(
    context: Context,
    prefsName: String = DEFAULT_PREFS_NAME,
) {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    /** Snapshot once per scan. Keep raw names, paths and identity for covers and launches. */
    fun applyTitles(games: List<GameEntry>): List<GameEntry> {
        val fields = prefs.all
        if (fields.isEmpty()) return games
        return games.map { game ->
            val title = fields[key(game.id, KEY_TITLE)] as? String
            if (title.isNullOrBlank()) game else game.copy(title = title)
        }
    }

    /** Build the searchable snapshot off the main thread, only for games with edits. */
    fun searchDetails(): Map<String, GameMetadata> {
        val fields = prefs.all
        return fields.keys.asSequence().map { it.substringBeforeLast(':') }.distinct().associateWith { id ->
            GameMetadata(
                year = fields[key(id, KEY_YEAR)] as? Int,
                genre = fields[key(id, KEY_GENRE)] as? String,
                developer = fields[key(id, KEY_DEVELOPER)] as? String,
                publisher = fields[key(id, KEY_PUBLISHER)] as? String,
                region = fields[key(id, KEY_REGION)] as? String,
            )
        }
    }

    fun save(gameId: String, metadata: GameMetadata) {
        val editor = prefs.edit()
        clearKeys(editor, gameId)
        metadata.title?.let { editor.putString(key(gameId, KEY_TITLE), it) }
        metadata.description?.let { editor.putString(key(gameId, KEY_DESCRIPTION), it) }
        metadata.year?.let { editor.putInt(key(gameId, KEY_YEAR), it) }
        metadata.genre?.let { editor.putString(key(gameId, KEY_GENRE), it) }
        metadata.developer?.let { editor.putString(key(gameId, KEY_DEVELOPER), it) }
        metadata.publisher?.let { editor.putString(key(gameId, KEY_PUBLISHER), it) }
        metadata.players?.let { editor.putString(key(gameId, KEY_PLAYERS), it) }
        metadata.region?.let { editor.putString(key(gameId, KEY_REGION), it) }
        metadata.localScreenshotPath?.let { editor.putString(key(gameId, KEY_SCREENSHOT), it) }
        metadata.coverOverridePath?.let { editor.putString(key(gameId, KEY_COVER_OVERRIDE), it) }
        editor.apply()
    }

    fun load(gameId: String): GameMetadata? {
        // Check if any field exists for this game
        val hasAny = ALL_FIELDS.any { prefs.contains(key(gameId, it)) }
        if (!hasAny) return null
        return GameMetadata(
            title = prefs.getString(key(gameId, KEY_TITLE), null),
            description = prefs.getString(key(gameId, KEY_DESCRIPTION), null),
            year = if (prefs.contains(key(gameId, KEY_YEAR))) prefs.getInt(key(gameId, KEY_YEAR), 0) else null,
            genre = prefs.getString(key(gameId, KEY_GENRE), null),
            developer = prefs.getString(key(gameId, KEY_DEVELOPER), null),
            publisher = prefs.getString(key(gameId, KEY_PUBLISHER), null),
            players = prefs.getString(key(gameId, KEY_PLAYERS), null),
            region = prefs.getString(key(gameId, KEY_REGION), null),
            localScreenshotPath = prefs.getString(key(gameId, KEY_SCREENSHOT), null),
            coverOverridePath = prefs.getString(key(gameId, KEY_COVER_OVERRIDE), null),
        )
    }

    fun clear(gameId: String) {
        prefs.edit().also { clearKeys(it, gameId) }.apply()
    }

    private fun clearKeys(editor: SharedPreferences.Editor, gameId: String) {
        for (field in ALL_FIELDS) {
            editor.remove(key(gameId, field))
        }
    }

    private fun key(gameId: String, field: String) = "$gameId:$field"

    companion object {
        const val DEFAULT_PREFS_NAME = "diptyk_game_metadata"

        private const val KEY_TITLE = "title"
        private const val KEY_DESCRIPTION = "description"
        private const val KEY_YEAR = "year"
        private const val KEY_GENRE = "genre"
        private const val KEY_DEVELOPER = "developer"
        private const val KEY_PUBLISHER = "publisher"
        private const val KEY_PLAYERS = "players"
        private const val KEY_REGION = "region"
        private const val KEY_SCREENSHOT = "screenshot"
        private const val KEY_COVER_OVERRIDE = "cover_override"

        private val ALL_FIELDS = listOf(
            KEY_TITLE, KEY_DESCRIPTION, KEY_YEAR, KEY_GENRE, KEY_DEVELOPER,
            KEY_PUBLISHER, KEY_PLAYERS, KEY_REGION, KEY_SCREENSHOT, KEY_COVER_OVERRIDE,
        )
    }
}

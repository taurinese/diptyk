package dev.diptyk.launcher.state

import android.content.Context
import dev.diptyk.launcher.ui.ShelfFilterMode

data class ConsoleShelfState(
    val filterMode: ShelfFilterMode = ShelfFilterMode.ALL,
    val selectedGameId: String? = null,
)

/**
 * Persists the last active shelf filter mode and selected game ID independently per console.
 */
class ShelfStateStore(
    context: Context,
    prefsName: String = DEFAULT_PREFS_NAME,
) {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    fun load(consoleId: String): ConsoleShelfState = ConsoleShelfState(
        filterMode = loadFilterMode(consoleId),
        selectedGameId = loadSelectedGameId(consoleId),
    )

    fun loadFilterMode(consoleId: String): ShelfFilterMode {
        val key = normalize(consoleId) ?: return ShelfFilterMode.ALL
        val raw = prefs.getString(KEY_FILTER_PREFIX + key, null) ?: return ShelfFilterMode.ALL
        return ShelfFilterMode.entries.firstOrNull { it.name == raw } ?: ShelfFilterMode.ALL
    }

    fun saveFilterMode(consoleId: String, mode: ShelfFilterMode) {
        val key = normalize(consoleId) ?: return
        prefs.edit().putString(KEY_FILTER_PREFIX + key, mode.name).apply()
    }

    fun loadSelectedGameId(consoleId: String): String? {
        val key = normalize(consoleId) ?: return null
        val stored = prefs.getString(KEY_SELECTED_GAME_PREFIX + key, null)?.trim()
        return if (stored.isNullOrEmpty()) null else stored
    }

    fun saveSelectedGameId(consoleId: String, gameId: String?) {
        val key = normalize(consoleId) ?: return
        val trimmed = gameId?.trim()
        val edit = prefs.edit()
        if (trimmed.isNullOrEmpty()) {
            edit.remove(KEY_SELECTED_GAME_PREFIX + key)
        } else {
            edit.putString(KEY_SELECTED_GAME_PREFIX + key, trimmed)
        }
        edit.apply()
    }

    private fun normalize(consoleId: String): String? {
        val trimmed = consoleId.trim().lowercase()
        return trimmed.ifEmpty { null }
    }

    companion object {
        const val DEFAULT_PREFS_NAME = "diptyk_shelf_state"
        private const val KEY_FILTER_PREFIX = "filter:"
        private const val KEY_SELECTED_GAME_PREFIX = "selected_game:"
    }
}

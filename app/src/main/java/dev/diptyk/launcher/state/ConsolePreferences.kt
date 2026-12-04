package dev.diptyk.launcher.state

import android.content.Context

/**
 * Persists the last selected console id across launcher restarts.
 */
class ConsolePreferences(
    context: Context,
    prefsName: String = DEFAULT_PREFS_NAME,
) {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    fun loadActiveConsoleId(defaultId: String = DEFAULT_CONSOLE_ID): String {
        val stored = prefs.getString(KEY_ACTIVE_CONSOLE_ID, null)?.trim()
        return if (stored.isNullOrEmpty()) defaultId else stored
    }

    fun saveActiveConsoleId(consoleId: String) {
        val trimmed = consoleId.trim()
        if (trimmed.isEmpty()) return
        prefs.edit().putString(KEY_ACTIVE_CONSOLE_ID, trimmed).apply()
    }

    companion object {
        const val DEFAULT_PREFS_NAME = "diptyk_launcher_prefs"
        const val KEY_ACTIVE_CONSOLE_ID = "active_console_id"
        const val DEFAULT_CONSOLE_ID = "gc"
    }
}

package dev.diptyk.launcher.state

import android.content.Context

/**
 * Offline SharedPreferences store for preferred regional editions.
 * Keyed by [EditionGroup.key]; the value is the preferred [GameEntry.id].
 * Favorites, progress and metadata are keyed by game id and never touched here.
 */
class EditionPreferenceStore(
    context: Context,
    prefsName: String = DEFAULT_PREFS_NAME,
) {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    fun preferred(groupKey: String): String? =
        prefs.getString(KEY_PREFIX + groupKey, null)

    fun setPreferred(groupKey: String, gameId: String) {
        prefs.edit().putString(KEY_PREFIX + groupKey, gameId).apply()
    }

    fun clear(groupKey: String) {
        prefs.edit().remove(KEY_PREFIX + groupKey).apply()
    }

    companion object {
        const val DEFAULT_PREFS_NAME = "diptyk_edition_prefs"

        /** SharedPreferences key prefix; settings backups allowlist this shape and nothing else. */
        const val KEY_PREFIX = "edition:"
    }
}

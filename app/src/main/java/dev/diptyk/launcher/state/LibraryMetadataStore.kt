package dev.diptyk.launcher.state

import android.content.Context

/**
 * Offline SharedPreferences store for per-game favorites, last-played timestamps, and cumulative playtime.
 */
class LibraryMetadataStore(
    context: Context,
    prefsName: String = DEFAULT_PREFS_NAME,
) {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    fun isFavorite(gameId: String): Boolean =
        favoriteIds().contains(gameId)

    fun favoriteIds(): Set<String> =
        prefs.getStringSet(KEY_FAVORITES, emptySet()).orEmpty()

    fun toggleFavorite(gameId: String): Boolean {
        val next = favoriteIds().toMutableSet()
        val nowFav = if (next.contains(gameId)) {
            next.remove(gameId)
            false
        } else {
            next.add(gameId)
            true
        }
        prefs.edit().putStringSet(KEY_FAVORITES, next).apply()
        return nowFav
    }

    fun recordLaunch(gameId: String, timestampMs: Long = System.currentTimeMillis()) {
        if (timestampMs <= 0L) return
        prefs.edit().putLong(KEY_LAST_PLAYED_PREFIX + gameId, timestampMs).apply()
    }

    fun lastPlayedAt(gameId: String): Long =
        prefs.getLong(KEY_LAST_PLAYED_PREFIX + gameId, 0L)

    fun addPlaytime(gameId: String, durationMs: Long) {
        if (durationMs <= 0L || durationMs > MAX_SINGLE_SESSION_MS) return
        val total = playtimeMs(gameId) + durationMs
        prefs.edit().putLong(KEY_PLAYTIME_PREFIX + gameId, total).apply()
    }

    fun playtimeMs(gameId: String): Long =
        prefs.getLong(KEY_PLAYTIME_PREFIX + gameId, 0L)

    companion object {
        const val DEFAULT_PREFS_NAME = "diptyk_library_metadata"
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_LAST_PLAYED_PREFIX = "last_played:"
        private const val KEY_PLAYTIME_PREFIX = "playtime_ms:"
        private const val MAX_SINGLE_SESSION_MS = 12 * 3_600_000L

        fun formatPlaytime(durationMs: Long): String {
            val totalMinutes = durationMs / 60_000L
            if (totalMinutes <= 0L) return ""
            val hours = totalMinutes / 60L
            val minutes = totalMinutes % 60L
            return if (hours > 0L) {
                "%dh %02dm".format(hours, minutes)
            } else {
                "$minutes min"
            }
        }
    }
}

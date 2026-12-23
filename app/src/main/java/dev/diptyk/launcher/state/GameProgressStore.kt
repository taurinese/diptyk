package dev.diptyk.launcher.state

import android.content.Context

enum class GameStatus { BACKLOG, PLAYING, FINISHED, ABANDONED, COMPLETED }

/** Only explicit user decisions are stored here. Launch timestamps cannot imply completion. */
class GameProgressStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun status(id: String): GameStatus? {
        val name = prefs.getString("status:$id", null) ?: return null
        return GameStatus.entries.firstOrNull { it.name == name }
    }

    fun setStatus(id: String, status: GameStatus?) {
        prefs.edit().putString("status:$id", status?.name).apply()
    }

    fun collections(): List<String> = prefs.all.keys
        .filter { it.startsWith(COLLECTION) }
        .map { it.removePrefix(COLLECTION) }
        .sortedWith(String.CASE_INSENSITIVE_ORDER)

    fun members(name: String): Set<String> =
        prefs.getStringSet(COLLECTION + name.trim(), emptySet()).orEmpty()

    fun toggle(name: String, id: String): Boolean {
        val title = name.trim()
        if (title.isBlank()) return false
        val key = COLLECTION + title
        val ids = members(title).toMutableSet()
        val added = ids.add(id)
        if (!added) ids.remove(id)
        val edit = prefs.edit()
        if (ids.isEmpty()) edit.remove(key) else edit.putStringSet(key, ids)
        edit.apply()
        return added
    }

    companion object {
        const val PREFS_NAME = "diptyk_game_progress"
        private const val COLLECTION = "collection:"
    }
}

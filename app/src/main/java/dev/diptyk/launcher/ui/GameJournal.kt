package dev.diptyk.launcher.ui

import android.content.Context
import dev.diptyk.launcher.state.LibraryMetadataStore

/**
 * Device-local journal notes, keyed by [GameEntry.id][dev.diptyk.launcher.library.GameEntry.id].
 *
 * Notes live in their own `MODE_PRIVATE` preferences file that the settings backup allowlist
 * does not cover, so a note never leaves this device and two games sharing a title keep
 * separate notes.
 */
class GameJournal(
    context: Context,
    prefsName: String = DEFAULT_PREFS_NAME,
) {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    fun note(gameId: String): String =
        prefs.getString(KEY_PREFIX + gameId, "").orEmpty()

    fun hasNote(gameId: String): Boolean = note(gameId).isNotEmpty()

    /** Stores [text] bounded to [MAX_LENGTH]. Blank text removes the note instead. */
    fun save(gameId: String, text: String) {
        val bounded = limit(text).trim()
        if (bounded.isEmpty()) {
            clear(gameId)
            return
        }
        prefs.edit().putString(KEY_PREFIX + gameId, bounded).apply()
    }

    fun clear(gameId: String) {
        prefs.edit().remove(KEY_PREFIX + gameId).apply()
    }

    companion object {
        const val DEFAULT_PREFS_NAME = "diptyk_game_journal"

        /** Hard note bound in UTF-16 units; a surrogate pair is never cut in half. */
        const val MAX_LENGTH = 4096

        private const val KEY_PREFIX = "note:"

        /** Truncates [text] to [MAX_LENGTH] units while keeping emoji surrogate pairs whole. */
        fun limit(text: String): String {
            if (text.length <= MAX_LENGTH) return text
            val cutsPair = Character.isHighSurrogate(text[MAX_LENGTH - 1]) &&
                Character.isLowSurrogate(text[MAX_LENGTH])
            return text.substring(0, if (cutsPair) MAX_LENGTH - 1 else MAX_LENGTH)
        }
    }
}

/** Last launch and estimated playtime of one game, read from [LibraryMetadataStore]. */
data class GameJournalStats(
    val lastLaunchMs: Long = 0L,
    val playtimeMs: Long = 0L,
) {
    companion object {
        fun from(metadata: LibraryMetadataStore, gameId: String): GameJournalStats =
            GameJournalStats(
                lastLaunchMs = metadata.lastPlayedAt(gameId),
                playtimeMs = metadata.playtimeMs(gameId),
            )
    }
}

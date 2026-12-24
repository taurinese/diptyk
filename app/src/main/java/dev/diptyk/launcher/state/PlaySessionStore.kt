package dev.diptyk.launcher.state

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import java.io.File

interface SessionClock {
    fun elapsedRealtimeMs(): Long
    fun wallTimeMs(): Long
    fun bootCount(): Int

    companion object {
        const val UNKNOWN_BOOT_COUNT = -1

        fun system(context: Context): SessionClock {
            val resolver = context.applicationContext.contentResolver
            return object : SessionClock {
                override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()
                override fun wallTimeMs(): Long = System.currentTimeMillis()
                override fun bootCount(): Int = runCatching {
                    Settings.Global.getInt(resolver, Settings.Global.BOOT_COUNT, UNKNOWN_BOOT_COUNT)
                }.getOrDefault(UNKNOWN_BOOT_COUNT)
            }
        }
    }
}

data class ActivePlaySession(
    val gameId: String,
    val startedElapsedMs: Long,
    val startedWallMs: Long,
    val bootCount: Int,
)

data class LastPlayedGame(
    val gameId: String,
    val consoleId: String,
    val title: String,
    val rawFileName: String,
    val romPath: String,
    val launchedAtWallMs: Long,
) {
    fun toGameEntryOrNull(): GameEntry? {
        val system = SystemId.entries.firstOrNull { it.folderName == consoleId } ?: return null
        if (romPath.isBlank()) return null
        return GameEntry(
            id = gameId,
            systemId = system,
            title = title,
            rawFileName = rawFileName,
            romFile = File(romPath),
        )
    }
}

enum class SessionDiscardReason {
    REBOOT_DETECTED,
    NON_POSITIVE_DURATION,
    EXCEEDED_MAX_DURATION,
}

sealed class SessionFinishResult {
    data object None : SessionFinishResult()
    data class Completed(
        val gameId: String,
        val estimatedDurationMs: Long,
    ) : SessionFinishResult()
    data class Discarded(
        val gameId: String,
        val reason: SessionDiscardReason,
    ) : SessionFinishResult()
}

sealed class ResumeResolution {
    data class Ready(val game: GameEntry) : ResumeResolution()
    data class MissingRom(val lastPlayed: LastPlayedGame) : ResumeResolution()
    data object None : ResumeResolution()
}

/**
 * Persists active estimated play sessions across launcher process death using monotonic
 * [SystemClock.elapsedRealtime] and [Settings.Global.BOOT_COUNT] boot-aware validation,
 * and remembers the last launched game for one-tap resume from the Laptop zone.
 *
 * Limits: because Android launchers do not observe emulator exit directly without UsageStats
 * permission, session length is estimated from launch until return to dip/tyk (including sleep
 * time within the same boot) and bounded by [maxSessionDurationMs]. Sessions spanning a reboot
 * are discarded rather than guessing duration across boots.
 */
class PlaySessionStore(
    context: Context,
    prefsName: String = DEFAULT_PREFS_NAME,
    private val clock: SessionClock = SessionClock.system(context),
    private val maxSessionDurationMs: Long = MAX_SESSION_DURATION_MS,
) {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    fun startSession(game: GameEntry): ActivePlaySession {
        val startedElapsed = clock.elapsedRealtimeMs()
        val startedWall = clock.wallTimeMs()
        val boot = clock.bootCount()
        val consoleId = game.systemId.folderName

        prefs.edit()
            .putString(KEY_ACTIVE_GAME_ID, game.id)
            .putLong(KEY_ACTIVE_STARTED_ELAPSED_MS, startedElapsed)
            .putLong(KEY_ACTIVE_STARTED_WALL_MS, startedWall)
            .putInt(KEY_ACTIVE_BOOT_COUNT, boot)
            .putString(KEY_LAST_GAME_ID, game.id)
            .putString(KEY_LAST_CONSOLE_ID, consoleId)
            .putString(KEY_LAST_TITLE, game.title)
            .putString(KEY_LAST_RAW_FILE_NAME, game.rawFileName)
            .putString(KEY_LAST_ROM_PATH, game.romFile.absolutePath)
            .putLong(KEY_LAST_LAUNCHED_WALL_MS, startedWall)
            .apply()

        return ActivePlaySession(
            gameId = game.id,
            startedElapsedMs = startedElapsed,
            startedWallMs = startedWall,
            bootCount = boot,
        )
    }

    fun activeSession(): ActivePlaySession? {
        val gameId = prefs.getString(KEY_ACTIVE_GAME_ID, null)?.trim()
        if (gameId.isNullOrEmpty()) return null
        val startedElapsed = prefs.getLong(KEY_ACTIVE_STARTED_ELAPSED_MS, -1L)
        if (startedElapsed < 0L) return null
        return ActivePlaySession(
            gameId = gameId,
            startedElapsedMs = startedElapsed,
            startedWallMs = prefs.getLong(KEY_ACTIVE_STARTED_WALL_MS, 0L),
            bootCount = prefs.getInt(KEY_ACTIVE_BOOT_COUNT, SessionClock.UNKNOWN_BOOT_COUNT),
        )
    }

    fun finishActiveSession(): SessionFinishResult {
        val session = activeSession() ?: return SessionFinishResult.None
        clearActiveSession()

        val nowElapsed = clock.elapsedRealtimeMs()
        val nowBoot = clock.bootCount()

        val bootMismatch = when {
            session.bootCount >= 0 && nowBoot >= 0 -> session.bootCount != nowBoot
            session.bootCount >= 0 || nowBoot >= 0 -> true
            else -> false
        }
        if (bootMismatch || nowElapsed < session.startedElapsedMs) {
            return SessionFinishResult.Discarded(session.gameId, SessionDiscardReason.REBOOT_DETECTED)
        }

        val durationMs = nowElapsed - session.startedElapsedMs
        if (durationMs <= 0L) {
            return SessionFinishResult.Discarded(session.gameId, SessionDiscardReason.NON_POSITIVE_DURATION)
        }
        if (durationMs > maxSessionDurationMs) {
            return SessionFinishResult.Discarded(session.gameId, SessionDiscardReason.EXCEEDED_MAX_DURATION)
        }

        return SessionFinishResult.Completed(session.gameId, durationMs)
    }

    fun lastPlayedGame(): LastPlayedGame? {
        val gameId = prefs.getString(KEY_LAST_GAME_ID, null)?.trim()
        val consoleId = prefs.getString(KEY_LAST_CONSOLE_ID, null)?.trim()?.lowercase()
        val romPath = prefs.getString(KEY_LAST_ROM_PATH, null)?.trim()
        if (gameId.isNullOrEmpty() || consoleId.isNullOrEmpty() || romPath.isNullOrEmpty()) return null
        val title = prefs.getString(KEY_LAST_TITLE, null)?.takeIf { it.isNotBlank() } ?: gameId
        val rawName = prefs.getString(KEY_LAST_RAW_FILE_NAME, null)?.takeIf { it.isNotBlank() } ?: title
        return LastPlayedGame(
            gameId = gameId,
            consoleId = consoleId,
            title = title,
            rawFileName = rawName,
            romPath = romPath,
            launchedAtWallMs = prefs.getLong(KEY_LAST_LAUNCHED_WALL_MS, 0L),
        )
    }

    fun resolveLastGame(
        cachedGames: List<GameEntry>,
        metadataStore: LibraryMetadataStore,
        fileExists: (File) -> Boolean = { it.isFile },
    ): ResumeResolution {
        val persisted = lastPlayedGame()
        if (persisted != null) {
            val matched = cachedGames.firstOrNull { it.id == persisted.gameId }
                ?: cachedGames.firstOrNull {
                    it.systemId.folderName == persisted.consoleId && it.romFile.absolutePath == persisted.romPath
                }
            if (matched != null) {
                return ResumeResolution.Ready(matched)
            }
            if (cachedGames.isEmpty()) {
                val entry = persisted.toGameEntryOrNull()
                if (entry != null && fileExists(entry.romFile)) {
                    return ResumeResolution.Ready(entry)
                }
            }
            return ResumeResolution.MissingRom(persisted)
        }

        val fallback = cachedGames
            .filter { metadataStore.lastPlayedAt(it.id) > 0L }
            .maxByOrNull { metadataStore.lastPlayedAt(it.id) }
        return if (fallback != null) ResumeResolution.Ready(fallback) else ResumeResolution.None
    }

    private fun clearActiveSession() {
        prefs.edit()
            .remove(KEY_ACTIVE_GAME_ID)
            .remove(KEY_ACTIVE_STARTED_ELAPSED_MS)
            .remove(KEY_ACTIVE_STARTED_WALL_MS)
            .remove(KEY_ACTIVE_BOOT_COUNT)
            .apply()
    }

    companion object {
        const val DEFAULT_PREFS_NAME = "diptyk_play_sessions"
        const val MAX_SESSION_DURATION_MS = 12 * 3_600_000L

        private const val KEY_ACTIVE_GAME_ID = "active_game_id"
        private const val KEY_ACTIVE_STARTED_ELAPSED_MS = "active_started_elapsed_ms"
        private const val KEY_ACTIVE_STARTED_WALL_MS = "active_started_wall_ms"
        private const val KEY_ACTIVE_BOOT_COUNT = "active_boot_count"

        private const val KEY_LAST_GAME_ID = "last_game_id"
        private const val KEY_LAST_CONSOLE_ID = "last_console_id"
        private const val KEY_LAST_TITLE = "last_title"
        private const val KEY_LAST_RAW_FILE_NAME = "last_raw_file_name"
        private const val KEY_LAST_ROM_PATH = "last_rom_path"
        private const val KEY_LAST_LAUNCHED_WALL_MS = "last_launched_wall_ms"
    }
}

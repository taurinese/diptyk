package dev.diptyk.launcher.launch

import android.content.Context
import dev.diptyk.launcher.library.SystemId

/**
 * Offline per-system and per-game emulator choice.
 *
 * Values are read back defensively: a package name must look like a package name and a core must
 * belong to [RetroArchCores], so a corrupted or hand-edited preference can never turn into an
 * arbitrary component or an arbitrary `.so` path. Availability (installed, still handles the ROM
 * type) is checked by [LaunchTargetResolver].
 */
class LaunchOverrideStore(
    context: Context,
    prefsName: String = DEFAULT_PREFS_NAME,
) {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    fun systemOverride(systemId: SystemId): LaunchTarget? = read(SYSTEM_PREFIX + systemId.folderName)

    fun gameOverride(gameId: String): LaunchTarget? = read(GAME_PREFIX + gameId)

    fun selectSystem(systemId: SystemId, target: LaunchTarget) {
        write(SYSTEM_PREFIX + systemId.folderName, target)
    }

    fun selectGame(gameId: String, target: LaunchTarget) {
        write(GAME_PREFIX + gameId, target)
    }

    fun clearSystem(systemId: SystemId) {
        prefs.edit().remove(SYSTEM_PREFIX + systemId.folderName).apply()
    }

    fun clearGame(gameId: String) {
        prefs.edit().remove(GAME_PREFIX + gameId).apply()
    }

    /** Clears the game scope when [gameId] is set, otherwise the system scope. */
    fun clear(systemId: SystemId, gameId: String?) {
        if (gameId == null) clearSystem(systemId) else clearGame(gameId)
    }

    private fun read(key: String): LaunchTarget? {
        val raw = prefs.getString(key, null) ?: return null
        return decode(raw)
    }

    private fun write(key: String, target: LaunchTarget) {
        val encoded = when (target) {
            is LaunchTarget.Standalone -> "$KIND_STANDALONE$SEPARATOR${target.packageName}"
            is LaunchTarget.RetroArchCore -> "$KIND_RETROARCH$SEPARATOR${target.packageName}$SEPARATOR${target.coreId}"
        }
        prefs.edit().putString(key, encoded).apply()
    }

    companion object {
        const val DEFAULT_PREFS_NAME = "diptyk_emulator_overrides"

        internal fun decode(raw: String): LaunchTarget? {
            if (raw.length > MAX_VALUE_LENGTH) return null
            val parts = raw.split(SEPARATOR)
            return when (parts.firstOrNull()) {
                KIND_STANDALONE -> {
                    val packageName = parts.getOrNull(1)
                    if (parts.size != 2 || packageName == null || !isValidPackageName(packageName)) return null
                    LaunchTarget.Standalone(packageName)
                }
                KIND_RETROARCH -> {
                    val packageName = parts.getOrNull(1)
                    val coreId = parts.getOrNull(2)
                    if (parts.size != 3 || packageName == null || coreId == null) return null
                    if (!isValidPackageName(packageName) || !RetroArchCores.isKnown(coreId)) return null
                    LaunchTarget.RetroArchCore(packageName, coreId)
                }
                else -> null
            }
        }

        private const val SYSTEM_PREFIX = "system:"
        private const val GAME_PREFIX = "game:"
        private const val KIND_STANDALONE = "standalone"
        private const val KIND_RETROARCH = "retroarch"
        private const val SEPARATOR = "|"
        private const val MAX_VALUE_LENGTH = 160

        private val PACKAGE_PATTERN = Regex("""[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+""")

        fun isValidPackageName(value: String): Boolean =
            value.length <= 120 && PACKAGE_PATTERN.matches(value)
    }
}

package dev.diptyk.launcher.state

import android.content.Context

/**
 * Persists user launcher preferences (e.g. Top <-> Bottom screen swap).
 */
class LauncherSettings(
    context: Context,
    prefsName: String = DEFAULT_PREFS_NAME,
) {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    var swapScreens: Boolean
        get() = prefs.getBoolean(KEY_SWAP_SCREENS, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SWAP_SCREENS, value).apply()
        }

    fun toggleSwapScreens(): Boolean {
        val next = !swapScreens
        swapScreens = next
        return next
    }

    companion object {
        const val DEFAULT_PREFS_NAME = "diptyk_launcher_settings"
        private const val KEY_SWAP_SCREENS = "swap_screens"
    }
}

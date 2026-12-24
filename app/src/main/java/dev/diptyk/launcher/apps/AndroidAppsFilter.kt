package dev.diptyk.launcher.apps

/**
 * Filtering and sorting operations for the Android app drawer.
 */
object AndroidAppsFilter {

    fun filterBySearch(apps: List<AndroidAppInfo>, query: String): List<AndroidAppInfo> {
        if (query.isBlank()) return apps
        val q = query.lowercase()
        return apps.filter { app ->
            app.label.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q)
        }
    }

    fun filterByGameMode(apps: List<AndroidAppInfo>, gamesOnly: Boolean): List<AndroidAppInfo> {
        if (!gamesOnly) return apps
        return apps.filter { it.isGame }
    }

    fun filterGamesOnly(apps: List<AndroidAppInfo>): List<AndroidAppInfo> {
        return apps.filter { it.isGame }
    }

    fun sortByLocale(apps: List<AndroidAppInfo>): List<AndroidAppInfo> {
        return apps.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
    }
}


/**
 * Immutable description of an installed launcher app.
 */
data class AndroidAppInfo(
    val label: String,
    val packageName: String,
    val isGame: Boolean = false,
)

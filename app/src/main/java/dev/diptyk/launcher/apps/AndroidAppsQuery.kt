package dev.diptyk.launcher.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo

/**
 * Queries installed apps that declare MAIN + LAUNCHER intent filters.
 * Uses package visibility queries (no QUERY_ALL_PACKAGES needed).
 */
object AndroidAppsQuery {

    fun queryLauncherApps(context: Context): List<AndroidAppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = pm.queryIntentActivities(intent, 0)

        val ownPkg = context.packageName
        return resolveInfos
            .mapNotNull { info ->
                val ai = info.activityInfo ?: return@mapNotNull null
                val pkg = ai.packageName ?: return@mapNotNull null
                if (pkg == ownPkg) return@mapNotNull null

                val appInfo = ai.applicationInfo ?: return@mapNotNull null
                val label = appInfo.loadLabel(pm).toString()
                val isGame = appInfo.category == ApplicationInfo.CATEGORY_GAME ||
                    pkg.contains("wutheringwaves", ignoreCase = true) ||
                    label.equals("Wuthering Waves", ignoreCase = true)
                AndroidAppInfo(label = label, packageName = pkg, isGame = isGame)
            }
            .distinctBy { it.packageName }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
    }

}

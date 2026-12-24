package dev.diptyk.launcher.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AndroidAppsQueryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun makeResolveInfo(pkg: String, label: String): ResolveInfo {
        return ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = pkg
                name = "$pkg.MainActivity"
                applicationInfo = ApplicationInfo().apply {
                    packageName = pkg
                    nonLocalizedLabel = label
                }
            }
        }
    }

    private fun addLauncherApp(pkg: String, label: String) {
        val shadowPm = Shadows.shadowOf(context.packageManager)
        shadowPm.addResolveInfoForIntent(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            makeResolveInfo(pkg, label)
        )
    }

    @Test
    fun `queryLauncherApps omits own package`() {
        addLauncherApp("com.example.otherapp", "Other App")
        addLauncherApp(context.packageName, "dip/tyk")

        val apps = AndroidAppsQuery.queryLauncherApps(context)
        assertFalse(apps.any { it.packageName == context.packageName })
        assertTrue(apps.any { it.packageName == "com.example.otherapp" })
    }

    @Test
    fun `queryLauncherApps sorts by locale`() {
        addLauncherApp("com.example.zebra", "Zebra App")
        addLauncherApp("com.example.alpha", "Alpha App")
        addLauncherApp("com.example.beta", "Beta App")

        val apps = AndroidAppsQuery.queryLauncherApps(context)
        val labels = apps.map { it.label }
        val alphaIdx = labels.indexOf("Alpha App")
        val betaIdx = labels.indexOf("Beta App")
        val zebraIdx = labels.indexOf("Zebra App")
        assertTrue("Alpha should come before Beta", alphaIdx < betaIdx)
        assertTrue("Beta should come before Zebra", betaIdx < zebraIdx)
    }

    @Test
    fun `queryLauncherApps handles missing Wuthering Waves gracefully`() {
        // When Wuthering Waves is NOT installed, query should not crash
        val apps = AndroidAppsQuery.queryLauncherApps(context)
        assertFalse(apps.any { it.packageName.contains("wuthering", ignoreCase = true) })
    }

    @Test
    fun `queryLauncherApps includes Wuthering Waves when installed`() {
        addLauncherApp("com.wutheringwaves.game", "Wuthering Waves")

        val apps = AndroidAppsQuery.queryLauncherApps(context)
        assertTrue(apps.any { it.packageName == "com.wutheringwaves.game" })
        assertTrue(apps.any { it.label == "Wuthering Waves" })
    }

    @Test
    fun `queryLauncherApps marks known games`() {
        addLauncherApp("com.wutheringwaves.game", "Wuthering Waves")
        addLauncherApp("com.example.casualapp", "Casual App")

        val apps = AndroidAppsQuery.queryLauncherApps(context)
        val ww = apps.find { it.packageName == "com.wutheringwaves.game" }
        val casual = apps.find { it.packageName == "com.example.casualapp" }
        assertTrue(ww?.isGame == true)
        assertTrue(casual?.isGame == false)
    }
}

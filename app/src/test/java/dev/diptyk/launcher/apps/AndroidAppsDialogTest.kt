package dev.diptyk.launcher.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AndroidAppsDialogTest {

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
    fun `dialog can be constructed with context`() {
        val dialog = AndroidAppsDialog(context)
        assertNotNull(dialog)
    }

    @Test
    fun `dialog show does not crash`() {
        addLauncherApp("com.example.testapp", "Test App")
        val dialog = AndroidAppsDialog(context)
        // show() should not throw
        dialog.show()
    }

    @Test
    fun `dialog dismiss does not crash`() {
        val dialog = AndroidAppsDialog(context)
        dialog.show()
        dialog.dismiss()
    }

    @Test
    fun `dialog handles DPAD A key to launch selected app`() {
        addLauncherApp("com.example.testapp", "Test App")
        val dialog = AndroidAppsDialog(context)
        dialog.show()

        val window = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        assertTrue(window.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A)))
        assertEquals("com.example.testapp", Shadows.shadowOf(context as android.app.Application).nextStartedActivity.`package`)
        assertFalse(dialog.isShowing())
    }

    @Test
    fun `dialog handles DPAD B key to dismiss`() {
        val dialog = AndroidAppsDialog(context)
        dialog.show()

        val handled = dialog.onKeyDown(KeyEvent.KEYCODE_BUTTON_B)
        assertTrue(handled)
        assertFalse(dialog.isShowing())
    }

    @Test
    fun `dialog handles DPAD BACK key to dismiss`() {
        val dialog = AndroidAppsDialog(context)
        dialog.show()

        val handled = dialog.onKeyDown(KeyEvent.KEYCODE_BACK)
        assertTrue(handled)
        assertFalse(dialog.isShowing())
    }

    @Test
    fun `dialog exposes search query setter`() {
        val dialog = AndroidAppsDialog(context)
        dialog.setSearchQuery("test")
        assertEquals("test", dialog.getSearchQuery())
    }

    @Test
    fun `dialog exposes game filter toggle`() {
        val dialog = AndroidAppsDialog(context)
        dialog.setGamesOnly(true)
        assertTrue(dialog.isGamesOnly())
        dialog.setGamesOnly(false)
        assertFalse(dialog.isGamesOnly())
    }

    @Test
    fun `dialog exposes visible apps count`() {
        addLauncherApp("com.example.app1", "App One")
        addLauncherApp("com.example.app2", "App Two")
        val dialog = AndroidAppsDialog(context)
        dialog.show()
        // Should have at least the apps we added (minus own package)
        assertEquals(2, dialog.getVisibleAppsCount())
    }

    @Test
    fun `dialog settings shortcut intent is correct`() {
        val intent = AndroidAppsDialog.buildSettingsIntent()
        assertEquals(android.provider.Settings.ACTION_SETTINGS, intent.action)
    }

    @Test
    fun `dialog buildLaunchIntent returns correct intent`() {
        val intent = AndroidAppsDialog.buildLaunchIntent("com.example.testapp")
        assertEquals("com.example.testapp", intent.`package`)
        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertTrue(intent.hasCategory(Intent.CATEGORY_LAUNCHER))
    }

    @Test fun androidGameCategoryIsRespected() {
        val game = makeResolveInfo("com.example.anewgame", "Custom title")
        game.activityInfo.applicationInfo.category = ApplicationInfo.CATEGORY_GAME
        Shadows.shadowOf(context.packageManager).addResolveInfoForIntent(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), game)
        assertTrue(AndroidAppsQuery.queryLauncherApps(context).single().isGame)
    }
}

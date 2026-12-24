package dev.diptyk.launcher.launch

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class EmulatorSettingsDialogTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val activity: Activity by lazy { Robolectric.buildActivity(Activity::class.java).setup().get() }
    private val store by lazy { LaunchOverrideStore(activity) }

    private val chrono = GameEntry(
        id = "snes:Chrono.sfc",
        systemId = SystemId.SNES,
        title = "Chrono Trigger",
        rawFileName = "Chrono.sfc",
        romFile = File("/sdcard/ROMs/snes/Chrono.sfc"),
    )

    private fun install(pkg: String, label: String = pkg) {
        val pm = shadowOf(app.packageManager)
        pm.addPackage(pkg)
        pm.getInternalMutablePackageInfo(pkg).applicationInfo.nonLocalizedLabel = label
        val component = ComponentName(pkg, "$pkg.RomActivity")
        pm.addActivityIfNotPresent(component)
        pm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("content")
                addDataType("*/*")
            },
        )
    }

    private fun dialogFor(game: GameEntry? = null, systemId: SystemId = SystemId.SNES) =
        EmulatorSettingsDialog(activity, systemId, game, store)

    private fun items(dialog: AlertDialog): List<String> {
        val adapter = dialog.listView.adapter
        return (0 until adapter.count).map { adapter.getItem(it).toString() }
    }

    private fun rowOf(dialog: AlertDialog, needle: String): Int {
        val position = items(dialog).indexOfFirst { it.contains(needle) }
        assertTrue("Expected a row containing '$needle' in ${items(dialog)}", position >= 0)
        return position
    }

    @Test
    fun `title names the system and, when given, the game`() {
        val systemDialog = dialogFor().show()
        val systemTitle = shadowOf(systemDialog).title?.toString().orEmpty()
        assertTrue(systemTitle, systemTitle.contains("Super Nintendo"))

        val gameDialog = dialogFor(chrono).show()
        val gameTitle = shadowOf(gameDialog).title?.toString().orEmpty()
        assertTrue(gameTitle, gameTitle.contains("Chrono Trigger"))
    }

    @Test
    fun `lists the default first and then the installed eligible apps`() {
        install("org.lemuroid", "Lemuroid")
        val labels = items(dialogFor().show())
        assertTrue(labels.first(), labels.first().contains("RetroArch"))
        assertTrue("Expected a Lemuroid row in $labels", labels.any { it.contains("Lemuroid") })
    }

    @Test
    fun `marks unavailable choices instead of hiding them`() {
        val labels = items(dialogFor(systemId = SystemId.GC).show())
        assertEquals(1, labels.size)
        assertTrue(labels.single(), labels.single().contains("org.dolphinemu.dolphinemu"))
        assertTrue(labels.single(), labels.single().lowercase().contains("not installed"))
    }

    @Test
    fun `choosing an app stores a system override`() {
        install("org.lemuroid", "Lemuroid")
        val dialog = dialogFor()
        val view = dialog.show()
        dialog.choose(rowOf(view, "Lemuroid"))

        assertEquals(LaunchTarget.Standalone("org.lemuroid"), store.systemOverride(SystemId.SNES))
        assertNull(store.gameOverride(chrono.id))
    }

    @Test
    fun `choosing an app for a game stores a game override only`() {
        install("org.lemuroid", "Lemuroid")
        val dialog = dialogFor(chrono)
        val view = dialog.show()
        dialog.choose(rowOf(view, "Lemuroid"))

        assertEquals(LaunchTarget.Standalone("org.lemuroid"), store.gameOverride(chrono.id))
        assertNull(store.systemOverride(SystemId.SNES))
    }

    @Test
    fun `choosing a retroarch core stores the core choice`() {
        install(EmulatorLauncher.RETROARCH_PKG, "RetroArch")
        val dialog = dialogFor()
        val view = dialog.show()
        dialog.choose(rowOf(view, "bsnes"))

        assertEquals(
            LaunchTarget.RetroArchCore(EmulatorLauncher.RETROARCH_PKG, "bsnes_libretro_android.so"),
            store.systemOverride(SystemId.SNES),
        )
    }

    @Test
    fun `choosing the default row clears the override`() {
        install("org.lemuroid", "Lemuroid")
        store.selectSystem(SystemId.SNES, LaunchTarget.Standalone("org.lemuroid"))

        val dialog = dialogFor()
        dialog.show()
        dialog.choose(0)

        assertNull(store.systemOverride(SystemId.SNES))
    }

    @Test
    fun `clear removes the override and confirms it`() {
        install("org.lemuroid", "Lemuroid")
        store.selectSystem(SystemId.SNES, LaunchTarget.Standalone("org.lemuroid"))

        val view = dialogFor().show()
        view.getButton(AlertDialog.BUTTON_NEUTRAL).performClick()

        assertNull(store.systemOverride(SystemId.SNES))
        assertNotNull(ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun `choosing an unavailable row stores nothing and explains why`() {
        val dialog = dialogFor(systemId = SystemId.SNES)
        val view = dialog.show()
        dialog.choose(rowOf(view, "bsnes"))

        assertNull(store.systemOverride(SystemId.SNES))
        val toast = ShadowToast.getTextOfLatestToast().orEmpty()
        assertTrue(toast, toast.contains(EmulatorLauncher.RETROARCH_PKG))
    }

    @Test
    fun `the message explains why a stored choice is ignored`() {
        store.selectSystem(SystemId.GC, LaunchTarget.Standalone("com.example.ghost"))
        val dialog = dialogFor(systemId = SystemId.GC).show()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(dialog.listView.isAttachedToWindow)
        val message = shadowOf(dialog).title?.toString().orEmpty()
        assertTrue(message, message.contains("com.example.ghost"))
    }

    @Test
    fun `the B button dismisses the dialog and A activates the focused row`() {
        install("org.lemuroid", "Lemuroid")
        val dialog = dialogFor()
        val view = dialog.show()

        assertTrue(dialog.handleKey(android.view.KeyEvent.KEYCODE_BUTTON_B))
        assertTrue(!view.isShowing)

        val second = dialogFor()
        second.show()
        // A on the default row is a valid activation path that closes the sheet.
        assertTrue(second.handleKey(android.view.KeyEvent.KEYCODE_BUTTON_A))
    }
}

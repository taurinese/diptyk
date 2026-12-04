package dev.diptyk.launcher.launch

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.ui.LaptopAction
import dev.diptyk.launcher.ui.LaptopZoneView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ToolLaunchTest {

    @Test
    fun `launchApp fails gracefully when Moonlight or Obtainium is not installed`() {
        val app = ApplicationProvider.getApplicationContext<Application>()

        val moonlightResult = EmulatorLauncher.launchApp(app, EmulatorLauncher.PKG_MOONLIGHT)
        assertTrue(moonlightResult.isFailure)

        val obtainiumResult = EmulatorLauncher.launchApp(app, EmulatorLauncher.PKG_OBTAINIUM)
        assertTrue(obtainiumResult.isFailure)
    }

    @Test
    fun `launchApp resolves via getLaunchIntentForPackage and starts installed tool`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowPm = shadowOf(app.packageManager)

        shadowPm.addActivityIfNotPresent(
            android.content.ComponentName(EmulatorLauncher.PKG_MOONLIGHT, "com.limelight.PcView"),
        )
        shadowPm.addIntentFilterForActivity(
            android.content.ComponentName(EmulatorLauncher.PKG_MOONLIGHT, "com.limelight.PcView"),
            android.content.IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )

        shadowPm.addActivityIfNotPresent(
            android.content.ComponentName(EmulatorLauncher.PKG_OBTAINIUM, "dev.imranr.obtainium.MainActivity"),
        )
        shadowPm.addIntentFilterForActivity(
            android.content.ComponentName(EmulatorLauncher.PKG_OBTAINIUM, "dev.imranr.obtainium.MainActivity"),
            android.content.IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )

        val res1 = EmulatorLauncher.launchApp(app, EmulatorLauncher.PKG_MOONLIGHT)
        assertTrue("Expected Moonlight launch to succeed: $res1", res1.isSuccess)
        val started1 = shadowOf(app).nextStartedActivity
        assertEquals(EmulatorLauncher.PKG_MOONLIGHT, started1.`package` ?: started1.component?.packageName)

        val res2 = EmulatorLauncher.launchApp(app, EmulatorLauncher.PKG_OBTAINIUM)
        assertTrue("Expected Obtainium launch to succeed: $res2", res2.isSuccess)
        val started2 = shadowOf(app).nextStartedActivity
        assertEquals(EmulatorLauncher.PKG_OBTAINIUM, started2.`package` ?: started2.component?.packageName)
    }

    @Test
    fun `LaptopZoneView navigates Moonlight Obtainium Rescan with D-Pad and triggers action`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val triggered = mutableListOf<LaptopAction>()
        val view = LaptopZoneView(app) { action -> triggered.add(action) }

        assertEquals(0, view.focusedIndex)
        view.confirmAction()
        view.moveFocus(1)
        view.confirmAction()
        view.moveFocus(1)
        view.confirmAction()

        assertEquals(
            listOf(LaptopAction.MOONLIGHT, LaptopAction.OBTAINIUM, LaptopAction.RESCAN_LIBRARY),
            triggered,
        )
    }
}

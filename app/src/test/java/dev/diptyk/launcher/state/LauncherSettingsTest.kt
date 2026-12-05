package dev.diptyk.launcher.state

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LauncherSettingsTest {

    @Test
    fun `persists swapScreens preference across restarts`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val s1 = LauncherSettings(context, "test_launcher_settings_1")
        assertFalse(s1.swapScreens)

        assertTrue(s1.toggleSwapScreens())
        assertTrue(s1.swapScreens)

        val s2 = LauncherSettings(context, "test_launcher_settings_1")
        assertTrue(s2.swapScreens)

        assertFalse(s2.toggleSwapScreens())
        assertFalse(s2.swapScreens)
    }
}

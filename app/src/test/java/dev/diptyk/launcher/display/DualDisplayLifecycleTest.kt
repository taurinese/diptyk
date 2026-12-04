package dev.diptyk.launcher.display

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DualDisplayLifecycleTest {

    @Test
    fun `MainActivity launches cleanly without secondary display and survives display removal`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        assertNotNull(activity.launcherState)
        assertFalse(activity.launcherState.uiState.value.secondaryDisplayConnected)

        // Simulate secondary display disconnect (e.g., clamshell closed / Display 4 removed)
        activity.handleDisplayRemoved(displayId = 4)
        assertFalse(activity.launcherState.uiState.value.secondaryDisplayConnected)

        controller.pause().stop().destroy()
    }
}

package dev.diptyk.launcher.display

import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.state.StudioZone
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDisplayManager
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ShelfInputTest {
    private fun activity(count: Int): MainActivity {
        ShadowDisplayManager.addDisplay("w1240dp-h1080dp")
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        activity.applyLibraryGames(List(count) {
            GameEntry("gc:$it", SystemId.GC, "A$it", "A$it", File("$it.rvz"))
        })
        return activity
    }

    private fun move(activity: MainActivity, x: Float, y: Float = 0f) {
        val event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_MOVE, x, y, 0)
        event.source = InputDevice.SOURCE_JOYSTICK
        try { assertTrue(activity.onGenericMotionEvent(event)) } finally { event.recycle() }
    }

    @Test fun smallDriftDoesNothingAndReleaseOrFocusLossStopsHeldInput() {
        val activity = activity(50)
        val shelf = activity.activeShelfView!!.controller
        val main = shadowOf(Looper.getMainLooper())
        move(activity, 0.18f)
        assertEquals(0, shelf.selectedIndex)
        move(activity, 0.91f)
        move(activity, 0.86f)
        assertEquals(1, shelf.selectedIndex)
        main.idleFor(Duration.ofMillis(460))
        assertTrue(shelf.selectedIndex > 1)
        move(activity, 0f)
        val stopped = shelf.selectedIndex
        main.idleFor(Duration.ofMillis(600))
        assertEquals(stopped, shelf.selectedIndex)
        move(activity, -1f)
        activity.onWindowFocusChanged(false)
        main.idleFor(Duration.ofMillis(600))
        assertEquals(stopped - 1, shelf.selectedIndex)
        move(activity, 1f)
        activity.launcherState.selectZone(StudioZone.PC)
        main.idleFor(Duration.ofMillis(600))
        assertEquals(stopped, shelf.selectedIndex)
    }

    @Test fun inspectionRotatesWithoutChangingTheSelectedGame() {
        val activity = activity(3)
        val shelf = activity.activeShelfView!!.controller
        activity.onKeyDown(KeyEvent.KEYCODE_BUTTON_Y, null)
        val before = shelf.inspectRotY
        move(activity, 0.8f, 0.6f)
        move(activity, 0f)
        assertNotEquals(before, shelf.inspectRotY)
        activity.onKeyDown(KeyEvent.KEYCODE_DPAD_LEFT, null)
        assertTrue(shelf.isInspecting)
        assertEquals(0, shelf.selectedIndex)
    }

    @Test fun repeatedDpadAcceleratesOnlyOnLongShelves() {
        for (size in listOf(3, 10_000)) {
            val activity = activity(size)
            val before = activity.activeShelfView!!.controller.selectedIndex
            val key = KeyEvent.KEYCODE_DPAD_RIGHT
            activity.onKeyDown(key, KeyEvent(1, 1500, KeyEvent.ACTION_DOWN, key, 18))
            val position = activity.activeShelfView!!.controller.selectedIndex
            assertEquals(if (size == 3) 1 else 15, Math.floorMod(position - before, size))
        }
    }
}

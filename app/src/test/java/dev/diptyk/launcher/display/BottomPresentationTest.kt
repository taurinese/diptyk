package dev.diptyk.launcher.display

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.MotionEvent
import androidx.appcompat.app.AppCompatActivity
import dev.diptyk.launcher.state.LauncherState
import dev.diptyk.launcher.state.StudioZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDisplayManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BottomPresentationTest {

    @Test
    fun `interaction role mounts interaction surface only and destroys it on dismiss`() {
        val secondaryId = ShadowDisplayManager.addDisplay("w1240dp-h1080dp")
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val displayManager = activity.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val secondaryDisplay = displayManager.getDisplay(secondaryId)!!
        val state = LauncherState()

        val presentation = BottomPresentation(
            outerContext = activity,
            display = secondaryDisplay,
            launcherState = state,
            role = DisplaySurfaceRole.INTERACTION,
        )
        presentation.show()

        val host = presentation.interactionHost
        assertNotNull(host)
        assertNotNull(presentation.shelfView)
        assertNotNull(presentation.consoleSwitcherView)
        assertNotNull(presentation.laptopZoneView)
        assertNull(presentation.studioView)

        presentation.dismiss()
        assertTrue(host!!.isDestroyed)
        assertNull(presentation.interactionHost)
        assertNull(presentation.shelfView)
    }

    @Test
    fun `studio role mounts TopStudioView only and forwards zone touch callbacks`() {
        val secondaryId = ShadowDisplayManager.addDisplay("w1240dp-h1080dp")
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val displayManager = activity.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val secondaryDisplay = displayManager.getDisplay(secondaryId)!!
        val state = LauncherState()
        state.selectConsole("snes")
        state.selectZone(StudioZone.PC)
        val tappedZones = mutableListOf<StudioZone>()

        val presentation = BottomPresentation(
            outerContext = activity,
            display = secondaryDisplay,
            launcherState = state,
            role = DisplaySurfaceRole.STUDIO,
            onSelectZone = { zone ->
                tappedZones.add(zone)
                state.selectZone(zone)
            },
        )
        presentation.show()

        val studio = presentation.studioView!!
        assertNotNull(studio)
        assertEquals("studio/snes_pc.webp", studio.currentAssetPath)
        assertNull(presentation.interactionHost)
        assertNull(presentation.shelfView)
        assertNull(presentation.consoleSwitcherView)
        assertNull(presentation.laptopZoneView)

        // Tap TV hit zone on Display 4 TopStudioView (x=0.25, y=0.60)
        studio.layout(0, 0, 1240, 1080)
        val up = MotionEvent.obtain(0L, 10L, MotionEvent.ACTION_UP, 310f, 648f, 0)
        studio.dispatchTouchEvent(up)
        up.recycle()
        assertEquals(listOf(StudioZone.TV), tappedZones)
        assertEquals(StudioZone.TV, state.uiState.value.activeZone)

        presentation.renderStudio("gc", StudioZone.TV)
        assertEquals("studio/gc_tv.webp", presentation.studioView?.currentAssetPath)

        presentation.dismiss()
        assertNull(presentation.studioView)
    }
}

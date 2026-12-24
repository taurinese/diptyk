package dev.diptyk.launcher.display

import android.content.Context
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.state.LauncherSettings
import dev.diptyk.launcher.state.StudioZone
import dev.diptyk.launcher.ui.LaptopAction
import dev.diptyk.launcher.ui.ShelfFilterMode
import dev.diptyk.launcher.ui.TopStudioView
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDisplayManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DualDisplayLifecycleTest {

    @Test
    fun `MainActivity launches cleanly without secondary display and survives display removal`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        assertNotNull(activity.launcherState)
        assertFalse(activity.launcherState.uiState.value.secondaryDisplayConnected)
        assertEquals(DisplaySurfaceRole.STUDIO, activity.currentPrimaryRole)
        assertNull(activity.currentSecondaryRole)
        assertNotNull(activity.activeTopStudioView)
        assertNull(activity.activeInteractionHost)

        // Simulate secondary display disconnect (e.g., clamshell closed / Display 4 removed)
        activity.handleDisplayRemoved(displayId = 4)
        assertFalse(activity.launcherState.uiState.value.secondaryDisplayConnected)

        controller.pause().stop().destroy()
    }

    @Test
    fun `live swap exchanges TopStudioView and interaction surface across displays without duplicate renderers or restart`() {
        ShadowDisplayManager.addDisplay("w1240dp-h1080dp")
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        // Default: Primary = STUDIO, Secondary = INTERACTION
        assertTrue(activity.launcherState.uiState.value.secondaryDisplayConnected)
        assertEquals(DisplaySurfaceRole.STUDIO, activity.currentPrimaryRole)
        assertEquals(DisplaySurfaceRole.INTERACTION, activity.currentSecondaryRole)
        assertTrue(activity.primaryRootView.getChildAt(0) is TopStudioView)
        assertNotNull(activity.activePresentation?.interactionHost)
        assertNull(activity.activePresentation?.studioView)

        val initialInteractionHost = activity.activeInteractionHost!!
        assertEquals(1, activity.liveInteractionHostCount)

        // Navigate to PC zone and trigger SWAP_SCREENS via controller input
        activity.launcherState.selectZone(StudioZone.PC)
        val swapIndex = LaptopAction.SWAP_SCREENS.ordinal
        repeat(swapIndex) {
            assertTrue(activity.onKeyDown(KeyEvent.KEYCODE_DPAD_DOWN, null))
        }
        assertTrue(activity.onKeyDown(KeyEvent.KEYCODE_BUTTON_A, null))

        // After swap: Primary = INTERACTION, Secondary = STUDIO
        assertTrue(LauncherSettings(activity).swapScreens)
        assertFalse(activity.isFinishing)
        assertFalse(activity.isDestroyed)
        assertEquals(DisplaySurfaceRole.INTERACTION, activity.currentPrimaryRole)
        assertEquals(DisplaySurfaceRole.STUDIO, activity.currentSecondaryRole)
        assertTrue(initialInteractionHost.isDestroyed)
        assertEquals(1, activity.liveInteractionHostCount)

        val swappedInteractionHost = activity.activeInteractionHost!!
        assertNotSame(initialInteractionHost, swappedInteractionHost)
        assertSame(swappedInteractionHost.rootView, activity.primaryRootView.getChildAt(0))
        assertTrue(swappedInteractionHost.isStarted)
        assertEquals(swapIndex, swappedInteractionHost.laptopZoneView.focusedIndex)

        val secondaryPresentation = activity.activePresentation!!
        assertTrue(secondaryPresentation.isShowing)
        assertNull(secondaryPresentation.interactionHost)
        assertNotNull(secondaryPresentation.studioView)
        assertEquals("studio/gc_pc.webp", secondaryPresentation.studioView?.currentAssetPath)

        // Toggle SWAP_SCREENS back via controller A button (focus preserved on SWAP_SCREENS)
        assertTrue(activity.onKeyDown(KeyEvent.KEYCODE_BUTTON_A, null))

        assertFalse(LauncherSettings(activity).swapScreens)
        assertEquals(DisplaySurfaceRole.STUDIO, activity.currentPrimaryRole)
        assertEquals(DisplaySurfaceRole.INTERACTION, activity.currentSecondaryRole)
        assertTrue(swappedInteractionHost.isDestroyed)
        assertEquals(1, activity.liveInteractionHostCount)
        assertTrue(activity.primaryRootView.getChildAt(0) is TopStudioView)
        assertNotNull(activity.activePresentation?.interactionHost)
        assertNull(activity.activePresentation?.studioView)

        controller.pause().stop().destroy()
    }

    @Test
    fun `controllers and callbacks stay functional while screens are swapped`() {
        ShadowDisplayManager.addDisplay("w1240dp-h1080dp")
        val appContext = ApplicationProvider.getApplicationContext<Context>()
        LauncherSettings(appContext).swapScreens = true

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        // Persisted swap starts directly with INTERACTION on primary and STUDIO on secondary
        assertEquals(DisplaySurfaceRole.INTERACTION, activity.currentPrimaryRole)
        assertEquals(DisplaySurfaceRole.STUDIO, activity.currentSecondaryRole)
        assertEquals(1, activity.liveInteractionHostCount)
        assertEquals("studio/gc_shelf.webp", activity.activePresentation?.studioView?.currentAssetPath)

        // Shelf controller works via Odin Controller keys on primary display
        activity.activeShelfView!!.setGames(
            listOf(
                GameEntry("gc:Metroid Prime", SystemId.GC, "Metroid Prime", "Metroid Prime", File("/sdcard/ROMs/gc/Metroid Prime.rvz")),
                GameEntry("gc:Wind Waker", SystemId.GC, "Wind Waker", "Wind Waker", File("/sdcard/ROMs/gc/Wind Waker.rvz")),
            ),
        )
        assertTrue(activity.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, null))
        assertEquals(1, activity.activeShelfView!!.controller.selectedIndex)
        assertTrue(activity.onKeyDown(KeyEvent.KEYCODE_BUTTON_Y, null))
        assertTrue(activity.activeShelfView!!.controller.isInspecting)
        assertTrue(activity.onKeyDown(KeyEvent.KEYCODE_BUTTON_B, null))
        assertFalse(activity.activeShelfView!!.controller.isInspecting)
        assertTrue(activity.onKeyDown(KeyEvent.KEYCODE_BUTTON_R2, null))
        assertEquals(ShelfFilterMode.FAVORITES, activity.activeShelfView!!.filterMode)
        assertTrue(activity.onKeyDown(KeyEvent.KEYCODE_BUTTON_L2, null))
        assertEquals(ShelfFilterMode.ALL, activity.activeShelfView!!.filterMode)

        // Touching PC hit zone on secondary TopStudioView switches primary InteractionSurfaceHost to PC
        val secondaryStudio = activity.activePresentation!!.studioView!!
        secondaryStudio.layout(0, 0, 1240, 1080)
        val pcTap = MotionEvent.obtain(0L, 10L, MotionEvent.ACTION_UP, 930f, 702f, 0)
        secondaryStudio.dispatchTouchEvent(pcTap)
        pcTap.recycle()
        assertEquals(StudioZone.PC, activity.launcherState.uiState.value.activeZone)
        assertEquals("studio/gc_pc.webp", secondaryStudio.currentAssetPath)

        // Switch to TV zone via L1 -> updates secondary TopStudioView and primary ConsoleSwitcherView
        assertTrue(activity.onKeyDown(KeyEvent.KEYCODE_BUTTON_L1, null))
        assertEquals(StudioZone.SHELF, activity.launcherState.uiState.value.activeZone)
        assertTrue(activity.onKeyDown(KeyEvent.KEYCODE_BUTTON_L1, null))
        assertEquals(StudioZone.TV, activity.launcherState.uiState.value.activeZone)
        assertEquals("studio/gc_tv.webp", activity.activePresentation?.studioView?.currentAssetPath)

        // Select next console (Wii) via D-Pad Right + A -> updates LauncherState and secondary TopStudioView
        assertTrue(activity.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, null))
        assertTrue(activity.onKeyDown(KeyEvent.KEYCODE_BUTTON_A, null))
        assertEquals("wii", activity.launcherState.uiState.value.activeConsoleId)
        assertEquals("studio/wii_tv.webp", activity.activePresentation?.studioView?.currentAssetPath)

        controller.pause().stop().destroy()
    }

    @Test
    fun `secondary display disconnect and reconnect preserves swapped primary interaction host without loops`() {
        val secondaryId = ShadowDisplayManager.addDisplay("w1240dp-h1080dp")
        val appContext = ApplicationProvider.getApplicationContext<Context>()
        LauncherSettings(appContext).swapScreens = true

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        val primaryHost = activity.activeInteractionHost!!
        val initialPresentation = activity.activePresentation!!

        // Repeated attach/change events and unrelated display removal must be strict no-ops
        activity.attachSecondaryDisplayIfAvailable()
        activity.handleDisplayChanged(secondaryId)
        activity.handleDisplayChanged(0)
        activity.handleDisplayRemoved(displayId = 999)
        assertSame(initialPresentation, activity.activePresentation)
        assertSame(primaryHost, activity.activeInteractionHost)
        assertEquals(1, activity.liveInteractionHostCount)

        // Secondary display disconnects: STUDIO presentation dismissed, primary INTERACTION host stays intact
        ShadowDisplayManager.removeDisplay(secondaryId)
        activity.handleDisplayRemoved(secondaryId)
        assertFalse(activity.launcherState.uiState.value.secondaryDisplayConnected)
        assertNull(activity.activePresentation)
        assertNull(activity.currentSecondaryRole)
        assertSame(primaryHost, activity.activeInteractionHost)
        assertFalse(primaryHost.isDestroyed)
        assertEquals(1, activity.liveInteractionHostCount)

        // Secondary display reconnects: STUDIO presentation re-attaches without recreating primary INTERACTION host
        val reconnectedId = ShadowDisplayManager.addDisplay("w1240dp-h1080dp")
        activity.attachSecondaryDisplayIfAvailable()
        assertTrue(activity.launcherState.uiState.value.secondaryDisplayConnected)
        assertEquals(DisplaySurfaceRole.STUDIO, activity.currentSecondaryRole)
        assertEquals(reconnectedId, activity.activePresentation?.display?.displayId)
        assertSame(primaryHost, activity.activeInteractionHost)
        assertEquals(1, activity.liveInteractionHostCount)

        // Activity stop/start pauses and resumes primary interaction host, and destroy cleans it up
        controller.pause().stop()
        assertFalse(primaryHost.isStarted)
        assertFalse(primaryHost.isDestroyed)
        assertNull(activity.activePresentation)

        controller.start().resume()
        assertTrue(primaryHost.isStarted)
        assertNotNull(activity.activePresentation?.studioView)
        assertEquals(1, activity.liveInteractionHostCount)

        controller.pause().stop().destroy()
        assertTrue(primaryHost.isDestroyed)
    }

    @Test
    fun `unswapped secondary display disconnect destroys old interaction host and reconnects cleanly`() {
        val secondaryId = ShadowDisplayManager.addDisplay("w1240dp-h1080dp")
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        val primaryStudio = activity.activeTopStudioView!!
        val initialSecondaryHost = activity.activeInteractionHost!!
        assertEquals(1, activity.liveInteractionHostCount)

        ShadowDisplayManager.removeDisplay(secondaryId)
        activity.handleDisplayRemoved(secondaryId)
        assertTrue(initialSecondaryHost.isDestroyed)
        assertEquals(0, activity.liveInteractionHostCount)
        assertSame(primaryStudio, activity.activeTopStudioView)

        val reconnectedId = ShadowDisplayManager.addDisplay("w1240dp-h1080dp")
        activity.attachSecondaryDisplayIfAvailable()
        assertTrue(activity.launcherState.uiState.value.secondaryDisplayConnected)
        assertEquals(reconnectedId, activity.activePresentation?.display?.displayId)
        assertEquals(DisplaySurfaceRole.INTERACTION, activity.currentSecondaryRole)
        assertNotSame(initialSecondaryHost, activity.activeInteractionHost)
        assertEquals(1, activity.liveInteractionHostCount)
        assertSame(primaryStudio, activity.activeTopStudioView)

        controller.pause().stop().destroy()
    }

    @Test fun startAndTouchOpenLibraryBrowser() {
        ShadowDisplayManager.addDisplay("w1240dp-h1080dp")
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertTrue(activity.onKeyDown(KeyEvent.KEYCODE_BUTTON_START, null))
        val first = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        assertTrue(first is dev.diptyk.launcher.ui.LibraryBrowser)
        first.dismiss()
        val buttons = arrayListOf<android.view.View>()
        activity.activeShelfView!!.findViewsWithText(buttons, activity.getString(dev.diptyk.launcher.R.string.shelf_library), android.view.View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
        assertTrue(buttons.single { it.contentDescription == activity.getString(dev.diptyk.launcher.R.string.shelf_library) }.performClick())
        val second = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        assertNotSame(first, second)
        assertTrue(second is dev.diptyk.launcher.ui.LibraryBrowser)
        second.dismiss()
        controller.pause().stop().destroy()
    }

    @Test
    fun consoleFilterOnPresentationRespondsOnceAndSurvivesBackup() {
        ShadowDisplayManager.addDisplay("w1240dp-h1080dp")
        val owner = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = owner.get()
        activity.applyLibraryGames(listOf(GameEntry("ps2:a", SystemId.PS2, "A", "A", File("a.chd"))))
        activity.launcherState.selectZone(StudioZone.TV)
        val key = KeyEvent.KEYCODE_BUTTON_X
        assertTrue(activity.onKeyDown(key, null))
        assertTrue(activity.onKeyDown(key, KeyEvent(1L, 2L, KeyEvent.ACTION_DOWN, key, 1)))
        assertEquals("ps2", activity.launcherState.uiState.value.activeConsoleId)
        val prefs = activity.getSharedPreferences(dev.diptyk.launcher.state.ConsolePreferences.DEFAULT_PREFS_NAME, 0)
        val backup = dev.diptyk.launcher.backup.SettingsBackup(activity)
        val saved = backup.exportJson()
        prefs.edit().remove("hide_empty_consoles").apply()
        backup.importJson(saved)
        assertTrue(prefs.getBoolean("hide_empty_consoles", false))
        owner.pause().stop().destroy()
    }
}

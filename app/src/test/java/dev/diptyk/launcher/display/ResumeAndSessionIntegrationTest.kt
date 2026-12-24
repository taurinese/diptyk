package dev.diptyk.launcher.display

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.state.LibraryMetadataStore
import dev.diptyk.launcher.state.StudioZone
import dev.diptyk.launcher.ui.LaptopAction
import dev.diptyk.launcher.ui.ShelfFilterMode
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDisplayManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ResumeAndSessionIntegrationTest {
    private val gcA = GameEntry("gc:a", SystemId.GC, "Animal Crossing", "Animal Crossing", File("/sdcard/ROMs/gc/a.rvz"))
    private val gcB = GameEntry("gc:b", SystemId.GC, "Metroid Prime", "Metroid Prime", File("/sdcard/ROMs/gc/b.rvz"))
    private val gcC = GameEntry("gc:c", SystemId.GC, "Wind Waker", "Wind Waker", File("/sdcard/ROMs/gc/c.rvz"))
    private val ps2A = GameEntry("ps2:a", SystemId.PS2, "ICO", "ICO", File("/sdcard/ROMs/ps2/ico.chd"))
    private val ps2B = GameEntry("ps2:b", SystemId.PS2, "Shadow of the Colossus", "SOTC", File("/sdcard/ROMs/ps2/sotc.chd"))

    @Before
    fun setUp() {
        ShadowDisplayManager.addDisplay("w1240dp-h1080dp")
    }
    @Test
    fun `restores per-console shelf filter and selected game across switches, rescans, and restarts`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val meta = LibraryMetadataStore(app)
        meta.toggleFavorite(gcB.id)
        meta.toggleFavorite(gcC.id)

        val controller1 = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity1 = controller1.get()
        activity1.applyLibraryGames(listOf(gcB, gcC, ps2A, ps2B))

        // On GC: switch to FAVORITES and select Wind Waker (gcC)
        assertTrue(activity1.onKeyDown(KeyEvent.KEYCODE_BUTTON_R2, null))
        assertEquals(ShelfFilterMode.FAVORITES, activity1.activeShelfView!!.filterMode)
        assertTrue(activity1.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, null))
        assertEquals(gcC.id, activity1.activeShelfView!!.controller.selectedGame?.id)

        // Rescan inserts gcA before gcB/gcC (and marks gcA favorite) -> gcC must stay selected
        meta.toggleFavorite(gcA.id)
        activity1.applyLibraryGames(listOf(gcA, gcB, gcC, ps2A, ps2B))
        assertEquals(gcC.id, activity1.activeShelfView!!.controller.selectedGame?.id)
        assertEquals(2, activity1.activeShelfView!!.controller.selectedIndex)

        // Switch console to PS2 via TV zone -> defaults to ALL and ps2A, then select ps2B
        activity1.launcherState.selectConsole("ps2")
        assertEquals(ShelfFilterMode.ALL, activity1.activeShelfView!!.filterMode)
        assertEquals(ps2A.id, activity1.activeShelfView!!.controller.selectedGame?.id)
        assertTrue(activity1.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, null))
        assertEquals(ps2B.id, activity1.activeShelfView!!.controller.selectedGame?.id)

        // Switch back to GC -> restores FAVORITES and gcC
        activity1.launcherState.selectConsole("gc")
        assertEquals(ShelfFilterMode.FAVORITES, activity1.activeShelfView!!.filterMode)
        assertEquals(gcC.id, activity1.activeShelfView!!.controller.selectedGame?.id)

        controller1.pause().stop().destroy()

        // Full activity restart -> restores GC filter (FAVORITES) and gcC once games load
        val controller2 = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity2 = controller2.get()
        assertEquals(ShelfFilterMode.FAVORITES, activity2.activeShelfView!!.filterMode)
        activity2.applyLibraryGames(listOf(gcA, gcB, gcC, ps2A, ps2B))
        assertEquals(gcC.id, activity2.activeShelfView!!.controller.selectedGame?.id)

        // Switching to PS2 after restart also restores ps2B
        activity2.launcherState.selectConsole("ps2")
        assertEquals(ShelfFilterMode.ALL, activity2.activeShelfView!!.filterMode)
        assertEquals(ps2B.id, activity2.activeShelfView!!.controller.selectedGame?.id)

        controller2.pause().stop().destroy()
    }
}

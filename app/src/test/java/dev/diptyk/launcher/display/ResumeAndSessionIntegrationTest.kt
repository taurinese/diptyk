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
import dev.diptyk.launcher.state.SessionClock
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

    private class MutableClock(
        var elapsedMs: Long = 100_000L,
        var wallMs: Long = 1_700_000_000_000L,
        var bootCount: Int = 4,
    ) : SessionClock {
        override fun elapsedRealtimeMs(): Long = elapsedMs
        override fun wallTimeMs(): Long = wallMs
        override fun bootCount(): Int = bootCount
    }

    private lateinit var clock: MutableClock

    private val gcA = GameEntry("gc:a", SystemId.GC, "Animal Crossing", "Animal Crossing", File("/sdcard/ROMs/gc/a.rvz"))
    private val gcB = GameEntry("gc:b", SystemId.GC, "Metroid Prime", "Metroid Prime", File("/sdcard/ROMs/gc/b.rvz"))
    private val gcC = GameEntry("gc:c", SystemId.GC, "Wind Waker", "Wind Waker", File("/sdcard/ROMs/gc/c.rvz"))
    private val ps2A = GameEntry("ps2:a", SystemId.PS2, "ICO", "ICO", File("/sdcard/ROMs/ps2/ico.chd"))
    private val ps2B = GameEntry("ps2:b", SystemId.PS2, "Shadow of the Colossus", "SOTC", File("/sdcard/ROMs/ps2/sotc.chd"))

    @Before
    fun setUp() {
        clock = MutableClock()
        MainActivity.sessionClockFactory = { clock }
        ShadowDisplayManager.addDisplay("w1240dp-h1080dp")
    }

    @After
    fun tearDown() {
        MainActivity.sessionClockFactory = { SessionClock.system(it) }
    }

    private fun registerDolphin(app: Application) {
        val component = ComponentName("org.dolphinemu.dolphinemu", "org.dolphinemu.dolphinemu.ui.main.MainActivity")
        val pm = shadowOf(app.packageManager)
        pm.addActivityIfNotPresent(component)
        pm.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN))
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

    @Test
    fun `persists estimated session across process death and discards session after reboot`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        registerDolphin(app)

        // Launch gcB
        val controller1 = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity1 = controller1.get()
        activity1.applyLibraryGames(listOf(gcB, gcC))
        assertTrue(activity1.onKeyDown(KeyEvent.KEYCODE_BUTTON_A, null))
        assertNotNull(shadowOf(app).nextStartedActivity)

        // Simulate process death while user plays for 18 minutes and wall clock shifts backwards
        controller1.pause().stop().destroy()
        clock.elapsedMs += 18 * 60_000L
        clock.wallMs -= 3_600_000L

        // Activity recreated -> onResume finishes persisted session using elapsedRealtime
        val controller2 = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity2 = controller2.get()
        val metadata = LibraryMetadataStore(app)
        assertEquals(18 * 60_000L, metadata.playtimeMs(gcB.id))

        // Repeated pause/resume must not double-count
        controller2.pause().resume()
        assertEquals(18 * 60_000L, metadata.playtimeMs(gcB.id))

        // Launch gcC, then simulate device reboot (bootCount increments + elapsedRealtime higher)
        activity2.applyLibraryGames(listOf(gcB, gcC))
        assertTrue(activity2.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, null))
        assertTrue(activity2.onKeyDown(KeyEvent.KEYCODE_BUTTON_A, null))
        controller2.pause().stop().destroy()

        clock.bootCount += 1
        clock.elapsedMs += 30 * 60_000L

        val controller3 = Robolectric.buildActivity(MainActivity::class.java).setup()
        assertEquals(0L, metadata.playtimeMs(gcC.id))
        controller3.pause().stop().destroy()
    }

    @Test
    fun `LaptopAction RESUME relaunches last played game and handles empty history gracefully`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        registerDolphin(app)

        val controller1 = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity1 = controller1.get()
        activity1.applyLibraryGames(listOf(gcB, gcC, ps2A))

        // Navigate to PC zone and trigger RESUME before any game has been launched -> no crash, no launch
        activity1.launcherState.selectZone(StudioZone.PC)
        val resumeIndex = LaptopAction.RESUME.ordinal
        repeat(resumeIndex) {
            assertTrue(activity1.onKeyDown(KeyEvent.KEYCODE_DPAD_DOWN, null))
        }
        assertTrue(activity1.onKeyDown(KeyEvent.KEYCODE_BUTTON_A, null))
        assertEquals(null, shadowOf(app).nextStartedActivity)

        // Launch gcC from shelf
        activity1.launcherState.selectZone(StudioZone.SHELF)
        assertTrue(activity1.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, null))
        assertEquals(gcC.id, activity1.activeShelfView!!.controller.selectedGame?.id)
        assertTrue(activity1.onKeyDown(KeyEvent.KEYCODE_BUTTON_A, null))
        val firstLaunch = shadowOf(app).nextStartedActivity
        assertNotNull(firstLaunch)
        assertEquals(gcC.romFile.absolutePath, firstLaunch.getStringExtra("AutoStartFile"))

        // Switch away to PS2, restart activity, and trigger LaptopAction.RESUME
        activity1.launcherState.selectConsole("ps2")
        controller1.pause().stop().destroy()

        clock.elapsedMs += 5 * 60_000L
        val controller2 = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity2 = controller2.get()
        activity2.applyLibraryGames(listOf(gcB, gcC, ps2A))
        activity2.launcherState.selectZone(StudioZone.PC)
        repeat(resumeIndex) {
            assertTrue(activity2.onKeyDown(KeyEvent.KEYCODE_DPAD_DOWN, null))
        }
        assertTrue(activity2.onKeyDown(KeyEvent.KEYCODE_BUTTON_A, null))

        val resumedLaunch = shadowOf(app).nextStartedActivity
        assertNotNull(resumedLaunch)
        assertEquals(gcC.romFile.absolutePath, resumedLaunch.getStringExtra("AutoStartFile"))
        assertEquals("gc", activity2.launcherState.uiState.value.activeConsoleId)
        assertEquals(gcC.id, activity2.activeShelfView!!.controller.selectedGame?.id)

        // If the last played ROM disappears from the library, RESUME reports missing gracefully without launching another game
        activity2.applyLibraryGames(listOf(gcB, ps2A))
        activity2.launcherState.selectZone(StudioZone.PC)
        assertTrue(activity2.onKeyDown(KeyEvent.KEYCODE_BUTTON_A, null))
        assertEquals(null, shadowOf(app).nextStartedActivity)

        controller2.pause().stop().destroy()
    }
}

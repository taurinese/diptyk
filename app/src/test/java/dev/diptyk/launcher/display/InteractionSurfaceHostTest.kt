package dev.diptyk.launcher.display

import android.content.Context
import android.view.View
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.state.StudioZone
import dev.diptyk.launcher.ui.LaptopAction
import dev.diptyk.launcher.ui.ShelfFilterMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class InteractionSurfaceHostTest {

    @Test
    fun `hosts shelf, console switcher, and laptop zone and toggles visibility per zone`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val actions = mutableListOf<LaptopAction>()
        val selectedConsoles = mutableListOf<String>()

        val host = InteractionSurfaceHost(
            context = context,
            initialConsoleId = "gc",
            initialZone = StudioZone.SHELF,
            callbacks = InteractionCallbacks(
                onSelectConsole = { selectedConsoles.add(it) },
                onLaptopAction = { actions.add(it) },
            ),
        )

        assertEquals(3, host.rootView.childCount)
        assertEquals(View.VISIBLE, host.shelfView.visibility)
        assertEquals(View.GONE, host.consoleSwitcherView.visibility)
        assertEquals(View.GONE, host.laptopZoneView.visibility)

        host.showZone(StudioZone.TV)
        assertEquals(View.GONE, host.shelfView.visibility)
        assertEquals(View.VISIBLE, host.consoleSwitcherView.visibility)
        assertEquals(View.GONE, host.laptopZoneView.visibility)

        host.consoleSwitcherView.confirmSelection()
        assertEquals(listOf("gc"), selectedConsoles)

        host.showZone(StudioZone.PC)
        assertEquals(View.GONE, host.shelfView.visibility)
        assertEquals(View.GONE, host.consoleSwitcherView.visibility)
        assertEquals(View.VISIBLE, host.laptopZoneView.visibility)

        host.laptopZoneView.confirmAction()
        assertEquals(listOf(LaptopAction.MOONLIGHT), actions)

        host.onDestroy()
        assertTrue(host.isDestroyed)
        assertFalse(host.isStarted)
    }

    @Test
    fun `lifecycle start, stop, destroy is idempotent and snapshot restores UI state`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val host1 = InteractionSurfaceHost(
            context = context,
            initialConsoleId = "gc",
            initialZone = StudioZone.PC,
            callbacks = InteractionCallbacks(),
        )

        host1.onStart()
        assertTrue(host1.isStarted)
        host1.shelfView.setFilterMode(ShelfFilterMode.FAVORITES)
        host1.laptopZoneView.moveFocus(LaptopAction.SWAP_SCREENS.ordinal)

        val snapshot = host1.captureSnapshot()
        assertEquals(ShelfFilterMode.FAVORITES, snapshot.shelfFilterMode)
        assertEquals(LaptopAction.SWAP_SCREENS.ordinal, snapshot.laptopFocusedIndex)

        host1.onStop()
        assertFalse(host1.isStarted)
        assertFalse(host1.isDestroyed)

        host1.onDestroy()
        assertTrue(host1.isDestroyed)
        host1.onStart()
        assertFalse(host1.isStarted)

        val host2 = InteractionSurfaceHost(
            context = context,
            initialConsoleId = "gc",
            initialZone = StudioZone.PC,
            callbacks = InteractionCallbacks(),
        )
        host2.restoreSnapshot(snapshot)
        assertEquals(ShelfFilterMode.FAVORITES, host2.shelfView.filterMode)
        assertEquals(LaptopAction.SWAP_SCREENS.ordinal, host2.laptopZoneView.focusedIndex)
        host2.onDestroy()
    }
}

package dev.diptyk.launcher.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherStateTest {

    @Test
    fun `initial state starts on SHELF with gc console and no secondary display`() {
        val store = LauncherState()
        val ui = store.uiState.value

        assertEquals(StudioZone.SHELF, ui.activeZone)
        assertEquals("gc", ui.activeConsoleId)
        assertFalse(ui.secondaryDisplayConnected)
    }

    @Test
    fun `selectZone updates activeZone`() {
        val store = LauncherState()

        store.selectZone(StudioZone.TV)
        assertEquals(StudioZone.TV, store.uiState.value.activeZone)

        store.selectZone(StudioZone.PC)
        assertEquals(StudioZone.PC, store.uiState.value.activeZone)
    }

    @Test
    fun `cycleZone wraps cleanly forward and backward`() {
        val store = LauncherState()
        store.selectZone(StudioZone.TV)

        store.cycleZone(1)
        assertEquals(StudioZone.SHELF, store.uiState.value.activeZone)

        store.cycleZone(1)
        assertEquals(StudioZone.PC, store.uiState.value.activeZone)

        store.cycleZone(1)
        assertEquals(StudioZone.TV, store.uiState.value.activeZone)

        store.cycleZone(-1)
        assertEquals(StudioZone.PC, store.uiState.value.activeZone)
    }

    @Test
    fun `selectConsole ignores blank ids and updates valid ids`() {
        val store = LauncherState()

        store.selectConsole("   ")
        assertEquals("gc", store.uiState.value.activeConsoleId)

        store.selectConsole("switch")
        assertEquals("switch", store.uiState.value.activeConsoleId)
    }

    @Test
    fun `setSecondaryDisplayConnected tracks display state`() {
        val store = LauncherState()

        store.setSecondaryDisplayConnected(true)
        assertTrue(store.uiState.value.secondaryDisplayConnected)

        store.setSecondaryDisplayConnected(false)
        assertFalse(store.uiState.value.secondaryDisplayConnected)
    }
}

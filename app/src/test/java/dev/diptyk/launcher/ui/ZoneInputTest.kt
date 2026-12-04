package dev.diptyk.launcher.ui

import android.view.KeyEvent
import dev.diptyk.launcher.state.LauncherState
import dev.diptyk.launcher.state.StudioZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoneInputTest {

    @Test
    fun `R1 cycles active zone forward with wraparound`() {
        val state = LauncherState() // starts on SHELF
        val handler = ZoneInputHandler(state)

        assertTrue(handler.onKeyDown(KeyEvent.KEYCODE_BUTTON_R1))
        assertEquals(StudioZone.PC, state.uiState.value.activeZone)

        assertTrue(handler.onKeyDown(KeyEvent.KEYCODE_BUTTON_R1))
        assertEquals(StudioZone.TV, state.uiState.value.activeZone)

        assertTrue(handler.onKeyDown(KeyEvent.KEYCODE_BUTTON_R1))
        assertEquals(StudioZone.SHELF, state.uiState.value.activeZone)
    }

    @Test
    fun `L1 cycles active zone backward with wraparound`() {
        val state = LauncherState() // starts on SHELF
        val handler = ZoneInputHandler(state)

        assertTrue(handler.onKeyDown(KeyEvent.KEYCODE_BUTTON_L1))
        assertEquals(StudioZone.TV, state.uiState.value.activeZone)

        assertTrue(handler.onKeyDown(KeyEvent.KEYCODE_BUTTON_L1))
        assertEquals(StudioZone.PC, state.uiState.value.activeZone)
    }

    @Test
    fun `unrelated keycodes are not consumed and do not mutate state`() {
        val state = LauncherState()
        val handler = ZoneInputHandler(state)

        assertFalse(handler.onKeyDown(KeyEvent.KEYCODE_VOLUME_UP))
        assertFalse(handler.onKeyDown(KeyEvent.KEYCODE_BACK))
        assertEquals(StudioZone.SHELF, state.uiState.value.activeZone)
    }
}

package dev.diptyk.launcher.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry
import dev.diptyk.launcher.state.ConsolePreferences
import dev.diptyk.launcher.state.LauncherState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ConsoleSwitcherTest {

    @Test
    fun `ConsolePreferences defaults to gc and persists selected console across restarts`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs1 = ConsolePreferences(context, "test_diptyk_prefs_1")
        assertEquals("gc", prefs1.loadActiveConsoleId())

        prefs1.saveActiveConsoleId("switch")

        val prefs2 = ConsolePreferences(context, "test_diptyk_prefs_1")
        assertEquals("switch", prefs2.loadActiveConsoleId())
    }

    @Test
    fun `ConsoleSwitcherView navigates with D-Pad up and down and confirms selection with A`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val state = LauncherState()
        val prefs = ConsolePreferences(context, "test_diptyk_prefs_2")
        val selected = mutableListOf<String>()

        val view = ConsoleSwitcherView(context) { consoleId ->
            selected.add(consoleId)
            state.selectConsole(consoleId)
            prefs.saveActiveConsoleId(consoleId)
        }

        assertEquals(SystemRegistry.all.size, view.systems.size)
        assertEquals(0, view.focusedIndex)

        // Move down to Wii (1), PS2 (2), PSX (3), Switch (4)
        repeat(4) { view.moveFocus(1) }
        assertEquals(SystemId.SWITCH, view.focusedSystem.id)

        // Confirm with button A
        view.confirmSelection()
        assertEquals(listOf("switch"), selected)
        assertEquals("switch", state.uiState.value.activeConsoleId)
        assertEquals("switch", prefs.loadActiveConsoleId())

        // Wrap upward from index 0 to last system
        view.setActiveConsoleId("gc")
        assertEquals(0, view.focusedIndex)
        view.moveFocus(-1)
        assertEquals(SystemRegistry.all.lastIndex, view.focusedIndex)
    }

    @Test
    fun `ConsoleGameFilter filters games by activeConsoleId immediately`() {
        val games = listOf(
            GameEntry("gc:Metroid Prime", SystemId.GC, "Metroid Prime", "Metroid Prime", File("/sdcard/ROMs/gc/Metroid Prime.rvz")),
            GameEntry("switch:Zelda TOTK", SystemId.SWITCH, "Zelda TOTK", "Zelda TOTK", File("/sdcard/ROMs/switch/Zelda TOTK.nsp")),
            GameEntry("ps2:SOTC", SystemId.PS2, "Shadow of the Colossus", "SOTC", File("/sdcard/ROMs/ps2/SOTC.chd")),
        )

        val gcGames = ConsoleGameFilter.filterByConsole(games, "gc")
        assertEquals(1, gcGames.size)
        assertEquals(SystemId.GC, gcGames.first().systemId)

        val switchGames = ConsoleGameFilter.filterByConsole(games, "switch")
        assertEquals(1, switchGames.size)
        assertEquals("Zelda TOTK", switchGames.first().title)

        val emptyGames = ConsoleGameFilter.filterByConsole(games, "snes")
        assertTrue(emptyGames.isEmpty())
    }

    @Test
    fun `ConsoleSwitcherView updates game counts per system without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val view = ConsoleSwitcherView(context) {}
        view.setGameCounts(mapOf(SystemId.GC to 3, SystemId.SWITCH to 5))

        assertEquals(3, view.gameCountFor(SystemId.GC))
        assertEquals(5, view.gameCountFor(SystemId.SWITCH))
        assertEquals(0, view.gameCountFor(SystemId.PS2))
    }
}

package dev.diptyk.launcher.ui

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.view.KeyEvent
import android.view.View
import android.widget.CheckBox
import android.widget.TextView
import androidx.core.view.descendants
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.Brand
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry
import dev.diptyk.launcher.state.ConsolePreferences
import dev.diptyk.launcher.state.LauncherLanguage
import dev.diptyk.launcher.state.LauncherState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ConsoleSwitcherTest {

    private fun contextFor(locale: Locale): Context =
        ApplicationProvider.getApplicationContext<Context>()
            .createConfigurationContext(Configuration().apply { setLocale(locale) })

    private fun ConsoleSwitcherView.filterControl() = descendants.filterIsInstance<CheckBox>().single()

    private fun ConsoleSwitcherView.visibleBrands() = descendants.filterIsInstance<TextView>()
        .filter { it.visibility == View.VISIBLE }
        .map { it.text.toString() }
        .filter { name -> SystemRegistry.brands.any { name == it.displayName.uppercase() } }
        .toList()

    @Test
    fun `touch filter is checkable, localized and restored before games arrive`() {
        val context = contextFor(Locale.ENGLISH)
        val counts = mapOf(SystemId.GC to 2, SystemId.PSX to 1)
        val view = ConsoleSwitcherView(context) { error("GC should remain active") }
        view.setGameCounts(counts)
        assertEquals(11, view.systems.size)
        val control = view.filterControl()
        assertTrue(control.isClickable && control.isFocusable)
        assertFalse(control.isChecked)
        assertTrue(control.text.contains("Hide empty consoles"))
        assertTrue(control.text.contains("X"))
        control.performClick()
        assertTrue(control.isChecked)
        assertEquals(listOf("NINTENDO", "SONY"), view.visibleBrands())
        assertEquals(listOf(SystemId.GC), view.systems.map { it.id })
        assertTrue(view.descendants.filterIsInstance<TextView>().any { it.text.endsWith("2 games") })

        LauncherLanguage.FRENCH.save(context)
        val restored = ConsoleSwitcherView(contextFor(Locale.ENGLISH)) {}
        assertTrue(restored.filterControl().isChecked)
        assertTrue(restored.filterControl().text.contains("Masquer les consoles vides"))
        assertEquals(11, restored.systems.size)
        restored.setGameCounts(counts)
        restored.selectBrand(Brand.SONY)
        assertEquals(SystemId.PSX, restored.focusedSystem.id)
        assertTrue(restored.descendants.filterIsInstance<TextView>().any { it.text.endsWith("1 jeu") })
        restored.filterControl().performClick()
        assertEquals(6, restored.visibleBrands().size)
        assertEquals(4, restored.systems.size)
        assertEquals(SystemId.PSX, restored.focusedSystem.id)
        assertFalse(ConsoleSwitcherView(context) {}.filterControl().isChecked)
    }

    @Test
    fun `Odin X toggles once per press and never confirms a still valid selection`() {
        val chosen = mutableListOf<String>()
        val view = ConsoleSwitcherView(contextFor(Locale.ENGLISH)) { chosen.add(it) }
        view.setGameCounts(mapOf(SystemId.GC to 1, SystemId.SWITCH to 4, SystemId.SATURN to 2))
        view.moveFocus(2)
        val key = KeyEvent.KEYCODE_BUTTON_X
        assertTrue(view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key)))
        assertTrue(view.dispatchKeyEvent(KeyEvent(0, 1, KeyEvent.ACTION_DOWN, key, 1)))
        assertTrue(view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key)))
        assertTrue(view.filterControl().isChecked)
        assertEquals(1, view.focusedIndex)
        assertEquals(SystemId.SWITCH, view.focusedSystem.id)
        assertEquals(ConsoleCarouselController.CONSOLE_SPACING, view.controller.targetCameraX, 0.001f)
        assertEquals("gc", view.activeConsoleId)
        assertTrue(chosen.isEmpty())
        view.confirmSelection()
        assertEquals(listOf("switch"), chosen)
        view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        assertEquals(2, view.focusedIndex)
        assertEquals("switch", view.activeConsoleId)
        assertFalse(view.filterControl().isChecked)
    }

    @Test
    fun `Odin A still confirms the console when the accessible checkbox holds keyboard focus`() {
        Robolectric.buildActivity(Activity::class.java).setup().use { activity ->
            val chosen = mutableListOf<String>()
            val view = ConsoleSwitcherView(activity.get()) { chosen.add(it) }
            activity.get().setContentView(view)
            view.measure(
                View.MeasureSpec.makeMeasureSpec(1240, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, 1240, 1080)
            val control = view.filterControl()
            assertTrue(control.height >= 48 * view.resources.displayMetrics.density)
            assertTrue(control.requestFocus())
            view.moveFocus(1)
            view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A))
            view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_A))
            assertEquals(listOf("wii"), chosen)
            assertFalse(control.isChecked)
        }
    }

    @Test
    fun `filter can be switched off before a first positive count and restores all brands`() {
        val view = ConsoleSwitcherView(contextFor(Locale.ENGLISH)) { error("No automatic selection expected") }
        val control = view.filterControl()
        control.performClick()
        assertTrue(control.isChecked)
        assertTrue(view.descendants.filterIsInstance<TextView>().any {
            it.visibility == View.VISIBLE && it.text.contains("Showing all consoles")
        })
        view.cycleBrand(-1)
        assertEquals(Brand.ARCADE, view.activeBrand)
        control.performClick()
        view.setGameCounts(mapOf(SystemId.NES to 2))
        assertEquals(6, view.visibleBrands().size)
        assertEquals(SystemId.ARCADE, view.focusedSystem.id)
        assertEquals("gc", view.activeConsoleId)
    }

    @Test
    fun `saved filter follows library changes without trapping the user or leaving a hidden selection`() {
        val context = contextFor(Locale.ENGLISH)
        context.getSharedPreferences(ConsolePreferences.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean("hide_empty_consoles", true).apply()
        val chosen = mutableListOf<String>()
        lateinit var view: ConsoleSwitcherView
        view = ConsoleSwitcherView(context) {
            chosen.add(it)
            view.setActiveConsoleId(it)
        }
        view.setActiveConsoleId(" PS2 ")
        view.setGameCounts(emptyMap())
        assertEquals(SystemId.PS2, view.focusedSystem.id)
        assertEquals(6, view.visibleBrands().size)
        assertTrue(chosen.isEmpty())

        view.setGameCounts(mapOf(SystemId.PSP to 1, SystemId.NES to 3, SystemId.PS2 to 0))
        assertEquals(listOf("psp"), chosen)
        assertEquals("psp", view.activeConsoleId)
        assertEquals(listOf(SystemId.PSP), view.systems.map { it.id })
        view.setGameCounts(mapOf(SystemId.PSP to 8, SystemId.NES to 3))
        assertEquals(8, view.gameCountFor(SystemId.PSP))
        assertEquals(listOf("psp"), chosen)
        view.setGameCounts(mapOf(SystemId.NES to 1))
        assertEquals(listOf("psp", "nes"), chosen)
        assertEquals("nes", view.activeConsoleId)
        assertEquals(0, view.gameCountFor(SystemId.PSP))
        view.selectBrand(Brand.SONY)
        view.cycleBrand(-1)
        assertEquals(SystemId.NES, view.focusedSystem.id)
        view.setGameCounts(mapOf(SystemId.NES to 0))
        assertEquals(6, view.visibleBrands().size)
        assertTrue(view.filterControl().isChecked)
        view.setGameCounts(mapOf(SystemId.ARCADE to 1))
        assertEquals(listOf("ARCADE"), view.visibleBrands())
        assertEquals("arcade", view.activeConsoleId)
        assertEquals(listOf("psp", "nes", "arcade"), chosen)
    }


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

        // Starts on Nintendo (11 systems): GC (0), Wii (1), Switch (2), ...
        assertEquals(11, view.systems.size)
        assertEquals(0, view.focusedIndex)

        // Scroll horizontally left/right to Switch (index 2 in Nintendo)
        repeat(2) { view.moveFocus(1) }
        assertEquals(SystemId.SWITCH, view.focusedSystem.id)

        // Confirm with button A
        view.confirmSelection()
        assertEquals(listOf("switch"), selected)
        assertEquals("switch", state.uiState.value.activeConsoleId)
        assertEquals("switch", prefs.loadActiveConsoleId())

        // Switch brand to Sony and wrap backward from index 0 to last Sony system (PS Vita)
        view.cycleBrand(1)
        assertEquals(0, view.focusedIndex)
        assertEquals(SystemId.PS2, view.focusedSystem.id)
        view.moveFocus(-1)
        assertEquals(SystemId.PSVITA, view.focusedSystem.id)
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

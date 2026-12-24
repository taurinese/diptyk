package dev.diptyk.launcher.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.CoverCache
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.state.LibraryMetadataStore
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BottomShelfSelectionTest {

    private fun game(id: String, title: String) = GameEntry(
        id = id,
        systemId = SystemId.GC,
        title = title,
        rawFileName = title,
        romFile = File("/sdcard/ROMs/gc/$title.rvz"),
    )

    private fun newShelf(metadata: LibraryMetadataStore? = null): BottomShelfView {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return BottomShelfView(
            context = context,
            coverCache = CoverCache(File(context.cacheDir, "covers_test")),
            onLaunchGame = {},
            metadataStore = metadata,
        )
    }

    @Test
    fun `preserves selected game by id across rescans when games are inserted, removed, or reordered`() {
        val shelf = newShelf()
        val a = game("gc:a", "Animal Crossing")
        val b = game("gc:b", "Luigi's Mansion")
        val c = game("gc:c", "Metroid Prime")
        val d = game("gc:d", "Wind Waker")

        shelf.setGames(listOf(b, c, d))
        shelf.step(1)
        assertEquals("gc:c", shelf.controller.selectedGame?.id)

        // New game inserted before current selection
        shelf.setGames(listOf(a, b, c, d))
        assertEquals("gc:c", shelf.controller.selectedGame?.id)
        assertEquals(2, shelf.controller.selectedIndex)

        // Earlier games removed
        shelf.setGames(listOf(c, d))
        assertEquals("gc:c", shelf.controller.selectedGame?.id)
        assertEquals(0, shelf.controller.selectedIndex)

        // Selected game itself deleted -> clamps safely to remaining item
        shelf.setGames(listOf(d))
        assertEquals("gc:d", shelf.controller.selectedGame?.id)
        assertEquals(0, shelf.controller.selectedIndex)
    }

    @Test
    fun `restoreState applies filter and deferred selection without firing user callbacks and resets index when null`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val metaPrefs = "test_bottom_shelf_restore"
        context.getSharedPreferences(metaPrefs, Context.MODE_PRIVATE).edit().clear().commit()
        val metadata = LibraryMetadataStore(context, metaPrefs)

        val a = game("gc:a", "Alpha")
        val b = game("gc:b", "Beta")
        val c = game("gc:c", "Gamma")
        metadata.toggleFavorite(a.id)
        metadata.toggleFavorite(c.id)

        val shelf = newShelf(metadata)
        val filterEvents = mutableListOf<ShelfFilterMode>()
        val selectionEvents = mutableListOf<String?>()
        shelf.onFilterModeChanged = { filterEvents.add(it) }
        shelf.onSelectionChanged = { selectionEvents.add(it?.id) }

        // Cold start restore before games are scanned
        shelf.restoreState(ShelfFilterMode.FAVORITES, "gc:c", emptyList())
        assertEquals(ShelfFilterMode.FAVORITES, shelf.filterMode)
        assertTrue(filterEvents.isEmpty())
        assertTrue(selectionEvents.isEmpty())

        // Warm load / scan arrives -> deferred game id is selected
        shelf.setGames(listOf(a, b, c))
        assertEquals("gc:c", shelf.controller.selectedGame?.id)
        assertEquals(1, shelf.controller.selectedIndex)
        assertTrue(filterEvents.isEmpty())
        assertTrue(selectionEvents.isEmpty())

        // Switch to another console with no saved selection -> resets to index 0, never leaking index 1
        val p1 = GameEntry("ps2:1", SystemId.PS2, "ICO", "ICO", File("/sdcard/ROMs/ps2/ico.chd"))
        val p2 = GameEntry("ps2:2", SystemId.PS2, "SOTC", "SOTC", File("/sdcard/ROMs/ps2/sotc.chd"))
        shelf.restoreState(ShelfFilterMode.ALL, null, listOf(p1, p2))
        assertEquals(ShelfFilterMode.ALL, shelf.filterMode)
        assertEquals("ps2:1", shelf.controller.selectedGame?.id)
        assertEquals(0, shelf.controller.selectedIndex)

        // User interaction fires callbacks
        shelf.step(1)
        assertEquals(listOf("ps2:2"), selectionEvents)
        shelf.setFilterMode(ShelfFilterMode.RECENTS)
        assertEquals(listOf(ShelfFilterMode.RECENTS), filterEvents)
    }

    @Test
    fun `switching through an empty filter tab and back to ALL restores previous selection`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val metaPrefs = "test_bottom_shelf_empty_filter"
        context.getSharedPreferences(metaPrefs, Context.MODE_PRIVATE).edit().clear().commit()
        val metadata = LibraryMetadataStore(context, metaPrefs)

        val a = game("gc:a", "Alpha")
        val b = game("gc:b", "Beta")

        val shelf = newShelf(metadata)
        shelf.setGames(listOf(a, b))
        shelf.step(1)
        assertEquals("gc:b", shelf.controller.selectedGame?.id)

        // FAVORITES is empty -> does not crash, and going back to ALL restores gc:b
        shelf.setFilterMode(ShelfFilterMode.FAVORITES)
        assertEquals(null, shelf.controller.selectedGame)

        shelf.setFilterMode(ShelfFilterMode.ALL)
        assertEquals("gc:b", shelf.controller.selectedGame?.id)
    }
}

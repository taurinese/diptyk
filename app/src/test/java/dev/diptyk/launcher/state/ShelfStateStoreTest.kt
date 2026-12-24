package dev.diptyk.launcher.state

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.ui.ShelfFilterMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ShelfStateStoreTest {

    @Test
    fun `persists filter mode and selected game independently per console across restarts`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_shelf_state_per_console"
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().clear().commit()

        val store1 = ShelfStateStore(context, prefsName)
        assertEquals(ShelfFilterMode.ALL, store1.loadFilterMode("gc"))
        assertNull(store1.loadSelectedGameId("gc"))

        store1.saveFilterMode("GC", ShelfFilterMode.FAVORITES)
        store1.saveSelectedGameId(" gc ", "gc:Wind Waker")
        store1.saveFilterMode("ps2", ShelfFilterMode.RECENTS)
        store1.saveSelectedGameId("ps2", "ps2:Shadow of the Colossus")

        val store2 = ShelfStateStore(context, prefsName)
        assertEquals(ConsoleShelfState(ShelfFilterMode.FAVORITES, "gc:Wind Waker"), store2.load("gc"))
        assertEquals(ConsoleShelfState(ShelfFilterMode.RECENTS, "ps2:Shadow of the Colossus"), store2.load("ps2"))
        assertEquals(ConsoleShelfState(ShelfFilterMode.ALL, null), store2.load("snes"))
    }

    @Test
    fun `falls back safely on corrupted filter value and supports clearing selection`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_shelf_state_corrupt"
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit()
            .clear()
            .putString("filter:gc", "NON_EXISTENT_MODE")
            .commit()

        val store = ShelfStateStore(context, prefsName)
        assertEquals(ShelfFilterMode.ALL, store.loadFilterMode("gc"))

        store.saveSelectedGameId("gc", "gc:Melee")
        assertEquals("gc:Melee", store.loadSelectedGameId("gc"))

        store.saveSelectedGameId("gc", null)
        assertNull(store.loadSelectedGameId("gc"))

        // Blank console IDs are ignored safely
        store.saveFilterMode("   ", ShelfFilterMode.FAVORITES)
        store.saveSelectedGameId("", "gc:Melee")
        assertEquals(ShelfFilterMode.ALL, store.loadFilterMode("   "))
        assertNull(store.loadSelectedGameId(""))
    }
}
